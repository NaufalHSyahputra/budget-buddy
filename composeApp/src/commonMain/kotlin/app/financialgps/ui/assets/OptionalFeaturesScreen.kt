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
import app.financialgps.ui.components.FieldLabel
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.SingleLineText
import app.financialgps.ui.components.WalletTextField
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun OptionalFeaturesScreen(
    store: FinanceStore,
    preferences: AssetPreferences,
    highlight: FeatureFlag?,
    onBack: () -> Unit,
    onNotice: (String) -> Unit,
    onRequestPermission: () -> Unit,
    hasHoldings: Boolean = false,
    showHeader: Boolean = true,
) {
    val manager = store.featureFlags
    val flags by manager.flagsState.collectAsState()
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    val scope = rememberCoroutineScope()
    var warning by remember { mutableStateOf<Pair<FeatureFlag, String>?>(null) }
    var confirmDefaults by remember { mutableStateOf(false) }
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

    fun preference(confirmAutoSync: Boolean = false, transform: (AssetPreferences) -> AssetPreferences) = change {
        withContext(storageDispatcher) { store.assetRepository.updatePreferences(confirmAutoSync, transform) }
    }


    if (showHeader) ScreenHeader("Manage features", onBack)
    Text("Choose the tools available on this installation. Saved records and existing obligations stay in your ledger.",
        style = typography.bodySm, color = colors.onSurfaceVariant)
    FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, spacing = 0.dp) {
        FeatureFlag.entries.filter(manager::supports).forEach { flag ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp)
                    .background(if (flag == highlight) colors.primaryContainer else colors.surfaceContainer, AppShapes.md)
                    .padding(AppSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    SingleLineText(flag.title, style = typography.labelLg)
                    Text(flag.description, style = typography.bodySm, color = colors.onSurfaceVariant,
                        overflow = TextOverflow.Clip)
                }
                Switch(flags.getValue(flag), onCheckedChange = { enabled ->
                    change {
                        val message = if (enabled) null else withContext(storageDispatcher) { manager.disableWarning(flag) }
                        if (message != null) warning = flag to message
                        else {
                            manager.setEnabled(flag, enabled)
                        }
                    }
                }, enabled = !pending, modifier = Modifier.semantics { contentDescription = flag.title },
                    colors = SwitchDefaults.colors(checkedTrackColor = colors.primary))
            }
        }
    }
    SecondaryAction("Review recommended defaults", { confirmDefaults = true }, enabled = !pending)
    if (flags.getValue(FeatureFlag.INVESTMENTS) || preferences.autoSync || hasHoldings) {
        FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md) {
            SingleLineText("Investment Settings", style = typography.titleMd)
            AssetSwitch("Auto-sync gold prices", preferences.automaticRefreshEnabled, !pending) { value ->
                preference(confirmAutoSync = true) { it.copy(autoSync = value) }
            }
            if (preferences.refreshRequiresConfirmation)
                Text("Price refresh was paused before the update. Turn it on to resume.", style = typography.bodySm)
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

    if (confirmDefaults) {
        RegisterWorkspaceModal({ if (!pending) confirmDefaults = false })
        AlertDialog(
            onDismissRequest = { if (!pending) confirmDefaults = false },
            title = { Text("Recommended defaults") },
            text = {
                val changes = manager.recommendedDefaults().filter { (flag, value) -> flags[flag] != value }
                val on = changes.filterValues { it }.keys.joinToString { it.title }
                val off = changes.filterValues { !it }.keys.joinToString { it.title }
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                    Text("This changes local feature choices. Your sync choice and saved configuration are preserved.")
                    if (on.isNotEmpty()) Text("Turn on $on")
                    if (off.isNotEmpty()) Text("Turn off $off")
                    if (changes.isEmpty()) Text("This installation already uses the recommended choices.")
                }
            },
            confirmButton = {
                TextButton(enabled = !pending, onClick = {
                    change {
                        manager.applyRecommendedDefaults()
                        confirmDefaults = false
                        onNotice("Recommended defaults applied")
                    }
                }) { Text("Apply") }
            },
            dismissButton = { TextButton({ confirmDefaults = false }, enabled = !pending) { Text("Cancel") } },
        )
    }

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
