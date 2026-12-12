package app.financialgps.automation

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal enum class AutomationSource { NOTIFICATION, URI_TX, URI_TEMPLATE, URI_INGEST, OCR_SHARE, VOICE }
internal enum class DraftType { EXPENSE, INCOME, TRANSFER, DEBT, SAVINGS_TOPUP }
internal enum class ClassifierTier { URI_STRUCTURED, V1_8_1_SMART_RULE, DETERMINISTIC_RULE, MERCHANT_MEMORY, LOCAL_SLM }
internal enum class StagingStatus { PENDING, CONFIRMED, AUTO_POSTED, DISMISSED }

@Serializable
internal data class ProgrammableTransactionPayload(
    val type: String? = null,
    val amount: Long? = null,
    val adminFee: Long? = null,
    val fromWalletId: String? = null,
    val fromWallet: String? = null,
    val fromAccountNumber: String? = null,
    val toWalletId: String? = null,
    val toWallet: String? = null,
    val toAccountNumber: String? = null,
    val savingsPocketId: String? = null,
    val savingsPocket: String? = null,
    val categoryId: String? = null,
    val category: String? = null,
    val note: String? = null,
    val transactionDate: String? = null,
    val debtDirection: String? = null,
    val counterparty: String? = null,
    val lentAmount: Long? = null,
    val dueDate: String? = null,
    val templateId: String? = null,
    val templateName: String? = null,
    val rawText: String? = null,
    val source: String? = null,
    val autoPost: Boolean = false,
    val token: String? = null,
    @kotlinx.serialization.Transient val validationError: String? = null,
) {
    fun withoutKey() = copy(token = null)

    companion object {
        private val wholeIdr = Regex("""\d+|\d{1,3}(?:[.]\d{3})+|\d{1,3}(?:[,]\d{3})+""")
        private val moneyNames = setOf("amount", "adminFee", "lentAmount")
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(parameters: Map<String, String>): ProgrammableTransactionPayload? = runCatching {
            val fields = parameters["payload"]?.let { json.parseToJsonElement(it).jsonObject }
                ?: JsonObject(parameters.mapValues { JsonPrimitive(it.value) })
            var invalidAmount = false
            val normalized = fields.mapValues { (key, value) ->
                when (key) {
                    in moneyNames -> {
                        val valueText = value.jsonPrimitive.contentOrNull?.trim()
                        val amount = valueText?.takeIf(wholeIdr::matches)
                            ?.replace(".", "")?.replace(",", "")?.toLongOrNull()
                        if (valueText != null && amount == null) invalidAmount = true
                        amount?.let(::JsonPrimitive) ?: kotlinx.serialization.json.JsonNull
                    }
                    "autoPost" -> JsonPrimitive(value.jsonPrimitive.content.equals("true", ignoreCase = true))
                    else -> value
                }
            }
            val payload = json.decodeFromJsonElement(serializer(), JsonObject(normalized))
            payload.copy(note = payload.note?.trim()?.take(200), rawText = payload.rawText?.trim()?.take(1_000),
                validationError = if (invalidAmount) "Check the amount in this link" else null,
                autoPost = payload.autoPost && !invalidAmount)
        }.getOrElse { ProgrammableTransactionPayload(validationError = "This automation link has an invalid payload") }
    }
}
