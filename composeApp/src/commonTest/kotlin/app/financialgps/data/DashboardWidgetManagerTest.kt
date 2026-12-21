package app.financialgps.data

import app.financialgps.AppInfo
import app.financialgps.domain.DashboardPreferences
import app.financialgps.domain.DashboardWidget
import app.financialgps.domain.DashboardWidget.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DashboardWidgetManagerTest {
    @Test
    fun freshHomeStartsWithReviewSpendingAndBudgets() {
        val enabled = DashboardWidgetManager(PreferencesRepository()).preferences.value.widgets.filter { it.isEnabled }
        assertEquals(listOf("dash_widget_staging_inbox", "dash_widget_recorded_spending", "dash_widget_category_budgets"),
            enabled.map { it.widget.key })
    }

    @Test
    fun releaseAndDefaultsAreStable() {
        assertEquals("2.1.5", AppInfo.VERSION_NAME)
        assertEquals(24, AppInfo.VERSION_CODE)
        val manager = DashboardWidgetManager(PreferencesRepository())
        assertEquals(DashboardWidget.entries.toSet(), manager.preferences.value.widgets.map { it.widget }.toSet())
        assertEquals((0..8).toList(), manager.preferences.value.widgets.map { it.sortOrder })
        assertFalse(manager.preferences.value.showHeroSavingsRate)
    }

    @Test
    fun togglesAndOrderSurviveRestartAndResetRestoresEveryDefault() {
        val repository = PreferencesRepository()
        val manager = DashboardWidgetManager(repository)
        manager.moveWidgetUp(STAGING_INBOX)
        manager.moveWidgetDown(BORROW_LEND)
        assertEquals(0, repository.saves)
        manager.toggleWidget(MY_WALLETS, false)
        manager.toggleWidget(BORROW_LEND, true)
        manager.toggleHeroSavingsRate(true)
        manager.moveWidgetDown(MY_WALLETS)
        manager.moveWidgetUp(BORROW_LEND)
        val restarted = DashboardWidgetManager(repository)
        val order = listOf(STAGING_INBOX, RECORDED_SPENDING, CATEGORY_BUDGETS, CREDIT_PAYLATER, MY_WALLETS,
            UPCOMING_BILLS_MATURITIES, SAVINGS_GOALS, BORROW_LEND, NEEDS_REVIEW)
        assertEquals(order, restarted.preferences.value.widgets.map { it.widget })
        assertEquals((0..8).toList(), restarted.preferences.value.widgets.map { it.sortOrder })
        assertFalse(restarted.preferences.value.widgets.first { it.widget == MY_WALLETS }.isEnabled)
        assertTrue(restarted.preferences.value.widgets.first { it.widget == BORROW_LEND }.isEnabled)
        assertTrue(restarted.preferences.value.showHeroSavingsRate)
        restarted.resetToDefaults()
        assertEquals(DashboardPreferences().widgets, restarted.preferences.value.widgets)
        assertEquals(DashboardPreferences(), repository.load())
        assertFalse(restarted.preferences.value.showHeroSavingsRate)
    }

    private class PreferencesRepository : DashboardWidgetRepository {
        private var stored = DashboardPreferences()
        var saves = 0
        override fun load() = stored
        override fun save(preferences: DashboardPreferences) {
            stored = preferences
            saves++
        }
        override fun reset() { stored = DashboardPreferences() }
    }
}
