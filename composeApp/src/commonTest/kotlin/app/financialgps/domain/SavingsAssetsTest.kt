package app.financialgps.domain

import app.financialgps.data.GOLD_AUTO_INTERVAL
import app.financialgps.data.GOLD_MANUAL_INTERVAL
import app.financialgps.data.GoldPriceSyncService
import app.financialgps.data.goldRefreshDue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class SavingsAssetsTest {
    private val now = Instant.parse("2026-12-06T02:00:00Z")
    private val start = LocalDate(2026, 12, 6)
    private val maturity = LocalDate(2027, 3, 6)

    @Test
    fun investmentsDefaultOffWithoutRemovingAnyPosition() {
        val savings = SavingsAsset("pocket", AssetDetails("Emergency fund", AssetType.SAVINGS_POCKET, start), 300_000, null, true)
        val deposit = deposit(2_000_000)
        val assets = AssetBook(holdings = listOf(savings, deposit))
        assertFalse(FeatureFlag.INVESTMENTS.defaultEnabled)
        assertEquals(listOf(savings), assets.visible)
        assertEquals(2_300_000L, NetBalanceCalculator.calculate(emptyList(), emptyList(), assets).netBalance)
        val enabled = assets.copy(flags = mapOf(FeatureFlag.INVESTMENTS to true))
        assertEquals(2_300_000L, NetBalanceCalculator.calculate(emptyList(), emptyList(), enabled).netBalance)
        assertEquals(listOf(savings, deposit), enabled.copy(flags = emptyMap()).holdings)
    }

    @Test
    fun balancesAndHistoricalNetAreNeutralWhenFundingAssets() {
        val account = Account(1, AccountDetails("Blu", AccountGroup.BANK), 5_000_000, 0, now)
        val asset = deposit(5_000_000)
        val category = Category(2, "Balance Correction", CategoryType.SYSTEM, "indigo", "coins", true, 0)
        val tx = LedgerEntry(1, TransactionDetails(TransactionType.EXPENSE, 5_000_000, 1,
            categoryId = category.id, transactionAt = now), assetId = asset.id, isAssetTransfer = true)
        val event = AssetEvent(1, asset.id, AssetGroup.INVESTMENT, AssetEventKind.OPEN, 5_000_000, -5_000_000,
            tx.id, null, false, now)
        val book = AssetBook(mapOf(FeatureFlag.INVESTMENTS to true), listOf(asset), listOf(event))
        val range = DateRange(start, start)
        val result = NetBalanceCalculator.reconstruct(range, start, TimeZone.UTC, listOf(account), listOf(tx),
            emptyList(), emptyList(), book)
        assertEquals(10_000_000L, result.opening)
        assertEquals(10_000_000L, result.current.netBalance)
        assertEquals(10_000_000L, result.points.single().amount)
        assertEquals(result, NetBalanceCalculator.reconstruct(range, start, TimeZone.UTC, listOf(account), listOf(tx),
            emptyList(), emptyList(), book.copy(flags = mapOf(FeatureFlag.INVESTMENTS to false))))
        assertEquals(TransactionType.TRANSFER, tx.ledgerType)
        assertFalse(ReportsAnalyticsEngine.includes(tx, category))
        assertEquals(-5_000_000L, AssetAccounting.allocation(5_000_000, 1))
        assertEquals(0L, AssetAccounting.allocation(5_000_000, null))
        assertEquals(500_000L, AssetAccounting.dailyAllowance(10_000_000, 0, -5_000_000, 10))
    }

    @Test
    fun interestAndTaxObserveTheThresholdAndWholeRupiahRounding() {
        assertFalse(AssetAccounting.defaultTax(7_500_000L))
        assertTrue(AssetAccounting.defaultTax(7_500_001L))
        assertEquals(DepositInterest(135_616L, 27_123L),
            AssetAccounting.interest(10_000_000L, 5.5, start, maturity, true))
        assertEquals(101_712L, AssetAccounting.interest(7_500_000L, 5.5, start, maturity, false).net)
        assertEquals(108_493L, AssetAccounting.interest(10_000_000L, 5.5, start, maturity, true).net)
        assertEquals(LocalDate(2027, 3, 28), AssetAccounting.rolloverMaturity(
            LocalDate(2027, 1, 31), LocalDate(2027, 2, 28), LocalDate(2027, 2, 28)))
    }

    @Test
    fun quantityAndProportionalSaleMathStayExactAboveDoublePrecision() {
        assertEquals(2_500_001L, parseAssetMicros("2,500001"))
        assertNull(parseAssetMicros("1.0000001"))
        assertNull(parseAssetMicros("9223372036855"))
        assertEquals(2_500_000L, assetMultiplyDivide(2_500_000, 1_000_000, MICROS_PER_UNIT, round = true))
        assertEquals(9_007_199_254_740_993L, assetMultiplyDivide(9_007_199_254_740_993L, Long.MAX_VALUE, Long.MAX_VALUE, round = true))
        assertEquals(33_333L, AssetAccounting.costForSale(100_000, 3_000_000, 1_000_000))
        assertEquals(100_000L, AssetAccounting.costForSale(100_000, 3_000_000, 3_000_000))
    }

    @Test
    fun goldParserPrefersGramAndUsesBuybackAndManualOverride() {
        val payload = """
            {"success":true,"data":[
                {"weight":5,"weightUnit":"gr","sellPrice":12000000,"buybackPrice":10000000},
                {"weight":1,"weightUnit":"gram","sellPrice":2300000,"buybackPrice":2100000,"recordedDate":"2026-12-05"},
                {"weight":1,"weightUnit":"gr","sellPrice":2600000,"buybackPrice":2500000,"material":"silver"}
            ]}
        """.trimIndent()
        val preferred = assertNotNull(GoldPriceSyncService.parse(payload, GoldSource.ANTAM, now))
        assertEquals(2_300_000L, preferred.sell)
        assertEquals(2_100_000L, preferred.buyback)
        assertEquals(LocalDate(2026, 12, 5), preferred.date)
        val gold = SavingsAsset("gold", AssetDetails("Emas", AssetType.UNIT_ASSET, start,
            unit = UnitLabel.GRAM, source = GoldSource.ANTAM), 5_000_000, 2_500_000, true)
        assertEquals(5_250_000L, gold.value(mapOf(GoldSource.ANTAM to preferred)))
        assertEquals(5_000_000L, gold.value(emptyMap()))
        assertEquals(5_500_000L, gold.copy(details = gold.details.copy(manualPrice = 2_200_000)).value(mapOf(GoldSource.ANTAM to preferred)))
        val normalized = assertNotNull(GoldPriceSyncService.parse(
            """{"data":{"prices":[{"weight":2.5,"weightUnit":"gr","sellPrice":5600000,"buybackPrice":5000001}]}}""",
            GoldSource.PEGADAIAN, now))
        assertEquals(2_240_000L, normalized.sell)
        assertEquals(2_000_000L, normalized.buyback)
        assertNull(GoldPriceSyncService.parse("""{"success":false,"data":[]}""", GoldSource.ANTAM, now))
        assertNull(GoldPriceSyncService.parse("""{"data":[{"weight":0,"weightUnit":"gr","sellPrice":1,"buybackPrice":2}]}""",
            GoldSource.ANTAM, now))
    }

    @Test
    fun syncWindowsAndMaturityRemindersRespectTheirFlags() {
        assertTrue(goldRefreshDue(0L, null, GOLD_AUTO_INTERVAL))
        assertFalse(goldRefreshDue(GOLD_AUTO_INTERVAL - 1L, 0L, GOLD_AUTO_INTERVAL))
        assertTrue(goldRefreshDue(GOLD_AUTO_INTERVAL, 0L, GOLD_AUTO_INTERVAL))
        assertFalse(goldRefreshDue(GOLD_MANUAL_INTERVAL - 1L, 0L, GOLD_MANUAL_INTERVAL))
        assertTrue(goldRefreshDue(GOLD_MANUAL_INTERVAL, 0L, GOLD_MANUAL_INTERVAL))
        val book = AssetBook(holdings = listOf(deposit(9_000_000)))
        val zone = TimeZone.of("Asia/Jakarta")
        val enabled = book.copy(flags = mapOf(FeatureFlag.INVESTMENTS to true))
        val trigger = ReminderEngine.depositTriggers(enabled, zone).single()
        assertEquals(listOf(trigger), ReminderEngine.depositTriggers(book, zone))
        assertEquals("deposit", trigger.assetId)
        assertEquals(Instant.parse("2027-03-03T02:00:00Z"), trigger.at)
        assertTrue(ReminderEngine.depositTriggers(enabled.copy(preferences = AssetPreferences(maturityReminders = false)), zone).isEmpty())
    }

    private fun deposit(principal: Long) = SavingsAsset("deposit",
        AssetDetails("Blu Deposito", AssetType.TIME_DEPOSIT, start, annualRate = 5.5,
            tax = AssetAccounting.defaultTax(principal), maturity = maturity), principal, null, true)
    @Test
    fun partialGoldHistoryRequiresADatedBuybackFromTheSelectedProvider() {
        val payload = """{"success":true,"data":[
            {"source":"logammulia","weight":1,"weightUnit":"gr","sellPrice":2540000,"buybackPrice":null,"recordedDate":"2026-10-23"},
            {"source":"logammulia","weight":1,"weightUnit":"gr","sellPrice":2540000,"buybackPrice":2200000},
            {"source":"galeri24","weight":1,"weightUnit":"gr","sellPrice":2540000,"buybackPrice":2200000,"recordedDate":"2026-10-23"}
        ]}"""
        assertNull(GoldPriceSyncService.parse(payload, GoldSource.ANTAM, now, historical = true))
    }
}
