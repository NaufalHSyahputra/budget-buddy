package app.financialgps.ui.components

import app.financialgps.AppInfo
import app.financialgps.domain.DateRange
import app.financialgps.domain.MascotMood
import app.financialgps.domain.MascotMood.*
import app.financialgps.domain.TransactionType
import app.financialgps.ui.transactions.HistoryFilters
import app.financialgps.ui.transactions.transactionEmptyContext
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class MascotTest {
    @Test
    fun fiveMoodsHaveTheirOwnSpeech() {
        assertEquals("2.0.0", AppInfo.VERSION_NAME)
        assertEquals(18, AppInfo.VERSION_CODE)
        assertEquals(listOf(HAPPY_RELAXED, CAREFUL_SAVING, CELEBRATING, COZY_RESTING, CURIOUS_SEARCHING), MascotMood.entries.toList())
        assertEquals(listOf(
            "You're pacing nicely! Plenty of wiggle room left until payday.",
            "Heads up—spending is running a little hot this cycle.",
            "Awesome! Another money win in the books.",
            "100% offline & private. Your money stays right on this device.",
            "Let's try a different search.",
        ), MascotMood.entries.map { it.speech })
    }

    @Test
    fun eachEmptyContextHasItsOwnMoodCopyAndAction() {
        val expected = listOf(
            EmptyCopy(COZY_RESTING, "All caught up", "Captured transactions will appear here for review.", "Automation & AI Settings"),
            EmptyCopy(COZY_RESTING, "Your wallet is taking a breather",
                "Nothing logged in this cycle yet. Add your first expense or income whenever you're ready.", "+ Add Transaction"),
            EmptyCopy(CURIOUS_SEARCHING, "Nothing turned up here",
                "No transactions match your current search or filters. Try tweaking them a bit.", "Reset Filters"),
            EmptyCopy(HAPPY_RELAXED, "Where do you keep your money?",
                "Add your bank account, e-wallet, or cash stash to start keeping track of your balance.", "+ Add Wallet"),
            EmptyCopy(CAREFUL_SAVING, "Give your spending a comfy limit",
                "Set simple monthly limits for food, bills, or shopping so payday never feels too far away.", "+ Create Budget"),
            EmptyCopy(CELEBRATING, "All squared up!",
                "Nobody owes you money, and you don't owe anyone either. Enjoy the peace of mind.", "+ Record Entry"),
            EmptyCopy(CELEBRATING, "Zero bills hanging over you",
                "No active credit card balances or installments right now. Nice and clean!", "+ Add Card / PayLater"),
            EmptyCopy(COZY_RESTING, "Never get surprised by a bill again",
                "Add your subscriptions or monthly bills here so you always know what's coming up.", "+ Add Recurring"),
            EmptyCopy(COZY_RESTING, "Let the app do the busywork",
                "Set up a few keyword rules once, and future transactions will sort themselves automatically.", "+ Add Rule"),
            EmptyCopy(HAPPY_RELAXED, "A little saved goes a long way",
                "Create a savings pocket or log an investment to watch your stash grow over time.", "+ Add Savings"),
            EmptyCopy(HAPPY_RELAXED, "One-tap shortcuts live here",
                "Pin your daily coffee, commute, or lunch so logging takes just a second.", "+ Add Template"),
        )
        assertEquals(expected, MascotEmptyContext.entries.map { EmptyCopy(it.mood, it.title, it.message, it.action) })
    }

    @Test
    fun transactionStateSeparatesBrowsingFromNarrowedResults() {
        val cycle = DateRange(LocalDate(2026, 12, 1), LocalDate(2026, 12, 31))
        val other = DateRange(LocalDate(2026, 11, 1), LocalDate(2026, 11, 30))
        for (filters in listOf(HistoryFilters(), HistoryFilters(keyword = "  "), HistoryFilters(dates = cycle))) {
            assertEquals(MascotEmptyContext.TRANSACTIONS, transactionEmptyContext(filters, cycle))
        }
        for (filters in listOf(HistoryFilters(keyword = "Kopi"), HistoryFilters(dates = other),
            HistoryFilters(type = TransactionType.INCOME), HistoryFilters(wallet = 12L, dates = cycle))) {
            assertEquals(MascotEmptyContext.TRANSACTION_FILTERS, transactionEmptyContext(filters, cycle))
        }
        assertEquals(MascotEmptyContext.TRANSACTION_FILTERS, transactionEmptyContext(HistoryFilters(), cycle, projectedOnly = true))
    }

    private data class EmptyCopy(val mood: MascotMood, val title: String, val message: String, val action: String)
}
