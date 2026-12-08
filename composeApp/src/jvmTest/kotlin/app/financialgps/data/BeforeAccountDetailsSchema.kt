package app.financialgps.data


/** Reconstructs migration fixtures created with the current schema. */
internal fun SQLiteConnection.removeAccountDetailsSchema() {
    removeSyncSchema()
    execSQL("DROP TABLE receipt_recipients")
    listOf("excluded_before_archive", "is_dirty", "deleted_at_epoch", "is_archived", "account_holder_name", "account_number")
        .forEach { execSQL("ALTER TABLE accounts DROP COLUMN $it") }
    for (table in listOf("transactions", "recurring_series", "savings_investment_accounts")) {
        execSQL("ALTER TABLE $table DROP COLUMN deleted_at_epoch")
    }
    execSQL("ALTER TABLE savings_investment_accounts DROP COLUMN wallet_id")
}
