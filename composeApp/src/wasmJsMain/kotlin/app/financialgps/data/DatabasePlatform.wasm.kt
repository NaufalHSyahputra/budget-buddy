package app.financialgps.data

import kotlinx.coroutines.CoroutineDispatcher
import okio.FileSystem
import kotlinx.coroutines.Dispatchers
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.io.encoding.Base64
import kotlin.js.JsAny

internal const val BROWSER_DATABASE = "/financial-gps.db"
internal actual val databaseFileSystem: FileSystem = FakeFileSystem()
internal actual val storageDispatcher: CoroutineDispatcher get() = Dispatchers.Main

private val browserPath = BROWSER_DATABASE.toPath()
private var savedDatabase: ByteArray? = null

internal fun loadBrowserDatabase() {
    savedDatabase = browserLoad()?.let(Base64::decode)
    savedDatabase?.let { bytes -> databaseFileSystem.write(browserPath) { write(bytes) } }
}

// All DB operations complete synchronously in one task in the tab that owns the Web Lock.
internal actual fun <T> withDatabaseLock(block: () -> T): T = block()

internal actual fun persistDatabaseFile(path: Path) {
    if (path != browserPath) return
    val contents = databaseFileSystem.read(path) { readByteArray() }
    if (savedDatabase?.contentEquals(contents) == true) return
    try {
        browserSave(Base64.encode(contents))
    } catch (failure: Throwable) {
        val previous = savedDatabase
        if (previous == null) databaseFileSystem.delete(path)
        else databaseFileSystem.write(path) { write(previous) }
        throw failure
    }
    savedDatabase = contents
}

internal actual fun openSQLite(path: String): SQLiteConnection = BrowserSQLiteConnection(
    path.takeUnless { it == ":memory:" }?.toPath(),
)

internal actual fun SQLiteConnection.exportSnapshot(destination: Path) {
    (this as BrowserSQLiteConnection).snapshot(destination)
}

internal actual fun SQLiteConnection.prepareFileReplacement() = Unit

private class BrowserSQLiteConnection(private val path: Path?) : SQLiteConnection {
    private val database = openDb(path?.takeIf(databaseFileSystem::exists)?.let {
        databaseFileSystem.read(it) { Base64.encode(readByteArray()) }
    }.orEmpty())
    private var inTransaction = false
    private var dirty = false

    override fun prepare(sql: String): SQLiteStatement {
        val verb = sql.trimStart().takeWhile { !it.isWhitespace() }.uppercase()
        return BrowserSQLiteStatement(prepareDb(database, sql)) {
            when (verb) {
                "BEGIN" -> inTransaction = true
                "COMMIT" -> { inTransaction = false; dirty = true }
                "ROLLBACK" -> { inTransaction = false; dirty = false }
                "CREATE", "ALTER", "INSERT", "UPDATE", "DELETE", "DROP" -> if (!inTransaction) dirty = true
            }
        }
    }

    fun snapshot(destination: Path) {
        val bytes = Base64.decode(exportDb(database))
        databaseFileSystem.write(destination) { write(bytes) }
    }

    override fun close() {
        try {
            if (path != null && dirty && !inTransaction) snapshot(path)
        } finally {
            closeDb(database)
        }
    }
}

private class BrowserSQLiteStatement(
    private val statement: JsAny,
    private val onRun: () -> Unit,
) : SQLiteStatement {
    private var ran = false

    override fun step(): Boolean {
        val hasRow = stepDb(statement)
        if (!ran) {
            ran = true
            onRun()
        }
        return hasRow
    }

    override fun bindNull(index: Int) = bindDb(statement, index, "null", "")
    override fun bindLong(index: Int, value: Long) = bindDb(statement, index, "integer", value.toString())
    override fun bindDouble(index: Int, value: Double) = bindDb(statement, index, "real", value.toString())
    override fun bindText(index: Int, value: String) = bindDb(statement, index, "text", value)
    override fun bindBlob(index: Int, value: ByteArray) = bindDb(statement, index, "blob", Base64.encode(value))
    override fun isNull(index: Int) = nullDb(statement, index)
    override fun getLong(index: Int) = valueDb(statement, index, false).toLong()
    override fun getDouble(index: Int) = valueDb(statement, index, false).toDouble()
    override fun getText(index: Int) = valueDb(statement, index, false)
    override fun getBlob(index: Int) = Base64.decode(valueDb(statement, index, true))
    override fun close() = freeDb(statement)
}

actual typealias SQLitePortabilityService = FileDatabasePortabilityService

@JsFun("() => globalThis.fgps.load()")
private external fun browserLoad(): String?

@JsFun("(value) => globalThis.fgps.save(value)")
private external fun browserSave(value: String)

@JsFun("(bytes) => globalThis.fgps.open(bytes)")
private external fun openDb(bytes: String): JsAny

@JsFun("(db, sql) => globalThis.fgps.prepare(db, sql)")
private external fun prepareDb(db: JsAny, sql: String): JsAny

@JsFun("(statement, index, kind, value) => globalThis.fgps.bind(statement, index, kind, value)")
private external fun bindDb(statement: JsAny, index: Int, kind: String, value: String)

@JsFun("(statement) => globalThis.fgps.step(statement)")
private external fun stepDb(statement: JsAny): Boolean

@JsFun("(statement, index) => statement.row[index] === null")
private external fun nullDb(statement: JsAny, index: Int): Boolean

@JsFun("(statement, index, blob) => globalThis.fgps.value(statement, index, blob)")
private external fun valueDb(statement: JsAny, index: Int, blob: Boolean): String

@JsFun("(statement) => globalThis.fgps.free(statement)")
private external fun freeDb(statement: JsAny)

@JsFun("(db) => globalThis.fgps.snapshot(db)")
private external fun exportDb(db: JsAny): String

@JsFun("(db) => { db.close(); }")
private external fun closeDb(db: JsAny)
