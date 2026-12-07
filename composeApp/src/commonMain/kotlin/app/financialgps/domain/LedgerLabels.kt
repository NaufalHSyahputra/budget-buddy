package app.financialgps.domain

// Display new wording for existing backup and seed names without reassigning categories.
internal fun String.categoryDisplayName(): String = when (this) {
    "Admin & Bank Fees" -> "Transfer & Bank Fees"
    "Admin Fee" -> "Transfer Fee"
    else -> this
}

internal fun LedgerEntry.displayNote(): String? = details.note?.let { note ->
    when {
        parentTransactionId != null && (note == "Admin Fee" || note.startsWith("Admin Fee:")) ->
            note.replaceFirst("Admin Fee", "Transfer Fee")
        debtRole == DebtEntryRole.WRITE_OFF_EXPENSE && note.startsWith("Written off:") ->
            note.replaceFirst("Written off:", "Debt forgiven:")
        else -> note
    }
}
