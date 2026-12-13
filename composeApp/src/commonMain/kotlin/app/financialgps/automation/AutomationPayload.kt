package app.financialgps.automation

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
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
    val requestId: String? = null,
    @kotlinx.serialization.Transient val validationError: String? = null,
    @kotlinx.serialization.Transient val notificationKey: String? = null,
) {
    fun withoutCredentials() = copy(token = null, requestId = null)

    companion object {
        private val wholeIdr = Regex("""\d+|\d{1,3}(?:[.]\d{3})+|\d{1,3}(?:[,]\d{3})+""")
        private val moneyNames = setOf("amount", "adminFee", "lentAmount")
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(parameters: Map<String, String>): ProgrammableTransactionPayload? = runCatching {
            val fields = parameters["payload"]?.let {
                require(parameters.keys.all { key -> key == "payload" || key == "route" })
                json.decodeFromString(UniqueJsonObject, it)
            }
                ?: JsonObject(parameters.mapValues { JsonPrimitive(it.value) })
            var invalidAmount = false
            val normalized = fields.mapValues { (key, value) ->
                when (key) {
                    in moneyNames -> {
                        val primitive = value.jsonPrimitive
                        val valueText = primitive.contentOrNull?.trim()
                        val amount = valueText?.takeIf { wholeIdr.matches(it) && (primitive.isString || it.all(Char::isDigit)) }
                            ?.replace(".", "")?.replace(",", "")?.toLongOrNull()
                        if (valueText != null && amount == null) invalidAmount = true
                        amount?.let(::JsonPrimitive) ?: kotlinx.serialization.json.JsonNull
                    }
                    "autoPost" -> JsonPrimitive(when (value.jsonPrimitive.content.lowercase()) {
                        "true" -> true
                        "false" -> false
                        else -> error("Invalid automatic posting flag")
                    })
                    else -> value
                }
            }
            val payload = json.decodeFromJsonElement(serializer(), JsonObject(normalized))
            val error = when {
                invalidAmount -> "Check the amount in this link"
                payload.requestId != null && !validAutomationRequestId(payload.requestId) -> "Check the request ID in this link"
                else -> null
            }
            payload.copy(note = payload.note?.trim()?.take(200), rawText = payload.rawText?.trim()?.take(1_000),
                validationError = error, autoPost = payload.autoPost && error == null)
        }.getOrElse { ProgrammableTransactionPayload(validationError = "This automation link has an invalid payload") }
    }
}

private val requestIdPattern = Regex("[A-Za-z0-9._:-]{1,128}")
internal fun validAutomationRequestId(value: String?) = value != null && requestIdPattern.matches(value)

private val automationKeyPattern = Regex("bb_[0-9a-fA-F]{16}")
internal fun String.redactAutomationKeys() = automationKeyPattern.replace(this, "[redacted]")

internal object UniqueJsonObject : KSerializer<JsonObject> {
    override val descriptor = MapSerializer(String.serializer(), JsonElement.serializer()).descriptor

    override fun deserialize(decoder: Decoder): JsonObject = decoder.decodeStructure(descriptor) {
        val fields = mutableMapOf<String, JsonElement>()
        while (true) {
            val keyIndex = decodeElementIndex(descriptor)
            if (keyIndex == CompositeDecoder.DECODE_DONE) break
            val key = decodeStringElement(descriptor, keyIndex)
            val valueIndex = decodeElementIndex(descriptor)
            require(valueIndex == keyIndex + 1 && key !in fields)
            fields[key] = decodeSerializableElement(descriptor, valueIndex, JsonElement.serializer())
        }
        JsonObject(fields)
    }

    override fun serialize(encoder: Encoder, value: JsonObject) =
        encoder.encodeSerializableValue(JsonObject.serializer(), value)
}
