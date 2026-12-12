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
    fun releaseAndDefaultsAreStable() {
        assertEquals("2.0.0", AppInfo.VERSION_NAME)
        assertEquals(18, AppInfo.VERSION_CODE)
        val manager = DashboardWidgetManager(PreferencesRepository())
        assertEquals(listOf(STAGING_INBOX, MY_WALLETS, CREDIT_PAYLATER, UPCOMING_BILLS_MATURITIES, SAVINGS_GOALS,
            NEEDS_REVIEW, CATEGORY_BUDGETS, BORROW_LEND), manager.widgets.value.map { it.widget })
        assertEquals((0..7).toList(), manager.widgets.value.map { it.sortOrder })
        assertEquals(listOf(true, true, true, true, true, true, false, false), manager.widgets.value.map { it.isEnabled })
        assertTrue(manager.showHeroSavingsRate.value)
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
        manager.toggleHeroSavingsRate(false)
        manager.moveWidgetDown(MY_WALLETS)
        manager.moveWidgetUp(BORROW_LEND)
        val restarted = DashboardWidgetManager(repository)
        val order = listOf(STAGING_INBOX, CREDIT_PAYLATER, MY_WALLETS, UPCOMING_BILLS_MATURITIES, SAVINGS_GOALS,
            NEEDS_REVIEW, BORROW_LEND, CATEGORY_BUDGETS)
        assertEquals(order, restarted.widgets.value.map { it.widget })
        assertEquals((0..7).toList(), restarted.widgets.value.map { it.sortOrder })
        assertFalse(restarted.widgets.value.first { it.widget == MY_WALLETS }.isEnabled)
        assertTrue(restarted.widgets.value.first { it.widget == BORROW_LEND }.isEnabled)
        assertFalse(restarted.showHeroSavingsRate.value)
        restarted.resetToDefaults()
        assertEquals(DashboardWidget.entries, restarted.widgets.value.map { it.widget })
        assertEquals(DashboardPreferences(), repository.load())
        assertTrue(restarted.showHeroSavingsRate.value)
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
