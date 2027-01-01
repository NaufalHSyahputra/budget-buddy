package app.financialgps.data

/** Reconstruct the tables present before the v2.1 release series from a synthetic current database. */
internal fun SQLiteConnection.removePostV20Schema() {
    for (table in listOf(
        "intelligence_aliases", "intelligence_merchants", "intelligence_preferences",
        "intelligence_decisions", "intelligence_action_usage", "intelligence_briefing_delivery",
        "financial_preferences", "card_balance_observations",
    )) {
        execSQL("DROP TABLE $table")
    }
}
