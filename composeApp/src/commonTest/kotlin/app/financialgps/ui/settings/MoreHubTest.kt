package app.financialgps.ui.settings

import app.financialgps.AppInfo
import app.financialgps.data.FinanceSnapshot
import app.financialgps.data.StoredBudget
import app.financialgps.domain.*
import app.financialgps.ui.navigation.FinanceScreenData
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.*
import kotlin.time.Instant

class MoreHubTest {
    private val today = LocalDate(2026, 12, 8)
    private val settings = AppSettings(paydayDay = 28, accentTheme = AccentTheme.WARM_PEACH)
    private val now = Instant.parse("2026-12-08T12:00:00Z")
    private val cash = Account(1, AccountDetails("Cash", AccountGroup.CASH), 1_200_000, 0, now)
    private val credit = Account(2, AccountDetails("PayLater", AccountGroup.CREDIT_CARD, creditLimit = 2_000_000,
        creditType = CreditAccountType.PAY_LATER), -300_000, 1, now)
    private val food = Category(4, "Food", CategoryType.EXPENSE, "emerald", "fork-knife", false, 0)
    private val budget = StoredBudget(7, Budget(food.id, BudgetSchedule.Repeated(today, CycleFrequency.MONTHLY), BudgetTerms(150_000)), now, now)

    private fun state(preferences: AppSettings = settings, masked: Boolean = false, investments: Boolean = false,
        featureChoices: Map<FeatureFlag, Boolean> = emptyMap(), pending: Int = 0,
    ): MoreHubUiState {
        val book = AssetBook(flags = mapOf(FeatureFlag.INVESTMENTS to investments) + featureChoices)
        val snapshot = FinanceSnapshot(listOf(cash, credit), listOf(food), emptyList(), listOf(budget), emptyList(),
            assetBook = book, pendingStagingCount = pending)
        return moreHubUiState(FinanceScreenData(snapshot, preferences, today, TimeZone.UTC), preferences, masked)
    }

    @Test
    fun draftReviewRequiresItsOwnFlagOrNotificationCapture() {
        val off = mapOf(FeatureFlag.BUDGETS to false, FeatureFlag.ASSISTANT to false, FeatureFlag.INBOX to false)
        fun destinations(pending: Int) =
            state(featureChoices = off, pending = pending).groups.flatMap { it.items }.map { it.destination }
        assertFalse(MoreDestination.BUDGETS in destinations(0))
        assertFalse(MoreDestination.ASSISTANT in destinations(0))
        assertFalse(MoreDestination.AUTOMATION_INBOX in destinations(0))
        assertFalse(MoreDestination.AUTOMATION_INBOX in destinations(1))
        assertTrue(state(featureChoices = off + (FeatureFlag.NOTIFICATIONS to true), pending = 1)
            .groups.flatMap { it.items }.any { it.destination == MoreDestination.AUTOMATION_INBOX })
        assertTrue(MoreDestination.CATEGORIES in destinations(0))
        assertTrue(MoreDestination.BACKUP in destinations(0))
    }

    @Test
    fun groupsUseLiveMetricsAndWalletsOwnCreditNavigation() {
        val groups = state().groups
        assertEquals(listOf("Finance & Plans", "Automation & Organization", "App Settings", "Data & App Info"), groups.map { it.title })
        val finance = groups.first().items
        assertEquals(listOf(MoreDestination.WALLETS, MoreDestination.BUDGETS, MoreDestination.RECURRING,
            MoreDestination.SAVINGS, MoreDestination.DEBTS), finance.map { it.destination })
        assertEquals(listOf("Rp 1.200.000", "1 active · On track", null, "Rp 0", "All settled"), finance.map { it.summary })
        assertEquals("1", groups[1].items.single { it.destination == MoreDestination.CATEGORIES }.summary)
        assertEquals(MaskedIdr, state(masked = true).groups.first().items.first().summary)
        assertTrue(state(investments = true).groups[1].items.any { it.destination == MoreDestination.INVESTMENTS })
        assertFalse(groups.flatMap { it.items }.any { it.destination.title == "Credit & PayLater" })
    }

    @Test
    fun summariesAndDestinationsReflectCurrentSettings() {
        val rows = state().groups.flatMap { it.items }.associateBy { it.destination }
        assertEquals("28th · Exact Date", rows.getValue(MoreDestination.CYCLE).summary)
        assertEquals("System · Warm Peach", rows.getValue(MoreDestination.APPEARANCE).summary)
        assertEquals("Daily 20:30", rows.getValue(MoreDestination.REMINDERS).summary)
        assertEquals("Off", state(settings.copy(dailyReminder = DailyReminderSettings(enabled = false)))
            .groups[2].items.first { it.destination == MoreDestination.REMINDERS }.summary)
        assertEquals("2.1.5", AppInfo.VERSION_NAME)
        assertEquals("v2.1.5 · Works offline", rows.getValue(MoreDestination.ABOUT).summary)
        assertEquals(SettingsSection.CYCLE_AND_HOME, MoreDestination.CYCLE.settings)
        assertEquals(SettingsSection.APPEARANCE, MoreDestination.APPEARANCE.settings)
        assertEquals(SettingsSection.REMINDERS, MoreDestination.REMINDERS.settings)
        assertEquals(SettingsSection.PRIVACY, MoreDestination.PRIVACY.settings)
        assertEquals(SettingsSection.BACKUP_AND_DATA, MoreDestination.BACKUP.settings)
        assertEquals(MoreDestination.BACKUP.settings, MoreDestination.EXPORT.settings)
        assertEquals(SettingsSection.ABOUT, MoreDestination.ABOUT.settings)
    }

    @Test
    fun billRepaymentOnlyMovesCashIntoLiability() {
        val excluded = cash.copy(id = 3, details = cash.details.copy(isExcluded = true))
        val legacy = cash.copy(id = 4, details = AccountDetails("Savings", AccountGroup.SAVINGS))
        val creditCard = credit.copy(id = 5, details = credit.details.copy(creditType = CreditAccountType.CREDIT_CARD), balance = -10_000)
        assertEquals(1_200_000L, totalCashBalance(listOf(cash, credit, excluded, legacy, creditCard)))
        val utilization = AccountCashflowEngine.creditUtilization(credit)
        assertEquals(0.15, utilization.fraction)
        assertEquals(1_700_000L, utilization.availableCredit)
        val payment = billPayment(cash, credit, 200_000, now)
        assertEquals(TransactionType.TRANSFER, payment.type)
        assertNull(payment.categoryId)
        assertEquals(0L, payment.adminFee)
        val journal = listOf(LedgerEntry(1, payment))
        assertEquals(1_000_000L, balanceAfterLedgerChanges(cash.balance, cash.id, emptyList(), journal))
        assertEquals(-100_000L, balanceAfterLedgerChanges(credit.balance, credit.id, emptyList(), journal))
        assertFailsWith<IllegalArgumentException> { billPayment(creditCard, credit, 1, now) }
        assertFailsWith<IllegalArgumentException> { billPayment(cash, credit, 300_001, now) }
    }
}
