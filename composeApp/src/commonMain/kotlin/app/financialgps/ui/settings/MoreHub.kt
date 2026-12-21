package app.financialgps.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.AppInfo
import app.financialgps.domain.*
import app.financialgps.resources.*
import app.financialgps.ui.budgets.ordinal
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.theme.*
import org.jetbrains.compose.resources.DrawableResource

internal enum class SettingsSection(val title: String, val icon: DrawableResource) {
    FEATURES("Manage features", Res.drawable.ph_squares_four),
    AUTOMATION("Automation & AI", Res.drawable.ph_tray_arrow_down),
    CYCLE_AND_HOME("Payday Cycle & Budget Rules", Res.drawable.ph_calendar_blank),
    APPEARANCE("Appearance & Theme", Res.drawable.ph_circle_half),
    REMINDERS("Reminders & Notifications", Res.drawable.ph_clock_clockwise),
    PRIVACY("Security & Privacy", Res.drawable.ph_shield_check),
    CLOUD_SYNC("Cloud Sync", Res.drawable.ph_arrows_clockwise),
    BACKUP_AND_DATA("Backup & Restore", Res.drawable.ph_database),
    ABOUT("About BudgetBuddy", Res.drawable.ph_wallet),
}

internal enum class MoreDestination(
    val title: String, val icon: DrawableResource, val settings: SettingsSection? = null,
) {
    WALLETS("Wallets", Res.drawable.ph_wallet),
    REPORTS("Reports", Res.drawable.ph_chart_pie_slice),
    BUDGETS("Budgets", Res.drawable.ph_chart_pie_slice),
    RECURRING("Recurring", Res.drawable.ph_arrows_clockwise),
    SAVINGS("Savings", Res.drawable.ph_piggy_bank),
    DEBTS("Borrow & Lend", Res.drawable.ph_hand_coins),
    CATEGORIES("Categories", Res.drawable.ph_tag),
    TEMPLATES("Pinned Templates", Res.drawable.ph_push_pin),
    RULES("Auto-Categorize Rules", Res.drawable.ph_sparkle),
    INTELLIGENCE("Financial intelligence", Res.drawable.ph_trend_up),
    TIMELINE("Financial timeline", Res.drawable.ph_calendar_blank),
    MERCHANTS("Merchants", Res.drawable.ph_tag),
    ASSISTANT("Financial assistant", Res.drawable.ph_wallet),
    AUTOMATION_INBOX("Draft Inbox", Res.drawable.ph_tray_arrow_down),
    AUTOMATION(SettingsSection.AUTOMATION.title, SettingsSection.AUTOMATION.icon, SettingsSection.AUTOMATION),
    INVESTMENTS("Investments", Res.drawable.ph_trend_up),
    FEATURES(SettingsSection.FEATURES.title, SettingsSection.FEATURES.icon, SettingsSection.FEATURES),
    APPEARANCE(SettingsSection.APPEARANCE.title, SettingsSection.APPEARANCE.icon, SettingsSection.APPEARANCE),
    CYCLE(SettingsSection.CYCLE_AND_HOME.title, SettingsSection.CYCLE_AND_HOME.icon, SettingsSection.CYCLE_AND_HOME),
    REMINDERS(SettingsSection.REMINDERS.title, SettingsSection.REMINDERS.icon, SettingsSection.REMINDERS),
    WIDGETS("Home screen widgets", Res.drawable.ph_squares_four),
    PRIVACY(SettingsSection.PRIVACY.title, SettingsSection.PRIVACY.icon, SettingsSection.PRIVACY),
    CLOUD_SYNC(SettingsSection.CLOUD_SYNC.title, SettingsSection.CLOUD_SYNC.icon, SettingsSection.CLOUD_SYNC),
    BACKUP(SettingsSection.BACKUP_AND_DATA.title, SettingsSection.BACKUP_AND_DATA.icon, SettingsSection.BACKUP_AND_DATA),
    EXPORT("Export CSV", Res.drawable.ph_file_csv, SettingsSection.BACKUP_AND_DATA),
    ABOUT(SettingsSection.ABOUT.title, SettingsSection.ABOUT.icon, SettingsSection.ABOUT),
}

internal data class MoreHubItem(val destination: MoreDestination, val summary: String? = null)
internal data class MoreHubGroup(val title: String, val items: List<MoreHubItem>)
internal data class MoreHubUiState(val groups: List<MoreHubGroup>)

internal fun moreHubUiState(data: FinanceScreenData, settings: AppSettings, masked: Boolean,
    syncLabel: String? = "Not configured", simpleFinance: Boolean = false,
): MoreHubUiState {
    val snapshot = data.snapshot
    val assets = snapshot.assetBook
    val activeBudgets = data.budgets.filter { it.progress.lifecycle == BudgetLifecycle.ACTIVE }
    val activeSeries = snapshot.recurringSeries.count { it.status == RecurringStatus.ACTIVE }
    val openDebts = snapshot.debts.count { it.isOpen }
    val budgetPace = when {
        activeBudgets.isEmpty() -> "No budgets"
        activeBudgets.any { it.progress.status == BudgetStatus.OVERSPENT } -> "${activeBudgets.size} active · Over budget"
        activeBudgets.any { it.progress.status == BudgetStatus.WARNING } -> "${activeBudgets.size} active · Near limit"
        else -> "${activeBudgets.size} active · On track"
    }
    fun amount(value: Long) = if (masked) MaskedIdr else value.formatIdr()
    fun item(destination: MoreDestination, summary: String? = null) = MoreHubItem(destination, summary)
    val groups = listOf(
        MoreHubGroup("Finance & Plans", listOf(
            item(MoreDestination.WALLETS, amount(totalCashBalance(snapshot.accounts))),
            item(MoreDestination.BUDGETS, budgetPace),
            item(MoreDestination.RECURRING, data.openRecurring.size.takeIf { it > 0 }?.let { "$it upcoming" }
                ?: activeSeries.takeIf { it > 0 }?.let { "$it active" }),
            item(MoreDestination.SAVINGS, amount(assets.total(AssetGroup.SAVINGS))),
            item(MoreDestination.DEBTS, if (openDebts == 0) "All settled" else "$openDebts open"),
        )),
        MoreHubGroup("Automation & Organization", buildList {
            add(item(MoreDestination.INTELLIGENCE))
            if (assets.flags[FeatureFlag.TIMELINE] == true) add(item(MoreDestination.TIMELINE))
            if (assets.flags[FeatureFlag.MERCHANTS] == true) add(item(MoreDestination.MERCHANTS))
            add(item(MoreDestination.ASSISTANT))
            add(item(MoreDestination.AUTOMATION, "Capture and review transactions"))
            add(item(MoreDestination.AUTOMATION_INBOX, snapshot.pendingStagingCount.takeIf { it > 0 }?.let { "$it pending" }))
            add(item(MoreDestination.CATEGORIES, snapshot.categories.count { !it.isHidden && !it.isSystem }.toString()))
            add(item(MoreDestination.TEMPLATES, snapshot.templates.size.toString()))
            add(item(MoreDestination.RULES, snapshot.categorization.userRules.count { it.draft.enabled }.let { "$it active" }))
            if (assets.investmentsEnabled) add(item(MoreDestination.INVESTMENTS, amount(assets.total(AssetGroup.INVESTMENT))))
        }),
        MoreHubGroup("App Settings", listOf(
            item(MoreDestination.FEATURES),
            item(MoreDestination.APPEARANCE, "${settings.themeMode.label} · ${settings.accentTheme.displayName}"),
            item(MoreDestination.CYCLE, "${ordinal(settings.paydayDay)} · ${settings.weekendAdjustment.label()}"),
            item(MoreDestination.REMINDERS, buildList {
                add(if (settings.dailyReminder.enabled) "Daily ${settings.dailyReminder.timeLabel}" else "Off")
                if (data.due.isNotEmpty()) add("${data.due.size} bill alerts")
            }.joinToString(" · ")),
            item(MoreDestination.PRIVACY, if (settings.defaultPrivacyMask) "Amounts hidden by default" else "Amounts shown by default"),
        )),
        MoreHubGroup("Data & App Info", listOfNotNull(
            syncLabel?.let { item(MoreDestination.CLOUD_SYNC, it) },
            item(MoreDestination.BACKUP, "Local SQLite"),
            item(MoreDestination.EXPORT),
            item(MoreDestination.ABOUT, "v${AppInfo.VERSION_NAME} · Works offline"),
        )),
    )
    val visible = groups.map { group ->
        group.copy(items = group.items.filter { item ->
            when (item.destination) {
                MoreDestination.BUDGETS -> assets.flags[FeatureFlag.BUDGETS] != false
                MoreDestination.RECURRING -> assets.flags[FeatureFlag.RECURRING] != false
                MoreDestination.SAVINGS -> assets.flags[FeatureFlag.SAVINGS] != false
                MoreDestination.DEBTS -> assets.flags[FeatureFlag.DEBT] != false
                MoreDestination.INTELLIGENCE -> assets.flags[FeatureFlag.INTELLIGENCE] != false
                MoreDestination.ASSISTANT -> assets.flags[FeatureFlag.ASSISTANT] != false
                MoreDestination.AUTOMATION_INBOX -> assets.flags[FeatureFlag.INBOX] != false ||
                    assets.flags[FeatureFlag.NOTIFICATIONS] == true
                MoreDestination.TEMPLATES -> assets.flags[FeatureFlag.TEMPLATES] != false
                MoreDestination.RULES -> assets.flags[FeatureFlag.AUTO_CATEGORIZE] != false
                MoreDestination.CYCLE -> assets.flags[FeatureFlag.PAYDAY] != false ||
                    assets.flags[FeatureFlag.SAFE_TO_SPEND] == true || snapshot.legacyCycleConflict != null
                MoreDestination.AUTOMATION -> app.financialgps.domain.automationFeatures.any { assets.flags[it] != false }
                else -> true
            }
        })
    }
    if (!simpleFinance) return MoreHubUiState(visible.filter { it.items.isNotEmpty() })
    val byDestination = visible.flatMap { it.items }.associateBy { it.destination }
    fun group(title: String, vararg destinations: MoreDestination) =
        MoreHubGroup(title, destinations.mapNotNull(byDestination::get))
    return MoreHubUiState(listOf(
        MoreHubGroup("Finance tools", visible.first().items.filterNot { it.destination == MoreDestination.WALLETS } +
            listOfNotNull(item(MoreDestination.REPORTS).takeIf { assets.flags[FeatureFlag.REPORTS] != false })),
        visible[1].copy(title = "Organization and automation"),
        group("General", MoreDestination.APPEARANCE, MoreDestination.CYCLE, MoreDestination.FEATURES),
        group("Privacy and security", MoreDestination.PRIVACY),
        group("Notifications and widgets", MoreDestination.REMINDERS).let {
            it.copy(items = it.items + listOfNotNull(item(MoreDestination.WIDGETS).takeIf { assets.flags[FeatureFlag.WIDGETS] != false }))
        },
        group("Sync and backup", MoreDestination.CLOUD_SYNC, MoreDestination.BACKUP, MoreDestination.EXPORT),
        group("About", MoreDestination.ABOUT),
    ).filter { it.items.isNotEmpty() })
}

@Composable
internal fun MoreHub(state: MoreHubUiState, enabled: Boolean, simpleFinance: Boolean = false, onOpen: (MoreDestination) -> Unit) {
    ScreenHeader(if (simpleFinance) "Manage" else "More")
    for (group in state.groups) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SingleLineText(group.title, Modifier.padding(horizontal = 4.dp), style = LocalAppTypography.current.titleMd)
            if (group.items.first().destination == MoreDestination.WALLETS) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.items.take(4).chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { item ->
                                val colors = LocalAppColors.current
                                Surface({ onOpen(item.destination) }, Modifier.weight(1f), enabled = enabled,
                                    shape = RoundedCornerShape(14.dp), color = colors.surfaceContainer,
                                    border = BorderStroke(1.dp, colors.outlineVariant)) {
                                    Row(Modifier.heightIn(min = 64.dp).padding(8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        HubAccentIcon(item.destination.icon)
                                        HubLabel(item.destination.title, item.summary, Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    HubRows(group.items.drop(4), enabled, onOpen)
                }
            } else HubRows(group.items, enabled, onOpen)
        }
    }
}

@Composable
private fun HubRows(items: List<MoreHubItem>, enabled: Boolean, onOpen: (MoreDestination) -> Unit) {
    val colors = LocalAppColors.current
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column {
            items.forEachIndexed { index, item ->
                if (index > 0) SettingsDivider()
                HubRow(item.destination.title, item.destination.icon, item.summary, enabled = enabled) { onOpen(item.destination) }
            }
        }
    }
}

@Composable
internal fun HubRow(title: String, icon: DrawableResource, detail: String?, selected: Boolean = false,
    enabled: Boolean = true, onClick: () -> Unit,
) {
    val colors = LocalAppColors.current
    Surface(onClick, Modifier.fillMaxWidth(), enabled = enabled,
        color = if (selected) colors.primaryContainer else colors.surfaceContainer,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface) {
        Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FinanceIcon(icon, 18.dp, colors.onSurfaceVariant)
            HubLabel(title, detail, Modifier.weight(1f))
            FinanceIcon(Res.drawable.ph_caret_right, 16.dp, colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun HubLabel(title: String, detail: String?, modifier: Modifier) {
    Column(modifier) {
        Text(title, style = LocalAppTypography.current.labelLg)
        detail?.let { SingleLineText(it, style = LocalAppTypography.current.bodySm.tabularNumerals(), color = LocalAppColors.current.onSurfaceVariant) }
    }
}


@Composable
private fun HubAccentIcon(icon: DrawableResource) {
    val accent = MaterialTheme.colorScheme.primary
    Box(Modifier.size(32.dp).background(accent.copy(alpha = 0.16f), AppShapes.standard), contentAlignment = Alignment.Center) {
        FinanceIcon(icon, 18.dp, accent)
    }
}
