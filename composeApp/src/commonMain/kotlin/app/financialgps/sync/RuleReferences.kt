package app.financialgps.sync

import kotlinx.serialization.json.*

/** Rewrites nested rule references between local integer IDs and portable sync IDs. */
internal fun mapRuleReferences(name: String, value: SqlValue, resolve: (String, JsonPrimitive) -> JsonPrimitive): SqlValue {
    if (value !is SqlValue.Text || name !in setOf("conditions_json", "actions_json")) return value
    val json = Json.parseToJsonElement(value.value)
    val mapped = if (name == "conditions_json") {
        val group = json.jsonObject
        val conditions = group.getValue("conditions").jsonArray.map { condition ->
            val fields = condition.jsonObject
            if (fields["type"]?.jsonPrimitive?.content != "wallet") condition else {
                val wallets = fields.getValue("walletIds").jsonArray.map { resolve("accounts", it.jsonPrimitive) }
                JsonObject(fields + ("walletIds" to JsonArray(wallets)))
            }
        }
        JsonObject(group + ("conditions" to JsonArray(conditions)))
    } else {
        JsonArray(json.jsonArray.map { action ->
            val fields = action.jsonObject
            val reference = when (fields["type"]?.jsonPrimitive?.content) {
                "category" -> "categoryId" to "categories"
                "assign_budget" -> "budgetId" to "budgets"
                else -> null
            }
            if (reference == null) action else {
                val (key, parent) = reference
                JsonObject(fields + (key to resolve(parent, fields.getValue(key).jsonPrimitive)))
            }
        })
    }
    return SqlValue.Text(mapped.toString())
}
