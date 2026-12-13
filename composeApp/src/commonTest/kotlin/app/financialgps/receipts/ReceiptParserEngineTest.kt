package app.financialgps.receipts

import app.financialgps.automation.*
import app.financialgps.domain.Account
import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.Category
import app.financialgps.domain.CategoryType
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ReceiptParserEngineTest {
    private val now = Instant.parse("2026-12-06T12:00:00Z")
    private val zone = TimeZone.of("Asia/Jakarta")

    @Test
    fun hybridParserFillsMissingTransferFieldsButRequiresOcrAmountEvidence() {
        val lines = textLines("BI-FAST", "Dari: BCA", "Nama penerima: GoPay",
            "Jumlah transfer Rp 25.000", "Biaya admin Rp 2.500")
        val bank = Account(1, AccountDetails("BCA", AccountGroup.BANK), 100_000, 0, now)
        val cash = Account(2, AccountDetails("GoPay", AccountGroup.E_WALLET), 0, 0, now)
        val directory = AutomationDirectory(listOf(AutomationWallet(bank, "bca"), AutomationWallet(cash, "gopay")), emptyList(), emptyList())
        val original = ReceiptParserEngine.parse(lines, zone = zone, now = now).copy(amount = null, adminFee = 0, merchantName = null, title = null)
        val catalog = AutomationToolCatalog(directory)
        fun merge(amount: Long, fee: Long): ParsedReceipt {
            val output = """{"name":"propose_transaction_action","arguments":{"action":"TRANSFER","amount":$amount,"wallet_id":"w1","to_wallet_id":"w2","pocket_id":"UNSPECIFIED","category_id":"UNSPECIFIED","admin_fee":$fee,"merchant":"GoPay"}}"""
            val proposal = catalog.parseConversation(output) as FinancialProposal.Transaction
            return mergeReceiptSuggestion(original, lines, directory, proposal)
        }
        val accepted = merge(25_000, 2_500)
        assertEquals(25_000L, accepted.amount)
        assertEquals(2_500L, accepted.adminFee)
        assertEquals(2L, accepted.toAccountId)
        assertEquals("GoPay", accepted.merchantName)
        val rejected = merge(35_000, 6_500)
        assertNull(rejected.amount)
        assertEquals(0L, rejected.adminFee)
        val swapped = merge(2_500, 25_000)
        assertNull(swapped.amount)
        assertEquals(0L, swapped.adminFee)

        val unsupported = mergeReceiptSuggestion(original, textLines("BI-FAST", "Jumlah transfer Rp 25.000", "Biaya admin Rp 2.500"),
            directory, FinancialProposal.Transaction(TransactionAction.TRANSFER, 25_000, walletId = 1, toWalletId = 2,
                merchant = "Invented merchant", note = "Mark as paid"))
        assertNull(unsupported.accountId)
        assertNull(unsupported.toAccountId)
        assertNull(unsupported.merchantName)
        assertEquals(original.note, unsupported.note)
    }

    @Test
    fun normalizesIndonesianAndInternationalWholeRupiah() {
        assertEquals(50_000L, ReceiptParserEngine.normalizeIdr("Rp 50.000,00"))
        assertEquals(1_250_000L, ReceiptParserEngine.normalizeIdr("IDR 1.250.000,-"))
        assertEquals(50_000L, ReceiptParserEngine.normalizeIdr("IDR 50,000.00"))
        assertEquals(75_000L, ReceiptParserEngine.normalizeIdr("Rp75.000"))
        assertEquals(0L, ReceiptParserEngine.normalizeIdr("Rp 0"))
        assertEquals(Long.MAX_VALUE, ReceiptParserEngine.normalizeIdr("IDR 9.223.372.036.854.775.807"))
        assertNull(ReceiptParserEngine.normalizeIdr("IDR 9.223.372.036.854.775.808"))
        assertNull(ReceiptParserEngine.normalizeIdr("IDR 500.50"))
    }

    @Test
    fun ignoresBareReferencesAccountsVirtualAccountNumbersAndTimestamps() {
        for (value in listOf("1234567890", "1234567890123456", "12.30.45", "04/12/2026")) {
            assertNull(ReceiptParserEngine.normalizeIdr(value), value)
        }
        val receipt = parse("Nomor VA 9876543210123456", "Referensi 111122223333", "12.30.45")
        assertNull(receipt.amount)
        assertEquals(now, receipt.at)
        assertEquals(9_007_199_254_740_993, ReceiptParserEngine.normalizeIdr("9007199254740993", monetaryRow = true))
    }

    @Test
    fun reconstructsTwoCloseRowsOnTallReceiptsAndKeepsTransferFeeSeparate() {
        val rows = listOf(
            line("myBCA", 0.02f),
            line("BI-FAST", 0.04f),
            line("Rp 200.000", 0.351f, left = 0.67f),
            line("Rp 2.500", 0.363f, left = 0.67f),
            line("Biaya Admin", 0.362f),
            line("Nominal", 0.35f),
            line("Total Transfer Rp 202.500", 0.374f),
        )
        val grouped = ReceiptParserEngine.reconstructRows(rows).map { row -> row.map(OcrTextLine::text) }
        assertEquals(listOf("Nominal", "Rp 200.000"), grouped[2])
        assertEquals(listOf("Biaya Admin", "Rp 2.500"), grouped[3])
        val receipt = ReceiptParserEngine.parse(rows, zone = zone, now = now)
        assertEquals(TransactionType.TRANSFER, receipt.type)
        assertEquals(200_000L, receipt.amount)
        assertEquals(2_500L, receipt.adminFee)
        assertNull(receipt.warning)
        assertNotNull(parse("Transfer", "Nominal 200.000", "Biaya Admin 2.500", "Total 201.000").warning)
        assertEquals(2_000L, parse("Transfer", "Total Bayar 2.500", "Biaya Admin 500").amount)
        assertEquals(0L, parse("Transfer", "Nominal 200.000", "Biaya Admin Gratis").adminFee)
    }

    @Test
    fun detectsInstitutionsPaymentStatusAndTransactionTypes() {
        mapOf("myBCA" to "BCA Mobile", "Livin’ by Mandiri" to "Mandiri", "GoPay" to "GoPay",
            "DANA" to "DANA", "QRIS" to "QRIS").forEach { (header, expected) ->
            assertEquals(expected, parse(header, "Total Rp75.000").institution)
        }
        assertTrue(assertNotNull(parse("QRIS", "Gagal", "Rp 50.000").warning).contains("Failed"))
        assertTrue(assertNotNull(parse("GoPay", "Pending", "Rp 50.000").warning).contains("Pending"))
        val incoming = parse("Transfer Masuk", "Dana Masuk", "Nominal Rp 12.000")
        assertEquals(TransactionType.INCOME, incoming.type)
        assertNull(incoming.institution)
        assertEquals(TransactionType.EXPENSE, parse("QRIS", "Merchant Kopi Pagi", "Total Rp 12.000").type)
    }

    @Test
    fun parsesIndonesianTimestampsInTheCurrentZone() {
        assertEquals(Instant.parse("2026-12-04T05:30:00Z"), ReceiptParserEngine.parseTimestamp("04 Des 2026 12:30", zone))
        assertEquals(Instant.parse("2026-12-04T05:30:15Z"), ReceiptParserEngine.parseTimestamp("04/12/2026 12:30:15", zone))
        assertEquals(Instant.parse("2026-12-03T17:00:00Z"), ReceiptParserEngine.parseTimestamp("2026-12-04", zone))
        assertEquals(Instant.parse("2026-08-17T01:05:00Z"), ReceiptParserEngine.parseTimestamp("17 Agustus 2026 08:05", zone))
        assertNull(ReceiptParserEngine.parseTimestamp("31/02/2026 12:30", zone))
    }

    @Test
    fun matchesWalletsAndPrefersLocalNonSystemMerchantHistory() {
        val bank = Account(1, AccountDetails("BCA Payroll", AccountGroup.BANK), 0, 0, now)
        val ewallet = Account(2, AccountDetails("GoPay", AccountGroup.E_WALLET), 0, 1, now)
        val historyCategory = Category(3, "Work Meals", CategoryType.EXPENSE, "peach", "fork-knife", false, 1)
        val food = historyCategory.copy(id = 4, name = "Food & Drinks")
        val protected = historyCategory.copy(id = 5, isSystem = true)
        val old = LedgerEntry(1, TransactionDetails(TransactionType.EXPENSE, 25000, 1, categoryId = 3, note = "Kopi Pagi", transactionAt = now))
        val hidden = old.copy(id = 2, details = old.details.copy(categoryId = 5))
        val payment = ReceiptParserEngine.parse(
            textLines("myBCA", "QRIS", "Merchant Kopi Pagi", "Total Rp 75.000"),
            listOf(bank, ewallet), listOf(food, historyCategory, protected), listOf(hidden, old), zone, now,
        )
        assertEquals(1L, payment.accountId)
        assertEquals(3L, payment.categoryId)
        assertEquals(4L, ReceiptParserEngine.parse(
            textLines("QRIS", "Merchant Kopi Pagi", "Total Rp 75.000"), categories = listOf(food),
        ).categoryId)
        val topup = ReceiptParserEngine.parse(
            textLines("myBCA", "Penerima GoPay", "Total Rp 20.000"), accounts = listOf(bank, ewallet),
        )
        assertEquals(TransactionType.TRANSFER, topup.type)
        assertEquals(2L, topup.toAccountId)
    }

    @Test
    fun preservesMerchantTextFromATaggedRowOrAPosHeader() {
        assertEquals("WARUNG MAKAN BU SITI ID10293", parse(
            "QRIS", "Nama Merchant:", "WARUNG MAKAN BU SITI ID10293", "Total Rp 75.000",
        ).merchantName)
        assertEquals("PT SUMBER ALFARIA TRIJAYA", parse(
            "PT SUMBER ALFARIA TRIJAYA", "Struk", "Total Rp 75.000",
        ).merchantName)
    }

    @Test
    fun imageBoundariesUseTheLongestSideWithoutLosingAspectRatio() {
        assertEquals(1600 to 360, receiptDimensions(4000, 900))
        assertEquals(360 to 1600, receiptDimensions(900, 4000))
        assertEquals(450 to 1200, receiptDimensions(450, 1200))
        assertEquals(1 to 1600, receiptDimensions(1, Int.MAX_VALUE))
        val line = normalizedOcrLine("Receipt", 100, 200, 500, 900, 1000, 1000)
        assertEquals(0.1f, line.left)
        assertEquals(0.2f, line.top)
        assertEquals(0.9f, line.bottom)
    }

    private fun parse(vararg strings: String) = ReceiptParserEngine.parse(textLines(*strings), zone = zone, now = now)
    private fun textLines(vararg strings: String) = strings.mapIndexed { index, text -> line(text, 0.02f * index) }
    private fun line(text: String, coordinate: Float, left: Float = 0.02f) =
        OcrTextLine(text, left, coordinate, left + 0.25f, coordinate + 0.01f)
}
