package app.financialgps.data

import app.financialgps.sync.localSyncTables
import app.financialgps.sync.localSyncTriggers

internal fun SQLiteConnection.removeSyncSchema() {
    removeSmartRulesSchema()
    for (trigger in localSyncTriggers) execSQL("DROP TRIGGER " + trigger.removePrefix("CREATE TRIGGER ").substringBefore(' '))
    listOf("protect_category_type", "budget_category_insert", "budget_category_update").forEach { execSQL("DROP TRIGGER IF EXISTS $it") }
    val alreadyDeleted = setOf("accounts", "transactions", "savings_investment_accounts", "recurring_series")
    for (table in localSyncTables.map { it.local }) {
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

internal fun SQLiteConnection.removeV190Schema() {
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
