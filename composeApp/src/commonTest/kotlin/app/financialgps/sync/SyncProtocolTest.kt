package app.financialgps.sync

import app.financialgps.AppInfo
import app.financialgps.sync.qr.QrCode
import kotlinx.serialization.json.Json
import kotlin.test.*

class SyncProtocolTest {
    @Test
    fun releaseAndClockWidth() {
        assertEquals("1.9.0", AppInfo.VERSION_NAME)
        assertEquals(17, AppInfo.VERSION_CODE)
        val clock = HybridLogicalClock("device-a")
        assertEquals("0000000000001000:000000:device-a", clock.tick(1000))
        val later = clock.tick(900)
        assertEquals("0000000000001000:000001:device-a", later)
        val incoming = "0000000000200000:000017:device-b"
        assertEquals("0000000000200000:000018:device-a", clock.update(incoming, 901))
        assertTrue(clock.tick(1002) > incoming)
        val rollover = HybridLogicalClock("device", "0000000000000001:999999:device")
        assertEquals("0000000000000002:000000:device", rollover.tick(1))
    }

    @Test
    fun endpointAndPairingBundleValidateBeforeUse() {
        val original = PairingBundle("https://my-db.turso.io/v2/pipeline", "header.payload.signature", true,
            syncBase64.encode(ByteArray(16) { it.toByte() }))
        assertEquals(original, PairingBundle.decode(original.encode()))
        assertTrue(original.encode().startsWith("budgetbuddy://pair?data="))
        assertEquals(original.url, tursoEndpoint("libsql://my-db.turso.io"))
        for (bad in listOf("http://my-db.turso.io", "https://username:secret@my-db.turso.io", "https://my-db.turso.io/?foo=bar")) {
            assertFailsWith<IllegalArgumentException> { tursoEndpoint(bad) }
        }
        assertFails { PairingBundle.decode("budgetbuddy://pair?data=bad+bytes") }
        assertFails { PairingBundle.decode("another-app://pair?data=bad") }
        assertFails { PairingBundle.decode("budgetbuddy://pair?data=" + syncBase64.encode("""{"v":2}""".encodeToByteArray())) }
        val qr = QrCode.encodeText(original.encode(), QrCode.Ecc.LOW)
        assertTrue(qr.size >= 21)
        assertTrue(qr[0, 0])
    }

    @Test
    fun extraRemoteColumnsAreIgnoredAndLargeAmountsStayExact() {
        val table = syncTables.single { it.local == "transactions" }
        val large = SqlValue.Integer(9_007_199_254_740_993L)
        val row = AdditiveSchemaGuard.decode(table, mapOf(
            "id" to SqlValue.Text("transaction"), "updated_hlc" to SqlValue.Text("0000000000000020:000007:phone"),
            "origin_device_id" to SqlValue.Text("phone"), "amount" to large,
            "future_column" to SqlValue.Text("future clients own this"),
        ))
        assertEquals(mapOf("amount" to large), row.fields)
        assertEquals(large, decodeHranaValue(Json.parseToJsonElement(large.hrana().toString())))
        assertEquals(SqlValue.Real(1.25), decodeHranaValue(SqlValue.Real(1.25).hrana()))
        assertContentEquals(byteArrayOf(0, -1), (decodeHranaValue(SqlValue.Blob(byteArrayOf(0, -1)).hrana()) as SqlValue.Blob).value)
    }

    @Test
    fun financialTombstonesWinOverOfflineEdits() {
        val table = syncTables.single { it.local == "transactions" }
        val old = SyncRecord(table, "tx", "0000000000000010:000000:phone", "phone", null, emptyMap())
        val latest = old.copy(hlc = "0000000000000100:000000:laptop", device = "laptop")
        assertFalse(shouldApplySyncRecord(latest.hlc, false, old))
        assertTrue(shouldApplySyncRecord(old.hlc, false, latest))
        assertTrue(shouldApplySyncRecord(latest.hlc, false, old.copy(deletedAt = 100L)))
        assertFalse(shouldApplySyncRecord(old.hlc, true, latest))
    }
}

internal suspend fun verifySyncCrypto(crypto: SyncCryptoProvider) {
    val salt = ByteArray(16) { it.toByte() }
    val key = crypto.derive("a sync passphrase", salt)
    val cipher = SyncFieldCipher(crypto, key)
    val first = cipher.encrypt("Rekening 123456789")
    val second = cipher.encrypt("Rekening 123456789")
    assertTrue(first.startsWith("enc:v1:"))
    val a = syncBase64.decode(first.removePrefix("enc:v1:"))
    val b = syncBase64.decode(second.removePrefix("enc:v1:"))
    assertFalse(a.take(12) == b.take(12))
    assertEquals("Rekening 123456789", cipher.decrypt(first))
    val incorrect = SyncFieldCipher(crypto, crypto.derive("an incorrect passphrase", salt))
    assertFalse(constantTimeEqual(cipher.verifier(), incorrect.verifier()))
    assertFails { incorrect.decrypt(first) }
    cipher.clear()
    incorrect.clear()
}
