package app.financialgps.receipts

import app.financialgps.domain.Account
import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ReceiptContentTest {
    @Test
    fun notesUseLabelThenServiceThenChannelThenSource() {
        assertEquals("Patungan makan siang", receipt("myBCA", "BI-FAST", "Berita Transfer",
            "Patungan makan siang Rp 75.000 04/12/2026 12:30 No. Ref 123", "Nominal Rp 75.000").note)
        assertEquals("Token Listrik / PLN", receipt("GoPay", "Berita -", "Token Listrik", "TOTAL 50.000").note)
        assertEquals("Pembayaran QRIS", receipt("myBCA", "Catatan Tidak ada catatan", "QRIS", "Total 50.000").note)
        assertEquals("Transfer BI-FAST ke BCA", receipt("Livin'", "BI-FAST", "Ke BCA", "Nominal 5.000").note)
        assertEquals("Transaksi via Blu", receipt("Blu", "TOTAL 50.000").note)
        assertEquals("", receipt("Something", "TOTAL 50.000").note)
        assertTrue(receipt("Catatan " + "Makanan keluarga ".repeat(10), "TOTAL 500").note.length <= 80)
    }

    @Test
    fun thermalTotalsIgnoreTenderAndChangeAndNormalizeBothRetailFormats() {
        val debit = wallet(1, "BCA Debit", "1234567890")
        val indomaret = receipt("PT. INDOMARCO PRISMATAMA", "Kasir: Ani", "======", "AQUA AIR MINERAL 600ML",
            "2 x 3.500 7.000", "ULTRA MILK COKLAT 250ML", "1 8.000 8.000", "POTONGAN 1.000",
            "TOTAL BELANJA 14.000", "TUNAI 100.000", "KEMBALI 86.000", "DEBIT BCA", accounts = listOf(debit))
        assertEquals("Indomaret", indomaret.title)
        assertEquals("Aqua Air Mineral 600ml, Ultra Milk Coklat 250ml", indomaret.note)
        assertEquals(14_000L, indomaret.amount)
        assertEquals(debit.id, indomaret.accountId)
        assertTrue(indomaret.hasRetailItems)
        val alfamart = receipt("PT. SUMBER ALFARIA TRIJAYA", "----", "WHISKAS 2 3,500 7,000", "PPN 5.000",
            "KANTONG PLASTIK 500", "TOTAL 7.000", "TUNAI 50.000", "KEMBALI 43.000")
        assertEquals("Alfamart", alfamart.title)
        assertEquals("Whiskas", alfamart.note)
        assertEquals(7_000L, alfamart.amount)
        val noisy = receipt("Superindo", "Kasir", "B@@*%^::/?#", "TUNAI Rp 100.000", "KEMBALI Rp 50.000", "QRIS")
        assertNull(noisy.amount)
        assertEquals("Pembayaran QRIS", noisy.note)
    }

    @Test
    fun numericDirectionsMatchInternalRouteAndKeepAdminFeeSeparate() {
        val from = wallet(1, "Mandiri", "3212345678")
        val to = wallet(2, "GoPay", "0812-3456-7890", "Naufal Hakim")
        val wrong = wallet(3, "Blu", "1112347890", "Agus Putra")
        val parsed = receipt("Livin' by Mandiri", "Rekening Asal", "3212345678",
            "Penerima", "Naufal Hakim", "****7890", "Nominal 200.000", "BI-FAST Rp 2.500",
            "Total Transfer 202.500", accounts = listOf(from, wrong, to))
        assertTrue(parsed.matchedInternal)
        assertEquals(TransactionType.TRANSFER, parsed.type)
        assertEquals(from.id, parsed.accountId)
        assertEquals(to.id, parsed.toAccountId)
        assertEquals(200_000L, parsed.amount)
        assertEquals(2_500L, parsed.adminFee)
        assertNull(parsed.externalAccountKey)
        val external = receipt("Livin'", "Dari 3212345678", "Tujuan 1234569870", "Nominal 50.000",
            "Biaya Admin 2.500", accounts = listOf(from, to))
        assertEquals("1234569870", external.externalAccountKey)
        assertEquals(52_500L, external.amount)
        assertEquals(TransactionType.EXPENSE, external.type)
    }

    private fun receipt(vararg rows: String, accounts: List<Account> = emptyList()) =
        ReceiptParserEngine.parse(rows.mapIndexed { i, row -> OcrTextLine(row, 0f, i * 0.03f, 1f, i * 0.03f + 0.01f) }, accounts)

    private fun wallet(id: Long, name: String, number: String, holder: String? = null) =
        Account(id, AccountDetails(name, AccountGroup.BANK, accountNumber = number, accountHolderName = holder),
            0, id, Instant.fromEpochMilliseconds(0))
}
