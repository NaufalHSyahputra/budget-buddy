package app.financialgps.sync

import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object JvmSyncCrypto : SyncCryptoProvider {
    private val random = SecureRandom()

    override suspend fun randomBytes(count: Int) = ByteArray(count).also(random::nextBytes)

    override suspend fun derive(passphrase: String, salt: ByteArray): ByteArray = withContext(Dispatchers.Default) {
        val password = passphrase.toCharArray()
        val spec = PBEKeySpec(password, salt, 100_000, 256)
        try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } catch (_: NoSuchAlgorithmException) {
            // Android 7 has HmacSHA256, but may lack its PBKDF2 SecretKeyFactory.
            deriveUsingMac(passphrase, salt)
        } finally {
            spec.clearPassword()
            password.fill('\u0000')
        }
    }

    private fun deriveUsingMac(passphrase: String, salt: ByteArray): ByteArray {
        val password = passphrase.encodeToByteArray()
        val mac = Mac.getInstance("HmacSHA256")
        try {
            mac.init(SecretKeySpec(if (password.isEmpty()) byteArrayOf(0) else password, "HmacSHA256"))
            // A 256-bit key needs exactly one PBKDF2 block with HmacSHA256.
            val block = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
            val result = block.copyOf()
            repeat(99_999) {
                mac.update(block)
                mac.doFinal(block, 0)
                for (index in block.indices) result[index] = (result[index].toInt() xor block[index].toInt()).toByte()
            }
            block.fill(0)
            return result
        } finally {
            password.fill(0)
        }
    }

    override suspend fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    override suspend fun encrypt(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray =
        crypt(Cipher.ENCRYPT_MODE, key, iv, plaintext)

    override suspend fun decrypt(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray =
        crypt(Cipher.DECRYPT_MODE, key, iv, ciphertext)

    private fun crypt(mode: Int, key: ByteArray, iv: ByteArray, content: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            doFinal(content)
        }
}
