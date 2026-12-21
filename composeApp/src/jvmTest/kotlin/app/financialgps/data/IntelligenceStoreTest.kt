package app.financialgps.data

import app.financialgps.automation.AutomationSource
import app.financialgps.automation.ProgrammableTransactionPayload
import app.financialgps.automation.StagingStatus
import app.financialgps.domain.*
import app.financialgps.reminders.nextBriefing
import app.financialgps.reminders.scheduledReminders
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Instant

class IntelligenceStoreTest {
    private val today = LocalDate(2026, 12, 11)
    private val now = today.atStartOfDayIn(TimeZone.UTC)
    private val clock = object : Clock { override fun now() = now }
    private val period = IntelligencePeriod(DateRange(today.plusDays(-6), today), today, TimeZone.UTC)

    @Test
    fun matchesReportsAndInvalidatesEvidenceAfterEditAndDelete() = fixture { store ->
        assertNull(store.intelligence.analyze(period).spending)
        val (cash, bank) = store.listAccounts().map(Account::id)
        store.recordTransaction(TransactionDetails(TransactionType.TRANSFER, 500_000, cash, toAccountId = bank,
            transactionAt = now), TimeZone.UTC)
        val expense = expense(store, today, 125_000)
        val debt = store.recordLoan(DebtDirection.BORROW, "Synthetic debt", 20_000, cash, now)
        store.repayDebt(debt, 10_000, cash, now)
        store.assetRepository.create(AssetDetails("Synthetic savings", AssetType.SAVINGS_POCKET, today),
            30_000, null, cash)
        val summary = store.intelligence.analyze(period)
        val snapshot = store.snapshot()
        val report = ReportsAnalyticsEngine.analyze(ReportWindow(ReportPreset.CUSTOM, custom = period.dates)
            .resolve(today, store.settings.value.paydayRule), TimeZone.UTC, snapshot.ledger, snapshot.categories)
        assertEquals(report.summary.expense, summary.spending?.value?.expenses?.idr)
        assertEquals(125_000L, summary.spending?.value?.expenses?.idr)
        assertEquals(10_000L, summary.spending?.value?.debtPrincipalPaid?.idr)
        assertEquals(30_000L, summary.spending?.value?.savingsAllocated?.idr)
        assertEquals(listOf(expense), summary.cashflow?.evidence)
        assertSame(summary, store.intelligence.analyze(period))

        val row = store.listTransactions().single { it.id == expense }
        store.editTransaction(expense, row.details.copy(amount = 130_000), zone = TimeZone.UTC)
        assertEquals(130_000L, store.intelligence.analyze(period).spending?.value?.expenses?.idr)
        store.deleteTransaction(expense)
        assertEquals(0L, store.intelligence.analyze(period).spending?.value?.expenses?.idr)
        assertNull(store.intelligence.analyze(period).cashflow)
    }

    @Test
    fun equivalentWeekAnomalyIsUniqueAndDismissalSurvivesRestart() = fixture { store ->
        val local = store.intelligenceLocal
        val preferences = IntelligencePreferences(anomaliesEnabled = true, historyWeeks = 3)
        local.save(preferences)
        for (weeksBack in 1..2) expense(store, today.plusDays(-7 * weeksBack), 100_000)
        val outlier = expense(store, today, 275_000)
        assertTrue(store.intelligence.overview(period).anomalies.isEmpty())
        expense(store, today.plusDays(-21), 100_000)
        val insight = store.intelligence.overview(period).anomalies.single()
        assertEquals(100_000L, insight.typical.idr)
        assertEquals(listOf(outlier), insight.evidence)
        local.dismiss(insight.fingerprint, insight.evidence)
        val reopened = FinanceStore(store.path.toString(), clock)
        assertTrue(reopened.intelligence.overview(period).anomalies.isEmpty())
        assertEquals(setOf(insight.fingerprint), reopened.intelligenceLocal.state(0).dismissed.keys)
        reopened.intelligenceLocal.save(preferences.copy(anomaliesEnabled = false))
        assertTrue(reopened.intelligence.overview(period).anomalies.isEmpty())
    }

    @Test
    fun recurringPaymentsDoNotGenerateRepeatedAnomalies() = fixture { store ->
        store.intelligenceLocal.save(IntelligencePreferences(anomaliesEnabled = true, historyWeeks = 3))
        store.intelligenceLocal.split("Utility", "Utility")
        store.intelligenceLocal.addAlias(store.intelligenceLocal.state(0).merchants.merchants.single().id, "Monthly Utility")
        for (week in 0..3) expense(store, today.plusDays(-7 * week), 100_000, "Monthly Utility")
        val row = store.listTransactions().first().details
        store.recurring.save(RecurringSeries("", "Utility", "Utility", TransactionType.EXPENSE, 100_000,
            row.accountId, row.categoryId, RecurringSchedule(RecurringCadence.WEEKLY, dayOfWeek = today.dayOfWeek.ordinal + 1),
            today.plusDays(7)), TimeZone.UTC)
        val unusual = store.listTransactions().first()
        store.editTransaction(unusual.id, unusual.details.copy(amount = 275_000), zone = TimeZone.UTC)
        repeat(2) {
            val result = store.intelligence.overview(period)
            assertTrue(result.anomalies.isEmpty())
            assertTrue(result.subscriptions.isEmpty())
        }
    }

    @Test
    fun scopedHistoryStillIncludesOldActiveBudgetExpensesAndEvidence() = fixture { store ->
        val date = today.plusDays(-500)
        val old = expense(store, date, 40_000)
        val unrelated = expense(store, date, 25_000)
        val budgetId = store.saveAddedBudget(AddedBudgetDraft("Renovation", 100_000))
        store.assignAddedBudget(setOf(old), budgetId, TimeZone.UTC)

        val result = store.intelligence.overview(period)
        assertNull(result.summary.spending)
        val use = result.summary.budgets.single()
        assertEquals(40L, use.value.usedPercent)
        assertEquals(listOf(old), use.evidence)
        assertEquals(40_000L, result.evidence.getValue(old).details.amount)
        assertFalse(unrelated in result.evidence)
    }

    @Test
    fun aliasConflictRequiresDraftReviewAndCorrectionsNeedConfirmation() = fixture { store ->
        val local = store.intelligenceLocal
        local.split("Corner Coffee", "Corner Coffee")
        val first = local.state(0).merchants.merchants.single()
        local.addAlias(first.id, "Corner Coffee Express")
        assertEquals(first.id, assertIs<MerchantMatch.Confirmed>(local.state(0).merchants.resolve("  CORNER COFFEE EXPRESS ")).merchant.id)
        val draft = store.automation.ingest(AutomationSource.URI_INGEST,
            ProgrammableTransactionPayload(rawText = "Pembayaran berhasil\nMerchant: Corner Coffee Express\nTotal: Rp 25.000"),
            zone = TimeZone.UTC)
        assertEquals(StagingStatus.PENDING, draft?.status)
        assertNull(local.state(0).merchants.merchants.single().categoryId)

        local.split("Express Coffee", "Corner Coffee Express")
        assertIs<MerchantMatch.Ambiguous>(local.state(0).merchants.resolve("Corner Coffee Express"))
        val conflict = assertNotNull(store.automation.ingest(AutomationSource.URI_INGEST,
            ProgrammableTransactionPayload(rawText = "Pembayaran berhasil\nMerchant: Corner Coffee Express\nTotal: Rp 35.000"),
            zone = TimeZone.UTC))
        assertEquals(StagingStatus.PENDING, conflict.status)
        assertContains(conflict.reviewReason.orEmpty(), "multiple merchants")
        val second = local.state(0).merchants.merchants.single { it.id != first.id }
        local.merge(second.id, first.id)
        val rowId = expense(store, today, 40_000, "Corner Coffee Express")
        val posted = store.listTransactions().single { it.id == rowId }
        val groceries = store.listCategories().single { it.name == "Groceries" }.id
        store.editTransaction(rowId, posted.details.copy(categoryId = groceries), zone = TimeZone.UTC)
        assertEquals(groceries, local.state(0).merchants.merchants.single().categoryId)
        local.split("Express", "Corner Coffee Express", first.id)
        assertEquals("Express", assertIs<MerchantMatch.Confirmed>(local.state(0).merchants.resolve("Corner Coffee Express")).merchant.name)
        local.forget(first.id)
        assertEquals(MerchantMatch.Unknown, local.state(0).merchants.resolve("Corner Coffee"))
    }

    @Test
    fun rejectedSubscriptionStaysSuppressedUntilMaterialAmountChanges() = fixture { store ->
        for (month in 7..9) expense(store, LocalDate(2026, month, 8), 100_000, "Streaming")
        val early = LocalDate(2026, 9, 12)
        val before = IntelligencePeriod(DateRange(early, early), early, TimeZone.UTC)
        val suggestion = store.intelligence.overview(before).subscriptions.single()
        assertEquals(RecurringCadence.MONTHLY, suggestion.cadence)
        assertTrue(store.snapshot().recurringSeries.isEmpty())
        store.intelligenceLocal.dismiss(suggestion.fingerprint, suggestion.evidence, suggestion.amount.idr)
        expense(store, LocalDate(2026, 10, 8), 104_000, "Streaming")
        val october = LocalDate(2026, 10, 11)
        assertTrue(store.intelligence.overview(IntelligencePeriod(DateRange(october, october), october, TimeZone.UTC))
            .subscriptions.isEmpty())
        for (month in 11..12) expense(store, LocalDate(2026, month, 8), 150_000, "Streaming")
        assertTrue(store.intelligence.overview(period).subscriptions.isEmpty())
    }

    @Test
    fun materialSubscriptionReturnsAndConfirmationCreatesManualScheduleOnce() = fixture { store ->
        for (month in 4..6) expense(store, LocalDate(2026, month, 8), 100_000, "Streaming")
        val earlier = LocalDate(2026, 6, 11)
        val a = store.intelligence.overview(IntelligencePeriod(DateRange(earlier, earlier), earlier, TimeZone.UTC)).subscriptions.single()
        store.intelligenceLocal.dismiss(a.fingerprint, a.evidence, a.amount.idr)
        for (month in 10..12) expense(store, LocalDate(2026, month, 8), 150_000, "Streaming")
        val b = store.intelligence.overview(period).subscriptions.single()
        assertEquals(a.fingerprint, b.fingerprint)
        assertEquals(150_000L, b.amount.idr)
        store.intelligenceLocal.confirmSubscription(b, today, TimeZone.UTC)
        assertEquals(RecurringMode.MANUAL_CONFIRM, store.snapshot().recurringSeries.single().mode)
        assertTrue(store.intelligence.overview(period).subscriptions.isEmpty())
        assertFails { store.intelligenceLocal.confirmSubscription(b, today, TimeZone.UTC) }
    }

    @Test
    fun subscriptionConfirmationRejectsEditedAmountsEvenWhenEvidenceIdsMatch() = fixture { store ->
        val ids = (10..12).map { month -> expense(store, LocalDate(2026, month, 8), 100_000, "Streaming") }
        val original = store.intelligence.overview(period).subscriptions.single()
        store.listTransactions().filter { it.id in ids }.forEach { entry ->
            store.editTransaction(entry.id, entry.details.copy(amount = 150_000), zone = TimeZone.UTC)
        }
        val revised = store.intelligence.overview(period).subscriptions.single()
        assertEquals(original.evidence, revised.evidence)
        assertEquals(original.fingerprint, revised.fingerprint)
        assertEquals(150_000L, revised.amount.idr)
        assertFails { store.intelligenceLocal.confirmSubscription(original, today, TimeZone.UTC) }
        assertTrue(store.snapshot().recurringSeries.isEmpty())
        store.intelligenceLocal.confirmSubscription(revised, today, TimeZone.UTC)
        assertEquals(150_000L, store.snapshot().recurringSeries.single().amount)
    }

    @Test
    fun concurrentConfirmationThroughAnAliasCreatesOneSchedule() = fixture { store ->
        store.intelligenceLocal.split("Family streaming plan", "Screen Media")
        val id = store.intelligenceLocal.state(0).merchants.merchants.single().id
        store.intelligenceLocal.addAlias(id, "Screen Media Digital")
        for (month in 10..12) {
            val name = if (month == 11) "Screen Media Digital" else "Screen Media"
            expense(store, LocalDate(2026, month, 8), 100_000, name)
        }
        val candidate = store.intelligence.overview(period).subscriptions.single()
        val workers = Executors.newFixedThreadPool(4)
        try {
            val results = workers.invokeAll(List(8) {
                Callable { runCatching { store.intelligenceLocal.confirmSubscription(candidate, today, TimeZone.UTC) }.isSuccess }
            })
            assertEquals(1, results.count { it.get() })
        } finally {
            workers.shutdown()
        }
        assertEquals("Family streaming plan", store.snapshot().recurringSeries.single().title)
        assertTrue(store.intelligence.overview(period).subscriptions.isEmpty())
    }

    @Test
    fun archivingWalletRetainsPostedSpendingAndRemovesItsSubscriptionSuggestion() = fixture { store ->
        for (month in 10..12) expense(store, LocalDate(2026, month, 8), 100_000, "Streaming")
        val before = store.intelligence.overview(period)
        val candidate = before.subscriptions.single()
        store.removeAccount(candidate.wallet, AccountRemoval.ARCHIVE)
        val after = store.intelligence.overview(period)
        assertEquals(before.summary.spending, after.summary.spending)
        assertTrue(after.subscriptions.isEmpty())
        assertFails { store.intelligenceLocal.confirmSubscription(candidate, today, TimeZone.UTC) }
    }

    @Test
    fun monthEndSubscriptionKeepsItsCalendarAnchorAfterApril() = fixture { store ->
        val dates = listOf(LocalDate(2024, 2, 29), LocalDate(2024, 3, 31), LocalDate(2024, 4, 30))
        dates.forEach { expense(store, it, 100_000, "Hosting") }
        val date = LocalDate(2024, 5, 2)
        val may = IntelligencePeriod(DateRange(date, date), date, TimeZone.UTC)
        val candidate = store.intelligence.overview(may).subscriptions.single()
        assertEquals(31, candidate.billingDay)
        store.intelligenceLocal.confirmSubscription(candidate, date, TimeZone.UTC)
        assertEquals(31, store.snapshot().recurringSeries.single().schedule.dayOfMonth)
    }

    @Test
    fun anomalyRecomputesAfterHistoricalEditsBackdatingAndDeletes() = fixture { store ->
        store.intelligenceLocal.save(IntelligencePreferences(anomaliesEnabled = true, historyWeeks = 3))
        val historical = (1..3).map { expense(store, today.plusDays(-7 * it), 100_000) }
        val current = expense(store, today, 275_000)
        assertEquals(listOf(current), store.intelligence.overview(period).anomalies.single().evidence)
        store.listTransactions().filter { it.id in historical.take(2) }.forEach {
            store.editTransaction(it.id, it.details.copy(amount = 250_000), zone = TimeZone.UTC)
        }
        assertTrue(store.intelligence.overview(period).anomalies.isEmpty())
        val row = store.listTransactions().single { it.id == current }
        store.editTransaction(current, row.details.copy(transactionAt = today.plusDays(-40).atStartOfDayIn(TimeZone.UTC)),
            zone = TimeZone.UTC)
        assertNull(store.intelligence.overview(period).summary.spending)
        store.deleteTransaction(current)
        assertFalse(current in store.intelligence.overview(period).evidence)
    }

    @Test
    fun paidTimelineEventAndBriefingDeliveryDoNotDuplicate() = fixture { store ->
        val wallet = store.listAccounts().first().id
        val category = store.listCategories().single { it.name == "Food & Drinks" }.id
        store.recurring.save(RecurringSeries("", "Utility", "Utility", TransactionType.EXPENSE, 25_000,
            wallet, category, RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = today.day), today), TimeZone.UTC)
        val planned = store.snapshot().recurringOccurrences.single { it.date == today }
        assertEquals(TimelineStatus.PLANNED, store.intelligence.overview(period).briefing.events.single { it.date == today }.status)
        store.recurring.resolve(planned.id, TimeZone.UTC, 25_000, RecurringAmountScope.ONLY_THIS,
            TransactionDetails(TransactionType.EXPENSE, 25_000, wallet, categoryId = category, transactionAt = now))
        val result = store.intelligence.overview(period)
        val paid = result.briefing.events.single { it.date == today }
        assertEquals(TimelineStatus.POSTED, paid.status)
        assertEquals(25_000L, result.evidence.getValue(assertNotNull(paid.transactionId)).details.amount)

        assertFalse(store.intelligenceLocal.claimBriefing(today))
        store.intelligenceLocal.save(IntelligencePreferences(briefingEnabled = true))
        assertTrue(scheduledReminders(store, now, TimeZone.UTC, true).none { it.briefingDate != null })
        kotlinx.coroutines.runBlocking { store.featureFlags.setEnabled(FeatureFlag.TIMELINE, true) }
        assertEquals(today, scheduledReminders(store, now, TimeZone.UTC, true).single { it.briefingDate != null }.briefingDate)
        val workers = Executors.newFixedThreadPool(4)
        try {
            val results = workers.invokeAll(List(8) { Callable { store.intelligenceLocal.claimBriefing(today) } })
            assertEquals(1, results.count { it.get() })
        } finally {
            workers.shutdown()
        }
        assertFalse(FinanceStore(store.path.toString(), clock).intelligenceLocal.claimBriefing(today))
        assertEquals(today.plusDays(1), nextBriefing(now, TimeZone.of("Asia/Jakarta"), today).briefingDate)
        assertTrue(scheduledReminders(store, now, TimeZone.UTC, false).none { it.briefingDate != null })
    }

    @Test
    fun turningOffPersonalizationClearsRankingAndLocalTablesStayOutOfSync() = fixture { store ->
        val local = store.intelligenceLocal
        val on = IntelligencePreferences(personalization = true)
        local.save(on)
        repeat(3) { local.recordAction(IntelligenceAction.RECURRING) }
        assertEquals(IntelligenceAction.RECURRING, local.state(0).actions.first())
        assertEquals(IntelligenceAction.DRAFTS, local.state(1).actions.first())
        local.save(on.copy(personalization = false))
        local.recordAction(IntelligenceAction.RECURRING)
        local.save(on)
        assertEquals(IntelligenceAction.NEW_TRANSACTION, local.state(0).actions.first())
        assertTrue(store.syncChanges("").none { it.table.local.startsWith("intelligence_") })
    }

    @Test
    fun schemaSixteenBackupKeepsLedgerAndStartsNewPreferencesDisabled() = fixture { store ->
        expense(store, today, 40_000)
        val expected = store.listTransactions()
        val old = store.path.parent!! / "v16.db"
        val service = FileDatabasePortabilityService(store)
        service.exportDatabaseFile(old.toString())
        FinanceSchema.open(old.toString()).use {
            it.removeIntelligenceSchema()
            it.execSQL("DROP TABLE financial_preferences")
            it.execSQL("PRAGMA user_version = 16")
        }
        service.validateAndRestoreDatabaseFile(old.toString())
        assertEquals(expected, store.listTransactions())
        assertEquals(IntelligencePreferences(), store.intelligenceLocal.preferences())
        FinanceSchema.open(store.path.toString()).use { assertEquals(18L, it.longValue("PRAGMA user_version")) }
    }

    private fun expense(store: FinanceStore, date: LocalDate, idr: Long, merchant: String = "Corner Coffee"): Long =
        store.recordTransaction(TransactionDetails(TransactionType.EXPENSE, idr, store.listAccounts().first().id,
            categoryId = store.listCategories().single { it.name == "Food & Drinks" }.id,
            transactionAt = date.atStartOfDayIn(TimeZone.UTC), rawMerchant = merchant), TimeZone.UTC,
            allowRuleCategory = false).single()

    private fun fixture(test: (FinanceStore) -> Unit) {
        val folder = Files.createTempDirectory("budgetbuddy-intelligence").toFile()
        try {
            val store = FinanceStore(folder.resolve("ledger.db").path, clock)
            store.completeOnboarding(AppSettings(), listOf(
                OpeningWallet(AccountDetails("Cash", AccountGroup.CASH), 10_000_000),
                OpeningWallet(AccountDetails("Bank", AccountGroup.BANK), 500_000),
            ))
            test(store)
        } finally {
            folder.deleteRecursively()
        }
    }
}
