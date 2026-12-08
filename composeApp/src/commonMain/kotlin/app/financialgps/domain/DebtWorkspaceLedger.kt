package app.financialgps.domain

internal data class DebtWorkspaceLedger(val receivables: List<DebtRecord>, val payables: List<DebtRecord>)

internal fun splitDebtLedger(records: List<DebtRecord>, settled: Boolean = false, keyword: String = ""): DebtWorkspaceLedger {
    val query = keyword.trim()
    val visible = records.filter {
        it.isOpen != settled && (query.isEmpty() || it.counterparty.contains(query, true) || it.note?.contains(query, true) == true)
    }.sortedWith(compareBy<DebtRecord> { it.dueDate == null }
        .thenBy { it.dueDate }.thenByDescending { it.createdAt }.thenBy { it.id })
    val (receivables, payables) = visible.partition { it.direction == DebtDirection.LEND }
    return DebtWorkspaceLedger(receivables, payables)
}
