package app.financialgps.data

import app.financialgps.sync.localSyncTables
import app.financialgps.sync.localSyncTriggers

internal fun SQLiteConnection.removeSyncSchema() {
    removeSmartRulesSchema()
    for (trigger in localSyncTriggers) execSQL("DROP TRIGGER IF EXISTS " + trigger.removePrefix("CREATE TRIGGER ").substringBefore(' '))
    listOf("protect_category_type", "budget_category_insert", "budget_category_update").forEach { execSQL("DROP TRIGGER IF EXISTS $it") }
    val alreadyDeleted = setOf("accounts", "transactions", "savings_investment_accounts", "recurring_series")
    for (table in localSyncTables.map { it.local }.filterNot { it == "merchant_category_memory" || it == "financial_preferences" }) {
        execSQL("DROP INDEX sync_${table}_id")
        execSQL("DROP INDEX sync_${table}_hlc")
        for (column in listOf("sync_id", "updated_hlc", "origin_device_id") +
            listOfNotNull("deleted_at_epoch".takeUnless { table in alreadyDeleted })) {
            execSQL("ALTER TABLE $table DROP COLUMN $column")
        }
    }
    for (table in listOf("sync_local_state", "sync_dirty", "sync_deleted", "sync_tombstones")) execSQL("DROP TABLE $table")
}

internal fun SQLiteConnection.removeSmartRulesSchema() {
    removeV190Schema()
    val columns = mapOf(
        "user_category_rules" to listOf("rule_name", "conditions_json", "actions_json", "stop_processing"),
        "transactions" to listOf("exclude_from_budget"),
    )
    for ((table, fields) in columns) {
        val name = "sync_${table}_update"
        val current = schemaTrigger(name)
        execSQL("DROP TRIGGER $name")
        fields.forEach { execSQL("ALTER TABLE $table DROP COLUMN $it") }
        execSQL(fields.fold(current) { trigger, field -> trigger.replace(", $field", "") })
    }
}

internal fun SQLiteConnection.removeAssistantSchema() {
    execSQL("ALTER TABLE automation_monitored_apps DROP COLUMN app_name")
    execSQL("ALTER TABLE app_settings DROP COLUMN automation_capture_notifications")
}

internal fun SQLiteConnection.removeLedgerHardeningSchema() {
    removeAssistantSchema()
    execSQL("DROP TABLE statement_import_rows")
    for ((table, field) in listOf("savings_investment_accounts" to "principal_base_idr",
        "asset_ledger_entries" to "principal_delta_idr")) {
        val trigger = "sync_${table}_update"
        val sql = schemaTrigger(trigger)
        execSQL("DROP TRIGGER $trigger")
        execSQL("ALTER TABLE $table DROP COLUMN $field")
        execSQL(sql.replace(", $field", ""))
    }
}

internal fun SQLiteConnection.removeAutomationSchema() {
    removeLedgerHardeningSchema()
    val categoryTrigger = schemaTrigger("sync_delete_category_links")
    execSQL("DROP TRIGGER sync_delete_category_links")
    execSQL(categoryTrigger.lineSequence().filterNot { "UPDATE merchant_category_memory" in it }.joinToString("\n"))
    for (table in listOf("staging_transactions", "merchant_category_memory", "automation_monitored_apps")) {
        execSQL("DROP TABLE $table")
    }
    for (column in listOf("automation_enabled", "automation_auto_post_trusted", "automation_auto_post_max_amount_idr",
        "automation_staging_retention_days", "automation_uri_token", "voice_stt_engine",
        "voice_auto_stop_silence_ms", "voice_auto_confirm_single")) {
        execSQL("ALTER TABLE app_settings DROP COLUMN $column")
    }
}

internal fun SQLiteConnection.removeV190Schema() {
    removeAutomationSchema()
    for (name in listOf("budget_category_insert", "budget_category_update")) execSQL("DROP TRIGGER IF EXISTS $name")
    for (name in listOf("idx_transactions_added_budget_id", "idx_transactions_recurring_id")) execSQL("DROP INDEX $name")
    val columns = mapOf(
        "transactions" to listOf("added_budget_id", "recurring_id", "installment_due_epoch", "installment_payment_end", "installment_payment_number"),
        "budgets" to listOf("budget_mode", "title", "start_epoch", "end_epoch", "exclude_from_category_budgets", "is_archived"),
        "recurring_series" to listOf("schedule_type", "principal_amount_idr", "total_installments", "paid_installments", "origin_transaction_id"),
    )
    for ((table, fields) in columns) {
        val name = "sync_${table}_update"
        val trigger = schemaTrigger(name)
        execSQL("DROP TRIGGER $name")
        fields.forEach { execSQL("ALTER TABLE $table DROP COLUMN $it") }
        execSQL(fields.fold(trigger) { sql, field -> sql.replace(", $field", "") })
    }
}

private fun SQLiteConnection.schemaTrigger(name: String): String =
    rows("SELECT sql FROM sqlite_schema WHERE name = '$name'") { it.getText(0) }.single()
