package app.financialgps.ui.assets

import app.financialgps.ui.navigation.RegisterWorkspaceModal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.financialgps.data.FinanceStore
import app.financialgps.data.storageDispatcher
import app.financialgps.domain.AssetPreferences
import app.financialgps.domain.DEFAULT_GOLD_PRICE_ENDPOINT
import app.financialgps.domain.FeatureFlag
import app.financialgps.resources.Res
import app.financialgps.resources.ph_trend_up
import app.financialgps.ui.components.FieldLabel
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.PastelIconBubble
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.WalletTextField
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun OptionalFeaturesScreen(
    store: FinanceStore,
    preferences: AssetPreferences,
    highlight: FeatureFlag?,
    onBack: () -> Unit,
    onNotice: (String) -> Unit,
    onRequestPermission: () -> Unit,
) {
    val manager = store.featureFlags
    val flags by manager.flagsState.collectAsState()
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val scope = rememberCoroutineScope()
    var warning by remember { mutableStateOf<Pair<FeatureFlag, String>?>(null) }
    var pending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var endpoint by remember(preferences.baseUrl) { mutableStateOf(preferences.baseUrl) }

    fun change(action: suspend () -> Unit) {
        if (pending) return
        pending = true
        error = null
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Couldn't save your settings."
            } finally {
                pending = false
            }
        }
    }

    fun preference(transform: (AssetPreferences) -> AssetPreferences) = change {
        withContext(storageDispatcher) { store.assetRepository.updatePreferences(transform) }
    }


    ScreenHeader("Optional Features", onBack)
    Text("Turn on extra tools when you need them. Turning a feature off keeps its saved data on this device.",
        style = typography.bodySm, color = colors.onSurfaceVariant)
    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, spacing = 0.dp) {
        FeatureFlag.entries.forEach { flag ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp)
                    .background(if (flag == highlight) colors.primaryContainer else colors.surfaceContainer, AppShapes.md)
                    .padding(AppSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically,
            ) {
                PastelIconBubble(painterResource(when (flag) {
                    FeatureFlag.INVESTMENTS -> Res.drawable.ph_trend_up
                }), PresetColor.MAUVE, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    SingleLineText(flag.title, style = typography.labelLg)
                    Text(flag.description, style = typography.bodySm, color = colors.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Switch(flags.getValue(flag), onCheckedChange = { enabled ->
                    change {
                        val message = if (enabled) null else withContext(storageDispatcher) { manager.disableWarning(flag) }
                        if (message != null) warning = flag to message
                        else {
                            manager.setEnabled(flag, enabled)
                            if (enabled && flag == FeatureFlag.INVESTMENTS && preferences.maturityReminders) onRequestPermission()
                            if (!enabled) onNotice("${flag.title} hidden")
                        }
                    }
                }, enabled = !pending, modifier = Modifier.semantics { contentDescription = flag.title },
                    colors = SwitchDefaults.colors(checkedTrackColor = colors.primary))
            }
        }
    }
    if (flags.getValue(FeatureFlag.INVESTMENTS)) {
        FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md) {
            SingleLineText("Investment Settings", style = typography.titleMd)
            AssetSwitch("Auto-sync gold prices", preferences.autoSync, !pending) { value -> preference { it.copy(autoSync = value) } }
            Text("Fetch prices once a day for gold sources you use.", style = typography.bodySm, color = colors.onSurfaceVariant)
            AssetSwitch("Deposit maturity reminders", preferences.maturityReminders, !pending) { value ->
                preference { it.copy(maturityReminders = value) }
                if (value) onRequestPermission()
            }
            FieldLabel("Gold price server")
            WalletTextField(endpoint, { endpoint = it }, "Gold price server", Modifier.fillMaxWidth(),
                DEFAULT_GOLD_PRICE_ENDPOINT, !pending)
            if (endpoint != preferences.baseUrl) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    SecondaryAction("Use default", { endpoint = DEFAULT_GOLD_PRICE_ENDPOINT }, Modifier.weight(1f))
                    SecondaryAction("Save", { preference { it.copy(baseUrl = endpoint) } }, Modifier.weight(1f),
                        enabled = !pending && endpoint.startsWith("https://"))
                }
            }
        }
    }
    error?.let { SetupError(it) }

    warning?.let { (flag, message) ->
        RegisterWorkspaceModal({ if (!pending) warning = null })
        AlertDialog(
            onDismissRequest = { if (!pending) warning = null },
            title = { SingleLineText("Hide ${flag.title}?", style = typography.titleMd) },
            text = { Text(message, style = typography.bodyMd) },
            confirmButton = {
                TextButton(enabled = !pending, onClick = {
                    change {
                        manager.setEnabled(flag, false)
                        warning = null
                        onNotice("${flag.title} hidden")
                    }
                }) { SingleLineText("Hide Feature", style = typography.labelLg) }
            },
            dismissButton = { TextButton(onClick = { warning = null }) { SingleLineText("Cancel", style = typography.labelLg) } },
        )
    }
}

@Composable
internal fun AssetSwitch(title: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        SingleLineText(title, Modifier.weight(1f), style = LocalAppTypography.current.labelLg)
        Switch(checked, onChange, enabled = enabled, modifier = Modifier.semantics { contentDescription = title },
            colors = SwitchDefaults.colors(checkedTrackColor = LocalAppColors.current.primary))
    }
}
