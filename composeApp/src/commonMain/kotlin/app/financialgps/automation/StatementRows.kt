package app.financialgps.automation

import app.financialgps.receipts.ReceiptParserEngine
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlin.time.Instant

internal data class StatementRow(
    val text: String,
    val date: Instant? = null,
    val signedAmount: Long? = null,
    val description: String = text,
    val isStatement: Boolean = false,
)

internal data class StatementCapture(val key: String, val wallet: Long, val type: DraftType, val amount: Long, val description: String)
internal data class StatementImportSummary(val imported: Int, val skipped: Int, val ambiguous: Int)

private val statementMoney = Regex("""[+\-−]?\s*(?:(?:rp\.?|idr)\s*)?[+\-−]?\s*\d+(?:[.,]\d{3})*(?:[.,]00)?""", RegexOption.IGNORE_CASE)
private val pdfMoney = Regex("""(?i)(?:[+\-−]\s*)?(?:(?:rp\.?|idr)\s*\d(?:[\d.,]*\d)?|\d{1,3}(?:[.,]\d{3})+(?:[.,]00)?)""")
private val sourceIncome = setOf("income", "credit", "kredit", "masuk", "cr")
private val sourceExpense = setOf("expense", "debit", "debet", "keluar", "db", "dr")

internal fun statementRows(name: String, text: String, zone: TimeZone): List<StatementRow> {
    if (!name.endsWith(".csv", ignoreCase = true)) {
        val dated = text.lineSequence().mapNotNull { line ->
            val date = parseStatementDate(line, zone) ?: return@mapNotNull null
            val matches = pdfMoney.findAll(line).toList()
            if (matches.isEmpty()) return@mapNotNull null
            val money = matches.singleOrNull()
            val words = line.lowercase().split(Regex("[^a-z]+"))
            val credit = words.any { it in sourceIncome }
            val debit = words.any { it in sourceExpense }
            val signed = money?.value?.statementAmount()?.let { amount ->
                when {
                    credit && debit -> null
                    credit -> kotlin.math.abs(amount)
                    debit -> -kotlin.math.abs(amount)
                    money.value.trimStart().firstOrNull() in setOf('+', '-', '−') -> amount
                    else -> null
                }
            }
            val description = if (money == null) line else line.removeRange(money.range).trim()
            StatementRow(line, date, signed, description, isStatement = true)
        }.toList()
        return dated.takeIf { it.size > 1 } ?: listOf(StatementRow(text.take(1_000)))
    }
    val raw = text.trimStart('\uFEFF')
    val header = raw.lineSequence().firstOrNull().orEmpty()
    val separator = listOf(',', ';', '	').maxBy { header.count { character -> character == it } }
    val rows = csvRows(raw, separator)
    val columns = rows.firstOrNull()?.map { it.trim().lowercase() }.orEmpty()
    fun column(vararg names: String) = columns.indexOfFirst { it in names }
    val dateCol = column("date", "tanggal", "transaction date", "transaction_at")
    val amountCol = column("amount", "jumlah", "nominal")
    val creditCol = column("credit", "kredit", "masuk")
    val debitCol = column("debit", "debet", "keluar")
    val descriptionCol = column("description", "deskripsi", "keterangan", "note", "merchant", "catatan")
    val typeCol = column("type", "jenis", "transaction type", "tipe")
    return rows.drop(1).map { row ->
        val debitCell = row.getOrNull(debitCol)
        val creditCell = row.getOrNull(creditCol)
        val debit = debitCell.statementAmount()
        val credit = creditCell.statementAmount()
        val amount = row.getOrNull(amountCol).statementAmount()
        val description = row.getOrNull(descriptionCol).orEmpty().trim().take(500)
        val kind = row.getOrNull(typeCol).orEmpty().trim().lowercase()
        val signed = when {
            debit == null && !debitCell.isEmptyMovement() -> null
            credit == null && !creditCell.isEmptyMovement() -> null
            debit != null && credit != null -> null
            debit != null -> -kotlin.math.abs(debit)
            credit != null -> kotlin.math.abs(credit)
            amount == null -> null
            kind in sourceIncome -> kotlin.math.abs(amount)
            kind in sourceExpense -> -kotlin.math.abs(amount)
            kind.isBlank() -> amount
            else -> null
        }
        val date = row.getOrNull(dateCol)?.let { parseStatementDate(it, zone) }
        val label = if ((signed ?: 0L) > 0) "Dana masuk" else "Pembayaran"
        StatementRow("$label\nNominal Rp ${signed?.let { kotlin.math.abs(it) } ?: ""}\nCatatan: $description",
            date, signed, description, isStatement = true)
    }
}

private fun parseStatementDate(value: String, zone: TimeZone): Instant? {
    val date = value.trim()
    return runCatching { Instant.parse(date) }.getOrNull()
        ?: runCatching { LocalDateTime.parse(date).toInstant(zone) }.getOrNull()
        ?: runCatching { LocalDate.parse(date).atStartOfDayIn(zone) }.getOrNull()
        ?: ReceiptParserEngine.parseTimestamp(date, zone)
}

private fun String?.isEmptyMovement(): Boolean =
    isNullOrBlank() || trim() in setOf("-", "–", "—", "0", "0,00", "0.00")

private fun String?.statementAmount(): Long? {
    val value = this?.trim() ?: return null
    if (!statementMoney.matches(value) || value.count { it in "+-−" } > 1) return null
    val negative = value.any { it == '-' || it == '−' }
    val digits = value.filter { it.isDigit() || it == '.' || it == ',' }
    val amount = digits.removeSuffix(",00").removeSuffix(".00").replace(".", "").replace(",", "")
        .toLongOrNull()?.takeIf { it > 0 } ?: return null
    return if (negative) -amount else amount
}

private fun csvRows(text: String, delimiter: Char): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    val row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var index = 0
    fun finishRow() {
        row.add(field.toString())
        field.clear()
        if (row.any(String::isNotBlank)) rows.add(row.toList())
        row.clear()
    }
    while (index < text.length) {
        when (val char = text[index++]) {
            '"' -> if (quoted && text.getOrNull(index) == '"') {
                field.append('"')
                index++
            } else quoted = !quoted
            delimiter -> if (quoted) field.append(char) else {
                row.add(field.toString())
                field.clear()
            }
            '\n' -> if (quoted) field.append(char) else finishRow()
            '\r' -> if (quoted) field.append(char)
            else -> field.append(char)
        }
    }
    if (field.isNotEmpty() || row.isNotEmpty()) finishRow()
    return rows
}
