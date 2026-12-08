package app.financialgps.sync

import kotlinx.serialization.json.*

private const val pairPrefix = "budgetbuddy://pair?data="

internal data class PairingBundle(val url: String, val token: String, val e2ee: Boolean, val salt: String?) {
    init {
        tursoEndpoint(url)
        require(token.length in 1..8192 && token.all { it in '!'..'~' }) { "Enter a valid Turso auth token" }
        require(e2ee == (salt != null) && (salt == null || syncBase64.decode(salt).size == 16))
    }

    fun encode(): String {
        val payload = buildJsonObject {
            put("v", 1); put("url", url); put("token", token); put("e2ee", e2ee); put("salt", salt)
        }
        return pairPrefix + syncBase64.encode(payload.toString().encodeToByteArray())
    }

    override fun toString() = "PairingBundle(e2ee=$e2ee)"

    companion object {
        fun decode(value: String): PairingBundle {
            val uri = value.trim()
            require(uri.startsWith(pairPrefix) && uri.length <= 16_384)
            val payload = uri.removePrefix(pairPrefix)
            require(payload.isNotEmpty() && payload.all { it.isAsciiBase64Url() })
            val json = Json.parseToJsonElement(syncBase64.decode(payload).decodeToString(throwOnInvalidSequence = true)).jsonObject
            require(json.getValue("v").jsonPrimitive.int == 1)
            fun string(name: String): String = json.getValue(name).jsonPrimitive.also { require(it.isString) }.content
            val encrypted = json.getValue("e2ee").jsonPrimitive.also { require(!it.isString) }.boolean
            val salt = json["salt"].takeUnless { it == null || it == JsonNull }?.jsonPrimitive?.also { require(it.isString) }?.content
            return PairingBundle(tursoEndpoint(string("url")), string("token"), encrypted, salt)
        }

        private fun Char.isAsciiBase64Url() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this == '-' || this == '_'
    }
}
