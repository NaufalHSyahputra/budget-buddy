package app.financialgps.ui.settings

import app.financialgps.resources.ph_clock_clockwise
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.components.PastelIconBubble
import app.financialgps.resources.ph_credit_card
import app.financialgps.resources.Res
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.style.TextOverflow
import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.financialgps.domain.DailyReminderSettings
import app.financialgps.reminders.ReminderPlatform
import app.financialgps.reminders.PermissionState
import app.financialgps.ui.components.*
import app.financialgps.ui.navigation.RegisterWorkspaceModal
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderSettings(
    value: DailyReminderSettings, alerts: Int, enabled: Boolean, platform: ReminderPlatform,
    onChange: (DailyReminderSettings) -> Unit, onAlerts: () -> Unit,
) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val permission by platform.permission.collectAsState()
    val exactScheduleAllowed = platform.exactScheduleAllowed?.collectAsState()?.value
    var picking by remember { mutableStateOf(false) }
    FinanceCard(Modifier.fillMaxWidth(), spacing = AppSpacing.sm) {
        ReminderToggle("Daily logging reminder", "Evening nudge to log today's spending", value.enabled, enabled) {
            if (it) platform.requestPermission()
            onChange(value.copy(enabled = it))
        }
        HorizontalDivider(color = colors.outlineVariant)
        SelectionRow("Reminder time", value.timeLabel, enabled && value.enabled,
            leading = { PastelIconBubble(Res.drawable.ph_clock_clockwise, PresetColor.SAPPHIRE) }) { picking = true }
        ReminderToggle("Skip if you already logged today", null, value.skipIfLogged, enabled && value.enabled) {
            onChange(value.copy(skipIfLogged = it))
        }
        HorizontalDivider(color = colors.outlineVariant)
        SelectionRow("Credit & PayLater Alerts", "$alerts active", enabled, labelWeight = 0.76f,
            leading = { PastelIconBubble(Res.drawable.ph_credit_card, PresetColor.CRIMSON) }, onClick = onAlerts)
        if (permission != PermissionState.AVAILABLE && (value.enabled || alerts > 0)) {
            Text("Allow notifications to receive reminders on this device.", style = typography.bodySm, color = colors.onSurfaceVariant)
            if (permission == PermissionState.DENIED && platform.canOpenSettings) {
                SecondaryAction("Open System Settings", platform::openSettings, enabled = enabled)
            } else if (permission == PermissionState.PROMPT) {
                SecondaryAction("Allow Notifications", platform::requestPermission, enabled = enabled)
            }
        }
        if (permission == PermissionState.AVAILABLE && exactScheduleAllowed == false && (value.enabled || alerts > 0)) {
            SecondaryAction("Allow Exact Reminder Times", platform::requestExactSchedule, enabled = enabled)
        }
    }
    if (picking) {
        RegisterWorkspaceModal { picking = false }
        val time = rememberTimePickerState(value.hour, value.minute, is24Hour = true)
        TimePickerDialog(
            onDismissRequest = { picking = false },
            title = { Text("Reminder time", style = typography.titleMd) },
            confirmButton = {
                TextButton(onClick = {
                    picking = false
                    onChange(value.copy(hour = time.hour, minute = time.minute))
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { TimePicker(time) }
    }
}

@Composable
private fun ReminderToggle(title: String, subtitle: String?, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val typography = LocalAppTypography.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = AppSpacing.md)) {
            Text(title, style = typography.labelLg)
            subtitle?.let { Text(it, style = typography.bodySm, color = LocalAppColors.current.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        Switch(checked, onChange, enabled = enabled)
    }
}
