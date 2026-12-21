package app.financialgps.data

import app.cash.sqldelight.db.use
import app.financialgps.sync.LocalSyncLedger
import app.financialgps.sync.localSyncTriggers
import kotlin.time.Clock
import app.financialgps.data.sql.FinanceDatabase
import app.financialgps.data.sql.FinanceQueries
import app.financialgps.domain.FeatureFlag

internal const val INITIAL_BALANCE_CATEGORY = 1L
internal const val BALANCE_CORRECTION_CATEGORY = 2L
internal const val ADMIN_FEE_CATEGORY = 3L

internal object FinanceSchema {
    private const val APPLICATION_ID = 0x46475053L // FGPS
    private val schema get() = FinanceDatabase.Schema
    private val schemaQuery = """
        SELECT type, name, sql FROM sqlite_schema
        WHERE name NOT GLOB 'sqlite_*' ORDER BY type, name
    """.trimIndent()

    fun open(path: String): SQLiteConnection {
        val connection = openSQLite(path)
        try {
            connection.execSQL("PRAGMA busy_timeout = 5000")
            connection.execSQL("PRAGMA trusted_schema = OFF")
            connection.execSQL("PRAGMA foreign_keys = ON")
            return connection
        } catch (failure: Throwable) {
            connection.close()
            throw failure
        }
    }

    fun initialize(path: String, now: Long = Clock.System.now().toEpochMilliseconds()) {
        val connection = open(path)
        BundledSqlDelightDriver(connection).use { driver ->
            val version = connection.longValue("PRAGMA user_version")
            if (version == 0L) {
                initializeVersionZero(connection, driver, now)
            } else {
                check(connection.longValue("PRAGMA application_id") == APPLICATION_ID) {
                    "Unexpected BudgetBuddy database application ID"
                }
                check(version in 1L..schema.version) { "Unsupported BudgetBuddy database version $version" }
                if (version < schema.version) {
                    val database = FinanceDatabase(driver)
                    database.transaction {
                        schema.migrate(driver, version, schema.version).value
                        if (version < 9L) connection.execSQL(transactionIdentityTrigger)
                        if (version == 1L) {
                            seedExpenseIfMissing(database.financeQueries, "Admin & Bank Fees", "sapphire")
                            seedExpenseIfMissing(database.financeQueries, "Others", "indigo")
                        }
                        if (version < 13L) {
                            for (name in listOf("budget_category_insert", "budget_category_update", "protect_category_type")) {
                                connection.execSQL("DROP TRIGGER IF EXISTS $name")
                                triggers.single { it.startsWith("CREATE TRIGGER $name\n") }.let(connection::execSQL)
                            }
                        }
                        for (trigger in localSyncTriggers) {
                            val name = trigger.removePrefix("CREATE TRIGGER ").substringBefore(' ')
                            connection.execSQL("DROP TRIGGER IF EXISTS $name")
                            connection.execSQL(trigger)
                        }
                        if (version < 11L) LocalSyncLedger.initialize(connection, now)
                        connection.execSQL("PRAGMA user_version = ${schema.version}")
                    }
                }
                preserveLegacyFeaturePolicy(FinanceDatabase(driver))
            }
        }
    }

    private fun initializeVersionZero(connection: SQLiteConnection, driver: BundledSqlDelightDriver, now: Long) {
        val database = FinanceDatabase(driver)
        database.transaction {
            val objects = objects(connection)
            val legacyTheme = when {
                objects.isEmpty() -> null
                objects.map { it.first to it.second } == listOf("table" to "app_settings") &&
                    connection.rows("PRAGMA table_info(app_settings)") { it.getText(1) } == listOf("id", "theme") -> {
                    connection.rows("SELECT theme FROM app_settings WHERE id = 1") { it.getText(0) }.singleOrNull()
                }
                else -> error("Unrecognized unversioned database")
            }
            if (objects.isNotEmpty()) connection.execSQL("DROP TABLE app_settings")
            schema.create(driver).value
            triggers.forEach(connection::execSQL)
            seed(database)
            // Set the policy during database creation, even if onboarding is interrupted.
            database.financeQueries.putFeatureFlag(PLATFORM_FEATURE_DEFAULTS, objects.isEmpty().toSqlFlag())
            if (objects.isEmpty()) with(database.financeQueries) {
                putFeatureFlag(MINIMAL_FEATURE_DEFAULTS, 1L)
                val local = settings().executeAsOne().toDomain()
                writeSettings(local.copy(dailyReminder = local.dailyReminder.copy(enabled = false)))
            }
            LocalSyncLedger.initialize(connection, now)
            if (legacyTheme != null) database.financeQueries.updateTheme(legacyTheme)
            connection.execSQL("PRAGMA application_id = $APPLICATION_ID")
            connection.execSQL("PRAGMA user_version = ${schema.version}")
        }
    }

    private fun preserveLegacyFeaturePolicy(database: FinanceDatabase) {
        val queries = database.financeQueries
        if (queries.featureFlags().executeAsList().any { it.key == PLATFORM_FEATURE_DEFAULTS }) return
        database.transaction {
            val saved = queries.featureFlags().executeAsList().associate { it.key to it.is_enabled }
            if (PLATFORM_FEATURE_DEFAULTS !in saved) {
                queries.putFeatureFlag(PLATFORM_FEATURE_DEFAULTS, 0L)
                // Legacy installations could save auto-refresh and later pause it by hiding Investments.
                if (saved[FeatureFlag.INVESTMENTS.key] != 1L &&
                    queries.assetPreferences().executeAsOneOrNull()?.auto_sync_gold_price == 1L) {
                    queries.putFeatureFlag(GOLD_REFRESH_REQUIRES_CONFIRMATION, 1L)
                }
            }
        }
    }

    fun validateBackup(connection: SQLiteConnection) {
        require(connection.longValue("PRAGMA application_id") == APPLICATION_ID) {
            "File is not a BudgetBuddy database"
        }
        require(connection.longValue("PRAGMA user_version") == schema.version) {
            "Unsupported BudgetBuddy backup version"
        }
        require(objects(connection) == expectedObjects) { "Backup schema is incompatible" }
        require(connection.rows("PRAGMA integrity_check") { it.getText(0) } == listOf("ok")) {
            "Backup failed SQLite integrity checks"
        }
        require(connection.rows("PRAGMA foreign_key_check") { true }.isEmpty()) {
            "Backup contains invalid references"
        }
        require(connection.longValue("SELECT count(*) FROM app_settings WHERE id = 1") == 1L) {
            "Backup is missing the application settings"
        }
        val system = connection.rows("SELECT id, type FROM categories WHERE is_system = 1 ORDER BY id") {
            it.getLong(0) to it.getText(1)
        }
        require(system == listOf(
            INITIAL_BALANCE_CATEGORY to "SYSTEM",
            BALANCE_CORRECTION_CATEGORY to "SYSTEM",
            ADMIN_FEE_CATEGORY to "EXPENSE",
        )) { "Backup is missing protected categories" }
        require(connection.longValue(invalidReferences) == 0L) { "Backup contains inconsistent categories or budgets" }
        val queries = FinanceDatabase(BundledSqlDelightDriver(connection)).financeQueries
        queries.budgets().executeAsList().forEach { queries.loadBudget(it) }
        queries.activeAddedBudgets()
        queries.recurringSeries().executeAsList().forEach { it.asRecurring() }
        queries.readAssetBook()
    }

    private val expectedObjects by lazy {
        val connection = open(":memory:")
        BundledSqlDelightDriver(connection).use { driver ->
            schema.create(driver).value
            triggers.forEach(connection::execSQL)
            objects(connection)
        }
    }

    private fun objects(connection: SQLiteConnection) = connection.rows(schemaQuery) {
        Triple(it.getText(0), it.getText(1), it.getText(2).filterNot(Char::isWhitespace))
    }

    private fun seed(database: FinanceDatabase) {
        val queries = database.financeQueries
        queries.seedSettings()
        seedCategories(queries)
    }

    internal fun seedCategories(queries: FinanceQueries) {
        val existing = queries.categories().executeAsList()
        var order = (existing.maxOfOrNull { it.sort_order } ?: -1L) + 1L
        defaultCategories.forEach { category ->
            if (existing.any {
                if (category.id != null) it.id == category.id
                else it.type == category.type && (it.name.equals(category.name, ignoreCase = true) ||
                    it.name.equals(category.previousName, ignoreCase = true))
            }) return@forEach
            queries.insertCategory(
                category.id, category.name, category.type, category.color, category.icon,
                (category.id != null).toSqlFlag(), order++,
            )
        }
    }

    private fun seedExpenseIfMissing(queries: FinanceQueries, name: String, color: String) {
        val expense = queries.visibleCategories("EXPENSE").executeAsList()
        if (expense.none { it.name.equals(name, ignoreCase = true) }) {
            queries.insertCategory(null, name, "EXPENSE", color, "receipt", 0L,
                (expense.maxOfOrNull { it.sort_order } ?: -1L) + 1L)
        }
    }

    internal data class SeedCategory(
        val name: String,
        val type: String,
        val color: String,
        val icon: String,
        val id: Long? = null,
        val previousName: String? = null,
    )

    // The explicit system IDs are inserted before auto-incremented category rows.
    internal val defaultCategories = listOf(
        SeedCategory("Initial Balance", "SYSTEM", "indigo", "coins", INITIAL_BALANCE_CATEGORY),
        SeedCategory("Balance Correction", "SYSTEM", "indigo", "arrows-counter-clockwise", BALANCE_CORRECTION_CATEGORY),
        SeedCategory("Admin Fee", "EXPENSE", "sapphire", "receipt", ADMIN_FEE_CATEGORY),
        SeedCategory("Food & Drinks", "EXPENSE", "peach", "fork-knife"),
        SeedCategory("Groceries", "EXPENSE", "emerald", "shopping-cart"),
        SeedCategory("Transport", "EXPENSE", "sky", "train", previousName = "Transport & Parking"),
        SeedCategory("Fuel", "EXPENSE", "amber", "gas-pump"),
        SeedCategory("Bills & Utilities", "EXPENSE", "sapphire", "lightning"),
        SeedCategory("Shopping", "EXPENSE", "rose", "shopping-bag"),
        SeedCategory("Health", "EXPENSE", "olive", "first-aid-kit"),
        SeedCategory("Entertainment", "EXPENSE", "coral", "film-strip"),
        SeedCategory("Transfer & Bank Fees", "EXPENSE", "sapphire", "arrows-left-right", previousName = "Admin & Bank Fees"),
        SeedCategory("Others", "EXPENSE", "indigo", "dots-three-circle"),
        SeedCategory("Salary", "INCOME", "emerald", "briefcase"),
        SeedCategory("Freelance & Bonus", "INCOME", "mauve", "coins"),
        SeedCategory("Other Income", "INCOME", "indigo", "plus-circle"),
    )

    private val transactionIdentityTrigger = """
        CREATE TRIGGER IF NOT EXISTS assign_transaction_identity AFTER INSERT ON transactions
        BEGIN
            INSERT INTO transaction_identities (uuid, transaction_id)
            VALUES (lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-4' || substr(hex(randomblob(2)), 2) ||
                '-' || substr('89ab', (random() & 3) + 1, 1) || substr(hex(randomblob(2)), 2) || '-' || hex(randomblob(6))), NEW.id);
        END
    """.trimIndent()

    private val triggers = listOf(
        transactionIdentityTrigger,
        """
        CREATE TRIGGER protect_system_category_delete
        BEFORE DELETE ON categories WHEN OLD.is_system = 1
        BEGIN
            SELECT RAISE(ABORT, 'System categories cannot be deleted');
        END;
        """.trimIndent(),
        """
        CREATE TRIGGER protect_category_type
        BEFORE UPDATE OF type, is_system ON categories
        WHEN (OLD.is_system != NEW.is_system)
            OR (OLD.type != NEW.type AND (OLD.is_system = 1
                OR EXISTS (SELECT 1 FROM transactions WHERE category_id = OLD.id AND deleted_at_epoch IS NULL)
                OR EXISTS (SELECT 1 FROM budgets WHERE category_id = OLD.id AND deleted_at_epoch IS NULL)
                OR EXISTS (SELECT 1 FROM transaction_templates WHERE category_id = OLD.id AND deleted_at_epoch IS NULL)))
        BEGIN
            SELECT RAISE(ABORT, 'Category type is protected or in use');
        END;
        """.trimIndent(),
    ) + listOf("INSERT", "UPDATE").map { operation ->
        val other = if (operation == "UPDATE") "AND id != OLD.id" else ""
        """
        CREATE TRIGGER budget_category_${operation.lowercase()}
        BEFORE $operation ON budgets
        WHEN NEW.deleted_at_epoch IS NULL AND (
            (NEW.budget_mode = 'ADDED_ONLY' AND (
                NEW.category_id != $INITIAL_BALANCE_CATEGORY OR length(trim(coalesce(NEW.title, ''))) = 0
                OR NEW.start_epoch > NEW.end_epoch
            ))
            OR (NEW.budget_mode = 'CATEGORY_AUTO' AND NEW.is_archived = 0 AND (
                NOT EXISTS (SELECT 1 FROM categories WHERE id = NEW.category_id AND type = 'EXPENSE')
                OR EXISTS (SELECT 1 FROM budgets WHERE budget_mode = 'CATEGORY_AUTO' AND is_archived = 0
                    AND deleted_at_epoch IS NULL AND category_id = NEW.category_id $other
                    AND (end_date IS NULL OR end_date >= NEW.start_date)
                    AND (NEW.end_date IS NULL OR start_date <= NEW.end_date))
            ))
        )
        BEGIN
            SELECT RAISE(ABORT, 'Invalid budget or overlapping category budgets');
        END
        """.trimIndent()
    } + listOf("transactions", "transaction_templates").flatMap { table ->
        val allowedCategory = if (table == "transactions") "type = NEW.type OR type = 'SYSTEM'" else "type = NEW.type"
        listOf("INSERT", "UPDATE").map { operation ->
            """
            CREATE TRIGGER ${table}_category_${operation.lowercase()}
            BEFORE $operation ON $table
            WHEN NEW.category_id IS NOT NULL AND NOT EXISTS (
                SELECT 1 FROM categories WHERE id = NEW.category_id AND ($allowedCategory)
            )
            BEGIN
                SELECT RAISE(ABORT, 'Transaction category type does not match');
            END
            """.trimIndent()
        }
    } + localSyncTriggers

    private val invalidReferences = """
        SELECT
            (SELECT count(*) FROM transactions t LEFT JOIN transaction_identities i ON i.transaction_id = t.id WHERE i.uuid IS NULL) +
            (SELECT count(*) FROM transactions t JOIN categories c ON c.id = t.category_id
                WHERE t.deleted_at_epoch IS NULL AND c.type != t.type AND c.type != 'SYSTEM') +
            (SELECT count(*) FROM transactions t LEFT JOIN transactions p ON p.id = t.parent_transaction_id
                WHERE t.deleted_at_epoch IS NULL AND t.parent_transaction_id IS NOT NULL
                AND (p.deleted_at_epoch IS NOT NULL OR p.type != 'TRANSFER' OR t.type != 'EXPENSE'
                OR p.admin_fee != t.amount OR p.account_id != t.account_id OR p.transaction_at != t.transaction_at)) +
            (SELECT count(*) FROM transactions t WHERE t.deleted_at_epoch IS NULL AND t.admin_fee > 0 AND NOT EXISTS
                (SELECT 1 FROM transactions c WHERE c.parent_transaction_id = CAST(t.id AS TEXT) AND c.deleted_at_epoch IS NULL)) +
            (SELECT count(*) FROM transactions t WHERE (t.debt_record_id IS NULL) != (t.debt_entry_role IS NULL)) +
            (SELECT count(*) FROM asset_ledger_entries a JOIN transactions t ON t.id = a.wallet_transaction_id
                WHERE t.category_id IS NOT $BALANCE_CORRECTION_CATEGORY OR t.type NOT IN ('INCOME', 'EXPENSE')
                  OR t.amount != abs(a.wallet_delta_idr) OR (t.type = 'INCOME') != (a.wallet_delta_idr > 0)) +
            (SELECT count(*) FROM asset_ledger_entries a JOIN asset_ledger_entries b
                ON a.wallet_transaction_id = b.profit_transaction_id) +
            (SELECT count(*) FROM transaction_templates t JOIN categories c ON c.id = t.category_id WHERE t.deleted_at_epoch IS NULL AND c.type != t.type) +
            (SELECT count(*) FROM budgets b JOIN categories c ON c.id = b.category_id WHERE b.deleted_at_epoch IS NULL AND b.budget_mode = 'CATEGORY_AUTO' AND b.is_archived = 0 AND c.type != 'EXPENSE') +
            (SELECT count(*) FROM budgets a JOIN budgets b ON a.category_id = b.category_id AND a.id < b.id
                WHERE a.deleted_at_epoch IS NULL AND b.deleted_at_epoch IS NULL
                  AND a.budget_mode = 'CATEGORY_AUTO' AND b.budget_mode = 'CATEGORY_AUTO'
                  AND a.is_archived = 0 AND b.is_archived = 0 AND (a.end_date IS NULL OR a.end_date >= b.start_date)
                  AND (b.end_date IS NULL OR b.end_date >= a.start_date))
    """.trimIndent()
}
