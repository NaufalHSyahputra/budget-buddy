package app.financialgps.data

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File

// The oldest tracked schema (5343806) is version 9. Reconstruct version 1
// from its base tables and triggers, excluding additions from 1.sqm through 8.sqm.
internal fun createVersionOneBackup(file: File, amount: Long, at: Long) {
    BundledSQLiteDriver().open(file.path).use { db ->
        db.execSQL("PRAGMA foreign_keys = ON")
        for (statement in versionOneSchema.split("\n\n")) db.execSQL(statement)
        db.execSQL("PRAGMA application_id = 0x46475053")
        db.execSQL("PRAGMA user_version = 1")
        db.execSQL("INSERT INTO app_settings (id, theme_mode, payday_day) VALUES (1, 'dark', 25)")
        db.execSQL(
            "INSERT INTO categories (id, name, type, color_key, icon_key, is_system, sort_order) VALUES " +
                "(1, 'Initial Balance', 'SYSTEM', 'emerald', 'wallet', 1, 0), " +
                "(2, 'Balance Correction', 'SYSTEM', 'amber', 'wallet', 1, 1), " +
                "(3, 'Admin Fee', 'EXPENSE', 'sapphire', 'receipt', 1, 2)",
        )
        db.execSQL(
            "INSERT INTO accounts (id, name, account_group, color_key, icon_key, balance, sort_order, created_at) " +
                "VALUES (1, 'Cash', 'CASH', 'emerald', 'wallet', $amount, 0, $at)",
        )
        db.execSQL(
            "INSERT INTO transactions (id, type, amount, account_id, category_id, transaction_at, created_at, updated_at) " +
                "VALUES (1, 'INCOME', $amount, 1, 1, $at, $at, $at)",
        )
    }
}

private val versionOneSchema = """
    CREATE TABLE app_settings (
        id INTEGER NOT NULL PRIMARY KEY CHECK (id = 1),
        theme_mode TEXT NOT NULL DEFAULT 'system' CHECK (theme_mode IN ('system', 'light', 'dark')),
        payday_day INTEGER NOT NULL DEFAULT 1 CHECK (typeof(payday_day) = 'integer' AND payday_day BETWEEN 1 AND 31),
        weekend_adjustment TEXT NOT NULL DEFAULT 'EXACT_DATE'
            CHECK (weekend_adjustment IN ('EXACT_DATE', 'PREVIOUS_FRIDAY', 'NEXT_MONDAY')),
        default_privacy_mask INTEGER NOT NULL DEFAULT 0 CHECK (default_privacy_mask IN (0, 1)),
        onboarding_completed INTEGER NOT NULL DEFAULT 0 CHECK (onboarding_completed IN (0, 1))
    );

    CREATE TABLE accounts (
        id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
        name TEXT NOT NULL COLLATE NOCASE UNIQUE CHECK (length(trim(name)) > 0),
        account_group TEXT NOT NULL CHECK (account_group IN ('CASH', 'BANK', 'E_WALLET', 'SAVINGS', 'CREDIT_CARD')),
        color_key TEXT NOT NULL,
        icon_key TEXT NOT NULL,
        balance INTEGER NOT NULL DEFAULT 0 CHECK (typeof(balance) = 'integer'),
        is_excluded INTEGER NOT NULL DEFAULT 0 CHECK (is_excluded IN (0, 1)),
        credit_limit INTEGER CHECK (credit_limit IS NULL OR (credit_limit > 0 AND typeof(credit_limit) = 'integer')),
        statement_day INTEGER CHECK (statement_day IS NULL OR (typeof(statement_day) = 'integer' AND statement_day BETWEEN 1 AND 31)),
        due_day INTEGER CHECK (due_day IS NULL OR (typeof(due_day) = 'integer' AND due_day BETWEEN 1 AND 31)),
        sort_order INTEGER NOT NULL CHECK (sort_order >= 0),
        created_at INTEGER NOT NULL,
        CHECK (
            (account_group = 'CREDIT_CARD' AND is_excluded = 1 AND balance > -9223372036854775808)
            OR (account_group != 'CREDIT_CARD' AND credit_limit IS NULL AND statement_day IS NULL AND due_day IS NULL)
        )
    );

    CREATE TABLE categories (
        id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
        name TEXT NOT NULL COLLATE NOCASE CHECK (length(trim(name)) > 0),
        type TEXT NOT NULL CHECK (type IN ('EXPENSE', 'INCOME', 'SYSTEM')),
        color_key TEXT NOT NULL,
        icon_key TEXT NOT NULL,
        is_system INTEGER NOT NULL DEFAULT 0 CHECK (is_system IN (0, 1)),
        sort_order INTEGER NOT NULL CHECK (sort_order >= 0),
        UNIQUE (type, name),
        CHECK (type != 'SYSTEM' OR is_system = 1)
    );

    CREATE TABLE transactions (
        id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
        type TEXT NOT NULL CHECK (type IN ('EXPENSE', 'INCOME', 'TRANSFER')),
        amount INTEGER NOT NULL CHECK (amount > 0 AND typeof(amount) = 'integer'),
        account_id INTEGER NOT NULL REFERENCES accounts(id),
        to_account_id INTEGER REFERENCES accounts(id),
        category_id INTEGER REFERENCES categories(id),
        note TEXT,
        transaction_at INTEGER NOT NULL,
        created_at INTEGER NOT NULL,
        updated_at INTEGER NOT NULL,
        CHECK (
            (type = 'TRANSFER' AND to_account_id IS NOT NULL AND to_account_id != account_id AND category_id IS NULL)
            OR (type IN ('EXPENSE', 'INCOME') AND to_account_id IS NULL AND category_id IS NOT NULL)
        )
    );

    CREATE TABLE budgets (
        id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
        category_id INTEGER NOT NULL REFERENCES categories(id),
        budget_type TEXT NOT NULL CHECK (budget_type IN ('REPEATED', 'ONE_TIME')),
        limit_amount INTEGER NOT NULL CHECK (limit_amount > 0 AND typeof(limit_amount) = 'integer'),
        cycle_frequency TEXT CHECK (cycle_frequency IN ('DAILY', 'WEEKLY', 'MONTHLY', 'PAYDAY', 'CUSTOM')),
        custom_days INTEGER CHECK (custom_days IS NULL OR (typeof(custom_days) = 'integer' AND custom_days BETWEEN 1 AND 2147483647)),
        anchor_date TEXT,
        rollover_enabled INTEGER NOT NULL DEFAULT 0 CHECK (rollover_enabled IN (0, 1)),
        start_date TEXT NOT NULL,
        end_date TEXT,
        payday_day INTEGER CHECK (payday_day IS NULL OR (typeof(payday_day) = 'integer' AND payday_day BETWEEN 1 AND 31)),
        weekend_adjustment TEXT CHECK (weekend_adjustment IN ('EXACT_DATE', 'PREVIOUS_FRIDAY', 'NEXT_MONDAY')),
        created_at INTEGER NOT NULL,
        updated_at INTEGER NOT NULL,
        CHECK (
            (budget_type = 'ONE_TIME' AND cycle_frequency IS NULL AND custom_days IS NULL AND anchor_date IS NULL
                AND rollover_enabled = 0 AND end_date IS NOT NULL AND end_date >= start_date
                AND payday_day IS NULL AND weekend_adjustment IS NULL)
            OR (budget_type = 'REPEATED' AND cycle_frequency IS NOT NULL AND anchor_date IS NOT NULL
                AND anchor_date <= start_date AND end_date IS NULL
                AND ((cycle_frequency = 'CUSTOM' AND custom_days IS NOT NULL) OR (cycle_frequency != 'CUSTOM' AND custom_days IS NULL))
                AND ((cycle_frequency = 'PAYDAY' AND payday_day IS NOT NULL AND weekend_adjustment IS NOT NULL)
                    OR (cycle_frequency != 'PAYDAY' AND payday_day IS NULL AND weekend_adjustment IS NULL)))
        )
    );

    CREATE TABLE budget_revisions (
        budget_id INTEGER NOT NULL REFERENCES budgets(id) ON DELETE CASCADE,
        effective_on TEXT NOT NULL,
        limit_amount INTEGER NOT NULL CHECK (limit_amount > 0 AND typeof(limit_amount) = 'integer'),
        rollover_enabled INTEGER NOT NULL CHECK (rollover_enabled IN (0, 1)),
        PRIMARY KEY (budget_id, effective_on)
    );

    CREATE TABLE transaction_templates (
        id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
        name TEXT NOT NULL CHECK (length(trim(name)) > 0),
        type TEXT NOT NULL CHECK (type IN ('EXPENSE', 'INCOME', 'TRANSFER')),
        amount INTEGER CHECK (amount IS NULL OR (amount > 0 AND typeof(amount) = 'integer')),
        account_id INTEGER NOT NULL REFERENCES accounts(id),
        to_account_id INTEGER REFERENCES accounts(id),
        category_id INTEGER REFERENCES categories(id),
        note TEXT,
        sort_order INTEGER NOT NULL CHECK (sort_order >= 0),
        CHECK (
            (type = 'TRANSFER' AND to_account_id IS NOT NULL AND to_account_id != account_id AND category_id IS NULL)
            OR (type IN ('EXPENSE', 'INCOME') AND to_account_id IS NULL AND category_id IS NOT NULL)
        )
    );

    CREATE INDEX transactions_date ON transactions(transaction_at, created_at, id);

    CREATE INDEX transactions_category ON transactions(category_id, transaction_at);

    CREATE INDEX transactions_source ON transactions(account_id);

    CREATE INDEX transactions_destination ON transactions(to_account_id);

    CREATE INDEX budgets_category_dates ON budgets(category_id, start_date, end_date);

    CREATE TRIGGER protect_system_category_delete
    BEFORE DELETE ON categories WHEN OLD.is_system = 1
    BEGIN
        SELECT RAISE(ABORT, 'System categories cannot be deleted');
    END;

    CREATE TRIGGER protect_category_type
    BEFORE UPDATE OF type, is_system ON categories
    WHEN (OLD.is_system != NEW.is_system)
        OR (OLD.type != NEW.type AND (OLD.is_system = 1
            OR EXISTS (SELECT 1 FROM transactions WHERE category_id = OLD.id)
            OR EXISTS (SELECT 1 FROM budgets WHERE category_id = OLD.id)
            OR EXISTS (SELECT 1 FROM transaction_templates WHERE category_id = OLD.id)))
    BEGIN
        SELECT RAISE(ABORT, 'Category type is protected or in use');
    END;

    CREATE TRIGGER budget_category_insert
    BEFORE INSERT ON budgets
    WHEN NOT EXISTS (SELECT 1 FROM categories WHERE id = NEW.category_id AND type = 'EXPENSE')
        OR EXISTS (
            SELECT 1 FROM budgets WHERE category_id = NEW.category_id
            AND (end_date IS NULL OR end_date >= NEW.start_date)
            AND (NEW.end_date IS NULL OR start_date <= NEW.end_date)
        )
    BEGIN
        SELECT RAISE(ABORT, 'Budgets require an expense category and disjoint active dates');
    END;

    CREATE TRIGGER budget_category_update
    BEFORE UPDATE OF category_id, start_date, end_date ON budgets
    WHEN NOT EXISTS (SELECT 1 FROM categories WHERE id = NEW.category_id AND type = 'EXPENSE')
        OR EXISTS (
            SELECT 1 FROM budgets WHERE category_id = NEW.category_id AND id != OLD.id
            AND (end_date IS NULL OR end_date >= NEW.start_date)
            AND (NEW.end_date IS NULL OR start_date <= NEW.end_date)
        )
    BEGIN
        SELECT RAISE(ABORT, 'Budgets require an expense category and disjoint active dates');
    END;

    CREATE TRIGGER transactions_category_insert
    BEFORE INSERT ON transactions
    WHEN NEW.category_id IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM categories WHERE id = NEW.category_id AND (type = NEW.type OR type = 'SYSTEM')
    )
    BEGIN
        SELECT RAISE(ABORT, 'Transaction category type does not match');
    END


    CREATE TRIGGER transactions_category_update
    BEFORE UPDATE ON transactions
    WHEN NEW.category_id IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM categories WHERE id = NEW.category_id AND (type = NEW.type OR type = 'SYSTEM')
    )
    BEGIN
        SELECT RAISE(ABORT, 'Transaction category type does not match');
    END


    CREATE TRIGGER transaction_templates_category_insert
    BEFORE INSERT ON transaction_templates
    WHEN NEW.category_id IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM categories WHERE id = NEW.category_id AND (type = NEW.type)
    )
    BEGIN
        SELECT RAISE(ABORT, 'Transaction category type does not match');
    END


    CREATE TRIGGER transaction_templates_category_update
    BEFORE UPDATE ON transaction_templates
    WHEN NEW.category_id IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM categories WHERE id = NEW.category_id AND (type = NEW.type)
    )
    BEGIN
        SELECT RAISE(ABORT, 'Transaction category type does not match');
    END
""".trimIndent()
