package app.financialgps.data

import app.financialgps.data.sql.Accounts
import app.financialgps.data.sql.Categories
import app.financialgps.domain.AppSettings
import app.financialgps.sync.LocalSyncLedger
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import okio.BufferedSink
import okio.Path
import okio.Path.Companion.toPath
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** The native file picker supplies ordinary, accessible file paths to this service. */
expect class SQLitePortabilityService(store: FinanceStore) {
    fun exportDatabaseFile(destination: String): String
    fun validateAndRestoreDatabaseFile(source: String): AppSettings
    fun validateAndRestoreDatabaseFile(source: String, markOnboardingCompleted: Boolean): AppSettings
    fun exportTransactionsCsv(destination: String, zone: TimeZone): String
    fun exportTransactionsCsv(destination: String, zone: TimeZone, filter: TransactionFilter): String
    fun resetAllData()
}

class FileDatabasePortabilityService(private val store: FinanceStore) {
    private val fs get() = databaseFileSystem
    private val header = "SQLite format 3\u0000".encodeToByteArray()

    fun exportDatabaseFile(destination: String): String = withDatabaseLock {
        val target = externalPath(destination)
        requireStandalonePath(target)
        temporarySibling(target) { staged ->
            FinanceSchema.open(store.path.toString()).use { connection -> connection.exportSnapshot(staged) }
            FinanceSchema.open(staged.toString()).use { connection ->
                connection.execSQL("UPDATE app_settings SET automation_uri_token = NULL")
                connection.execSQL("VACUUM")
            }
            fs.atomicMove(staged, target)
        }
        target.toString()
    }

    fun validateAndRestoreDatabaseFile(source: String): AppSettings =
        validateAndRestoreDatabaseFile(source, markOnboardingCompleted = false)

    fun validateAndRestoreDatabaseFile(source: String, markOnboardingCompleted: Boolean): AppSettings = withDatabaseLock {
        val input = externalPath(source)
        requireStandalonePath(input)
        require(fs.metadata(input).isRegularFile) { "Select a regular SQLite backup file" }
        temporarySibling(store.path) { staged ->
            fs.copy(input, staged)
            require(fs.read(staged) { readByteArray(header.size.toLong()).contentEquals(header) }) {
                "File does not have a SQLite header"
            }
            val version = FinanceSchema.open(staged.toString()).use { it.longValue("PRAGMA user_version") }
            require(version > 0L) { "Unsupported backup version" }
            FinanceSchema.initialize(staged.toString())
            FinanceSchema.open(staged.toString()).use { connection ->
                FinanceSchema.validateBackup(connection)
                connection.execSQL("PRAGMA secure_delete = ON")
                connection.execSQL("UPDATE app_settings SET automation_uri_token = NULL")
                if (markOnboardingCompleted) {
                    require(connection.longValue("SELECT count(*) FROM accounts") > 0) {
                        "Onboarding restore requires at least one wallet"
                    }
                    connection.prepare("UPDATE app_settings SET onboarding_completed = 1 WHERE id = 1").use { it.step() }
                }
                connection.prepareFileReplacement()
            }
            replaceLive(staged)
        }
        store.settings.value
    }

    fun exportTransactionsCsv(destination: String, zone: TimeZone): String =
        exportTransactionsCsv(destination, zone, TransactionFilter())

    fun exportTransactionsCsv(destination: String, zone: TimeZone, filter: TransactionFilter): String = withDatabaseLock {
        val target = externalPath(destination)
        requireStandalonePath(target)
        temporarySibling(target) { staged ->
            store.read {
                val wallets = accounts().executeAsList().associate { it.id to it.name }
                val categoriesById = categories().executeAsList().associate { it.id to it.name }
                fs.write(staged) {
                    csvRow("transaction_at", "type", "amount", "account", "to_account", "category", "description")
                    for (entry in filteredTransactions(filter.copy(keyword = null))) {
                        val row = entry.details
                        if (!entry.matchesKeyword(filter.keyword, wallets::get, categoriesById::get)) continue
                        csvRow(
                            row.transactionAt.toLocalDateTime(zone).toString(),
                            if (entry.isAssetTransfer) "ASSET_TRANSFER" else row.type.name, row.amount.toString(),
                            wallets.getValue(row.accountId), wallets[row.toAccountId].orEmpty(),
                            categoriesById[row.categoryId].orEmpty(), row.note.orEmpty(),
                        )
                    }
                }
            }
            fs.atomicMove(staged, target)
        }
        target.toString()
    }

    fun resetAllData() = withDatabaseLock {
        temporarySibling(store.path) { staged ->
            FinanceSchema.initialize(staged.toString())
            replaceLive(staged)
        }
    }

    private fun replaceLive(staged: Path) {
        // All store operations share the same gate. Closing this connection clears any
        // live WAL/rollback journal before the atomic replacement in the same directory.
        val (identity, watermark) = FinanceSchema.open(store.path.toString()).use {
            val current = LocalSyncLedger.identity(it) to LocalSyncLedger.clockWatermark(it)
            it.prepareFileReplacement()
            current
        }
        FinanceSchema.open(staged.toString()).use {
            LocalSyncLedger.renewDatabaseIdentity(it, identity, watermark)
            it.prepareFileReplacement()
        }
        fs.atomicMove(staged, store.path)
        persistDatabaseFile(store.path)
        store.reloadSettings()
    }

    private fun externalPath(value: String): Path {
        val path = value.toPath(normalize = true)
        require(path.isAbsolute)
        val candidate = fs.canonicalize(requireNotNull(path.parent)) / path.name
        val resolved = if (fs.exists(candidate)) fs.canonicalize(candidate) else candidate
        val live = fs.canonicalize(store.path)
        require(resolved != live && resolved !in sidecars(live)) { "Choose a path outside the active database files" }
        return candidate
    }

    private fun requireStandalonePath(path: Path) {
        require(sidecars(path).none(fs::exists)) { "Close the file and export a standalone SQLite snapshot" }
    }

    @OptIn(ExperimentalUuidApi::class)
    private fun <T> temporarySibling(path: Path, block: (Path) -> T): T {
        val staged = requireNotNull(path.parent) / ".budgetbuddy-${Uuid.random()}.tmp"
        fs.write(staged, mustCreate = true) {}
        try {
            return block(staged)
        } finally {
            (sidecars(staged) + staged).forEach { fs.delete(it, mustExist = false) }
        }
    }

    private fun sidecars(path: Path): List<Path> = listOf("-wal", "-shm", "-journal").map { suffix ->
        "$path$suffix".toPath()
    }

    private fun BufferedSink.csvRow(vararg cells: String) {
        cells.forEachIndexed { index, cell ->
            if (index > 0) writeByte(','.code)
            if (cell.any { it == ',' || it == '"' || it == '\r' || it == '\n' }) {
                writeUtf8("\"")
                writeUtf8(cell.replace("\"", "\"\""))
                writeUtf8("\"")
            } else {
                writeUtf8(cell)
            }
        }
        writeUtf8("\r\n")
    }
}
