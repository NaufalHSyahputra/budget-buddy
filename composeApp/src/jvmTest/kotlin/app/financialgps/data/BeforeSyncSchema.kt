package app.financialgps.data

import app.financialgps.sync.localSyncTables
import app.financialgps.sync.localSyncTriggers

internal fun SQLiteConnection.removeSyncSchema() {
    removeSmartRulesSchema()
    for (trigger in localSyncTriggers) execSQL("DROP TRIGGER " + trigger.removePrefix("CREATE TRIGGER ").substringBefore(' '))
    listOf("protect_category_type", "budget_category_insert", "budget_category_update").forEach { execSQL("DROP TRIGGER $it") }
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
    val columns = mapOf(
        "user_category_rules" to listOf("rule_name", "conditions_json", "actions_json", "stop_processing"),
        "transactions" to listOf("exclude_from_budget"),
    )
    for ((table, fields) in columns) {
        val name = "sync_${table}_update"
        val current = localSyncTriggers.single { it.startsWith("CREATE TRIGGER $name ") }
        execSQL("DROP TRIGGER $name")
        fields.forEach { execSQL("ALTER TABLE $table DROP COLUMN $it") }
        execSQL(fields.fold(current) { trigger, field -> trigger.replace(", $field", "") })
    }
}
