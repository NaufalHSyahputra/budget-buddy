package app.financialgps.domain

internal enum class DashboardWidget(
    val key: String,
    val title: String,
    val subtitle: String,
    val iconKey: String,
    val defaultEnabled: Boolean,
    val defaultOrder: Int,
) {
    STAGING_INBOX("dash_widget_staging_inbox", "Automation Inbox", "Review captured transaction drafts", "ph-tray-arrow-down", true, 0),
    MY_WALLETS("dash_widget_my_wallets", "My Wallets", "Balances for cash, banks, and e-wallets", "ph-wallet", true, 1),
    CREDIT_PAYLATER("dash_widget_credit_paylater", "Credit & PayLater", "What you owe and the cash you’ll have left", "ph-credit-card", true, 2),
    UPCOMING_BILLS_MATURITIES("dash_widget_upcoming_bills", "Upcoming in 30 Days", "Bills, debts, and maturing deposits", "ph-calendar-check", true, 3),
    SAVINGS_GOALS("dash_widget_savings_goals", "Savings Goals", "Balances and progress for your pockets", "ph-piggy-bank", true, 4),
    NEEDS_REVIEW("dash_widget_needs_review", "Needs Category Review", "Transactions in Others or without a category", "ph-tag", true, 5),
    CATEGORY_BUDGETS("dash_widget_category_budgets", "Category Budgets", "Spending against your monthly limits", "ph-chart-pie-slice", false, 6),
    BORROW_LEND("dash_widget_borrow_lend", "Borrow & Lend", "Money owed to you and money you owe", "ph-hand-coins", false, 7),
    RECORDED_SPENDING("dash_widget_recorded_spending", "Recorded spending", "Spending in the current cycle through today", "ph-chart-pie-slice", false, 8),
}

internal data class DashboardWidgetConfig(
    val widget: DashboardWidget,
    val isEnabled: Boolean = widget.defaultEnabled,
    val sortOrder: Int = widget.defaultOrder,
)

internal data class DashboardPreferences(
    val widgets: List<DashboardWidgetConfig> = freshDashboardWidgets(),
    val showHeroSavingsRate: Boolean = false,
    val hasSavedLayout: Boolean = false,
)

private fun freshDashboardWidgets(): List<DashboardWidgetConfig> {
    val primary = listOf(DashboardWidget.STAGING_INBOX, DashboardWidget.RECORDED_SPENDING, DashboardWidget.CATEGORY_BUDGETS)
    return (primary + DashboardWidget.entries.filterNot { it in primary }).mapIndexed { index, widget ->
        DashboardWidgetConfig(widget, isEnabled = widget in primary, sortOrder = index)
    }
}
