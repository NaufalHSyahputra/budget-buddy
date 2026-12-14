package app.financialgps.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.AppInfo
import app.financialgps.domain.MascotMood
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.FinanceWorkspaceKeys
import app.financialgps.ui.theme.*

@Composable
internal fun ColumnScope.SettingsWorkspace(
    state: MoreHubUiState,
    section: SettingsSection?,
    enabled: Boolean,
    onSelect: (SettingsSection) -> Unit,
    onBack: () -> Unit,
    pane: @Composable ColumnScope.(SettingsSection) -> Unit,
) {
    val sections = listOf(SettingsSection.FEATURES, SettingsSection.APPEARANCE, SettingsSection.CYCLE_AND_HOME, SettingsSection.REMINDERS,
        SettingsSection.PRIVACY, SettingsSection.AUTOMATION, SettingsSection.CLOUD_SYNC, SettingsSection.BACKUP_AND_DATA,
        SettingsSection.ABOUT)
        .filter { section -> state.groups.any { group -> group.items.any { it.destination.settings == section } } }
    val summaries = state.groups.flatMap { it.items }.filter { it.destination != MoreDestination.EXPORT }
        .associate { it.destination.settings to it.summary }
    FinanceWorkspaceKeys(sections, section, { if (enabled && it != null) onSelect(it) },
        onEscape = { if (section != null && enabled) { onBack(); true } else false })
    ScreenHeader("Settings")
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(0.38f).fillMaxHeight().verticalScroll(rememberScrollState())) {
            FinanceCard(Modifier.fillMaxWidth(), padding = 0.dp, spacing = 0.dp) {
                sections.forEachIndexed { index, item ->
                    if (index > 0) SettingsDivider()
                    HubRow(item.title, item.icon, summaries[item], selected = section == item, enabled = enabled) {
                        onSelect(item)
                    }
                }
            }
        }
        VerticalDivider(color = LocalAppColors.current.outlineVariant)
        key(section) {
            Column(Modifier.weight(0.62f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (section != null) {
                    ScreenHeader(section.title, onBack)
                    pane(section)
                } else AboutBudgetBuddy()
            }
        }
    }
}

@Composable
internal fun AboutBudgetBuddy() {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    FinanceCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MascotCompanionBadge(MascotMood.COZY_RESTING, 76.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SingleLineText("BudgetBuddy", style = typography.titleMd)
                SingleLineText("Version ${AppInfo.VERSION_NAME}", style = typography.bodySm.tabularNumerals(),
                    color = colors.onSurfaceVariant)
                Text("Your money companion. Works offline.",
                    style = typography.bodySm, color = colors.onSurfaceVariant)
            }
        }
    }
}
