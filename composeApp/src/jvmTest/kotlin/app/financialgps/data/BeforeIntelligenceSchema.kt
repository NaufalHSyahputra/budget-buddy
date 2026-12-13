package app.financialgps.data

/** Remove the additive v2.1 objects when reconstructing a pre-v2.1 fixture. */
internal fun SQLiteConnection.removeIntelligenceSchema() {
    for (table in listOf("intelligence_aliases", "intelligence_merchants", "intelligence_preferences",
        "intelligence_decisions", "intelligence_action_usage", "intelligence_briefing_delivery")) {
        execSQL("DROP TABLE $table")
    }
}
