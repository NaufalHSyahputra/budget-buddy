package app.financialgps.sync

import kotlin.io.encoding.Base64

internal val syncBase64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

internal interface SyncCryptoProvider {
    suspend fun randomBytes(count: Int): ByteArray
    suspend fun derive(passphrase: String, salt: ByteArray): ByteArray
    suspend fun sha256(bytes: ByteArray): ByteArray
    suspend fun encrypt(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray
    suspend fun decrypt(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray
}

internal class SyncFieldCipher(private val crypto: SyncCryptoProvider, private val key: ByteArray) {
    init { require(key.size == 32) }

    suspend fun verifier(): String = syncBase64.encode(crypto.sha256(key + "budgetbuddy-verify".encodeToByteArray()))

    suspend fun encrypt(value: String): String {
        val iv = crypto.randomBytes(12)
        return prefix + syncBase64.encode(iv + crypto.encrypt(key, iv, value.encodeToByteArray()))
    }

    suspend fun decrypt(value: String): String {
        require(value.startsWith(prefix)) { "Expected an encrypted field" }
        val payload = syncBase64.decode(value.removePrefix(prefix))
        require(payload.size >= 28)
        return crypto.decrypt(key, payload.copyOfRange(0, 12), payload.copyOfRange(12, payload.size))
            .decodeToString(throwOnInvalidSequence = true)
    }

    suspend fun transform(row: SyncRecord, encrypt: Boolean): SyncRecord =
        row.copy(fields = row.fields.mapValues { (name, value) ->
            if (value !is SqlValue.Text || row.table.byName[name]?.sensitive != true) value
            else SqlValue.Text(if (encrypt) encrypt(value.value) else decrypt(value.value))
        })

    fun clear() = key.fill(0)

    companion object {
        const val prefix = "enc:v1:"
    }
}

internal fun constantTimeEqual(first: String, second: String): Boolean {
    if (first.length != second.length) return false
    var difference = 0
    for (index in first.indices) difference = difference or (first[index].code xor second[index].code)
    return difference == 0
}
