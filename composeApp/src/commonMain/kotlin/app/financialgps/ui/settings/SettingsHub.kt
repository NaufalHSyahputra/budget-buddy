package app.financialgps.ui.settings

import app.financialgps.ui.components.SingleLineText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.financialgps.data.FinanceStore
import app.financialgps.data.SQLitePortabilityService
import app.financialgps.data.TransactionFilter
import app.financialgps.domain.AppSettings
import app.financialgps.domain.DateRange
import app.financialgps.domain.PaydayCycleEngine
import app.financialgps.domain.PaydayRule
import app.financialgps.resources.ph_calculator
import app.financialgps.domain.WeekendAdjustment
import app.financialgps.resources.Res
import app.financialgps.resources.ph_database
import app.financialgps.resources.ph_upload_simple
import app.financialgps.resources.ph_clock_clockwise
import app.financialgps.resources.ph_calendar_blank
import app.financialgps.resources.ph_caret_right
import app.financialgps.resources.ph_sliders_horizontal
import app.financialgps.resources.ph_sparkle
import app.financialgps.resources.ph_file_csv
import app.financialgps.resources.ph_trash
import app.financialgps.resources.ph_download_simple
import app.financialgps.resources.ph_warning_octagon
import app.financialgps.ui.budgets.ordinal
import app.financialgps.ui.components.*
import app.financialgps.ui.files.*
import app.financialgps.ui.home.AppearanceSettings
import app.financialgps.ui.home.PrivacySettings
import app.financialgps.reminders.ReminderPlatform
import app.financialgps.ui.navigation.FinanceScreenData
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.theme.AppShapes
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.theme.tabularNumerals
import kotlinx.coroutines.CancellationException
import app.financialgps.data.storageDispatcher
import app.financialgps.sync.LocalSyncEngine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private enum class SettingsSheet { PAYDAY, WEEKEND, CYCLE_PREVIEW, SPENDING_METHOD, EXPORT, BACKUP, RESTORE, RESET }

@Composable
internal fun SettingsPane(
    section: SettingsSection,
    data: FinanceScreenData,
    settings: AppSettings,
    store: FinanceStore,
    currentFilter: TransactionFilter,
    onAlerts: () -> Unit,
    onOptionalFeatures: () -> Unit,
    reminders: ReminderPlatform,
    onBusy: (Boolean) -> Unit,
    onDatabaseReplaced: () -> Unit,
    onCustomizeHome: () -> Unit,
    initialExport: Boolean = false,
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    val scope = rememberCoroutineScope()
    val portability = remember(store) { SQLitePortabilityService(store) }
    val cloudSync = LocalSyncEngine.current
    var openSheet by remember { mutableStateOf<SettingsSheet?>(SettingsSheet.EXPORT.takeIf { initialExport }) }
    var proposedCycle by remember { mutableStateOf<PaydayRule?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var restoreTarget by remember { mutableStateOf<Pair<BackupSelection.File, String>?>(null) }
    var exportFormat by remember { mutableStateOf(ExportFormat.SQLITE) }

    fun setBusy(value: Boolean) {
        busy = value
        onBusy(value)
    }

    fun closeSheet() {
        if (busy) return
        openSheet = null
        proposedCycle = null
        restoreTarget = null
        error = null
    }

    fun open(sheet: SettingsSheet) {
        if (busy) return
        error = null
        message = null
        openSheet = sheet
    }

    fun <T> runTask(failure: String, operation: suspend () -> T, onSuccess: (T) -> Unit = {}) {
        if (busy) return
        error = null
        message = null
        setBusy(true)
        scope.launch {
            val result = try {
                Result.success(withContext(storageDispatcher) { operation() })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                Result.failure(exception)
            } finally {
                setBusy(false)
            }
            result.fold(onSuccess) { problem ->
                error = if (problem is UnsupportedBackupFile) "Choose a backup ending in .db or .sqlite." else failure
            }
        }
    }

    fun saveSettings(transform: (AppSettings) -> AppSettings) {
        runTask("Couldn't save the setting. Try again.", { store.updateSettings(data.zone, transform) }) {
            closeSheet()
        }
    }

    val pickBackup = rememberBackupPicker { selection ->
        setBusy(false)
        when (selection) {
            BackupSelection.Cancelled -> Unit
            BackupSelection.Unavailable -> error = "Couldn't open the file picker."
            is BackupSelection.File -> {
                runTask("Couldn't read the selected backup.", {
                    val filename = selection.name
                    checkBackupExtension(filename)
                    checkNotNull(filename)
                }) { filename ->
                    restoreTarget = selection to filename
                    open(SettingsSheet.RESTORE)
                }
            }
        }
    }

    val exportFile = rememberFileExporter { outcome ->
        setBusy(false)
        when (outcome) {
            ExportResult.CANCELLED -> Unit
            ExportResult.FAILED -> error = "Couldn't save the file. Choose a different location and try again."
            ExportResult.SAVED -> message =
                if (exportFormat == ExportFormat.SQLITE) "Database backup saved." else "Transactions CSV saved."
        }
    }

    fun export(format: ExportFormat, filter: TransactionFilter = TransactionFilter()) {
        if (busy) return
        closeSheet()
        message = null
        exportFormat = format
        setBusy(true)
        val date = data.today.toString().replace("-", "")
        val filename = when (format) {
            ExportFormat.SQLITE -> "budgetbuddy_backup_$date.db"
            ExportFormat.CSV -> "budgetbuddy_transactions_$date.csv"
        }
        exportFile(FileExport(filename, format) { path ->
            when (format) {
                ExportFormat.SQLITE -> portability.exportDatabaseFile(path)
                ExportFormat.CSV -> portability.exportTransactionsCsv(path, data.zone, filter)
            }
        })
    }

    when (section) {
        SettingsSection.AUTOMATION, SettingsSection.FEATURES -> Unit
        SettingsSection.CYCLE_AND_HOME -> {
            val flags = data.snapshot.assetBook.flags
            data.snapshot.legacyCycleConflict?.let { (local, shared) ->
                SettingsGroup("Choose a payday rule") {
                    Text("This device has an older payday rule. Choose which rule your devices should use.", style = typography.bodySm)
                    SecondaryAction("Use local: ${ordinal(local.day)} · ${local.weekendAdjustment.label()}", {
                        runTask("Couldn't resolve the payday rule.", { store.resolveLegacyCycle(true) })
                    }, enabled = !busy)
                    SecondaryAction("Use synced: ${ordinal(shared.day)} · ${shared.weekendAdjustment.label()}", {
                        runTask("Couldn't resolve the payday rule.", { store.resolveLegacyCycle(false) })
                    }, enabled = !busy)
                }
            }
            if (flags[app.financialgps.domain.FeatureFlag.SAFE_TO_SPEND] == true) SettingsGroup("Daily Safe-to-Spend") {
                SettingsRow("Spending method", Res.drawable.ph_calculator, enabled = !busy, preset = PresetColor.SAPPHIRE,
                    onClick = { open(SettingsSheet.SPENDING_METHOD) }, detail = when (settings.spendingMethod) {
                        app.financialgps.domain.SafeToSpendMethod.AVAILABLE_CASH -> "Available Cash"
                        app.financialgps.domain.SafeToSpendMethod.BUDGET_BASED -> "Budget-based"
                        null -> "Choose a method"
                    })
            }
            if (flags[app.financialgps.domain.FeatureFlag.PAYDAY] != false) SettingsGroup("Financial Cycle") {
                SettingsRow(
                    "Payday date", Res.drawable.ph_calendar_blank, enabled = !busy, preset = PresetColor.SAPPHIRE,
                    onClick = { open(SettingsSheet.PAYDAY) },
                    detail = if (settings.paydayConfigured) "${ordinal(settings.paydayRule.day)} of month" else "Calendar month", detailPill = true,
                )
                SettingsDivider()
                SettingsRow(
                    "Weekend rule", Res.drawable.ph_clock_clockwise, enabled = !busy, preset = PresetColor.AMBER,
                    onClick = { open(SettingsSheet.WEEKEND) }, detail = settings.paydayRule.weekendAdjustment.label(), detailPill = true,
                )
                val weekendRule = settings.paydayRule.weekendAdjustment
                val adjustment = weekendRule.takeIf {
                    it != WeekendAdjustment.EXACT_DATE &&
                        data.cycle != PaydayCycleEngine.cycleFor(data.today, PaydayRule(settings.paydayRule.day))
                }
                ActiveCycleBanner(data.cycle, adjustment)
            }
        }

        SettingsSection.APPEARANCE -> {
            AppearanceSettings(
                settings,
                onTheme = { theme -> saveSettings { it.copy(themeMode = theme) } },
                onAccent = { accent -> saveSettings { it.copy(accentTheme = accent) } },
                enabled = !busy,
            )
            SettingsGroup("Home Layout") {
                SettingsRow("Customize Home", Res.drawable.ph_sliders_horizontal, enabled = !busy, onClick = onCustomizeHome, preset = PresetColor.TEAL)
                SettingsDivider()
                SettingsRow("Optional Features", Res.drawable.ph_sparkle, enabled = !busy, onClick = onOptionalFeatures, preset = PresetColor.MAUVE)
            }
        }

        SettingsSection.PRIVACY -> PrivacySettings(
            settings.defaultPrivacyMask, { mask -> saveSettings { it.copy(defaultPrivacyMask = mask) } }, !busy,
        )

        SettingsSection.REMINDERS -> ReminderSettings(settings.dailyReminder, data.due.size, !busy, reminders,
            onChange = { reminder -> saveSettings { it.copy(dailyReminder = reminder) } }, onAlerts = onAlerts)

        SettingsSection.BACKUP_AND_DATA -> SettingsGroup("Local Data") {
            SettingsRow("Back up data (.db)", Res.drawable.ph_database, enabled = !busy, preset = PresetColor.INDIGO, onClick = { open(SettingsSheet.BACKUP) })
            SettingsDivider()
            SettingsRow("Restore from backup", Res.drawable.ph_upload_simple, enabled = !busy, preset = PresetColor.TEAL, onClick = {
                error = null
                message = null
                setBusy(true)
                pickBackup()
            })
            SettingsDivider()
            SettingsRow("Export Transactions (CSV)", Res.drawable.ph_file_csv, enabled = !busy, preset = PresetColor.EMERALD, onClick = { open(SettingsSheet.EXPORT) })
            SettingsDivider()
            SettingsRow("Reset All Data", Res.drawable.ph_trash, enabled = !busy, onClick = { open(SettingsSheet.RESET) },
                destructive = true)
        }

        SettingsSection.CLOUD_SYNC -> CloudSyncPane()
        SettingsSection.ABOUT -> AboutBudgetBuddy()
    }
    if (openSheet == null) error?.let { SetupError(it) }
    message?.let { Text(it, style = typography.bodyMd, color = colors.onSuccessContainer) }

    when (openSheet) {
        SettingsSheet.PAYDAY -> AdaptiveSheetOrDialog(true, ::closeSheet, paneLabel = "Payday date") {
            Text("Payday date", style = typography.titleMd)
            Text("Choose the day your Payday Cycle starts each month.", style = typography.bodyMd)
            LazyVerticalGrid(
                GridCells.Adaptive(48.dp), Modifier.fillMaxWidth().heightIn(max = 250.dp),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xs),
            ) {
                items((1..31).toList()) { day ->
                    val selected = day == settings.paydayRule.day
                    Surface(
                        onClick = {
                            proposedCycle = settings.paydayRule.copy(day = day)
                            open(SettingsSheet.CYCLE_PREVIEW)
                        },
                        enabled = !busy, shape = AppShapes.pill,
                        color = if (selected) colors.primary else colors.surfaceContainerLow,
                        contentColor = if (selected) colors.onPrimary else colors.onSurface,
                    ) {
                        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                            Text(day.toString(), style = typography.labelLg.tabularNumerals())
                        }
                    }
                }
            }
            SecondaryAction("Use calendar month", {
                proposedCycle = null
                open(SettingsSheet.CYCLE_PREVIEW)
            }, Modifier.fillMaxWidth(), enabled = !busy)
            error?.let { SetupError(it) }
            SecondaryAction("Cancel", ::closeSheet, Modifier.fillMaxWidth(), enabled = !busy)
        }

        SettingsSheet.WEEKEND -> AdaptiveSheetOrDialog(true, ::closeSheet, paneLabel = "Weekend rule") {
            Text("Weekend rule", style = typography.titleMd)
            WeekendAdjustment.entries.forEach { choice ->
                val select = {
                    proposedCycle = settings.paydayRule.copy(weekendAdjustment = choice)
                    open(SettingsSheet.CYCLE_PREVIEW)
                }
                if (choice == settings.paydayRule.weekendAdjustment) {
                    PrimaryButton(choice.label(), ::closeSheet, Modifier.fillMaxWidth(), enabled = !busy)
                } else SecondaryAction(choice.label(), select, Modifier.fillMaxWidth(), enabled = !busy)
            }
            error?.let { SetupError(it) }
            SecondaryAction("Cancel", ::closeSheet, Modifier.fillMaxWidth(), enabled = !busy)
        }

        SettingsSheet.CYCLE_PREVIEW -> AdaptiveSheetOrDialog(true, ::closeSheet, paneLabel = "Preview financial cycle") {
            val next = PaydayCycleEngine.cycleFor(data.today, proposedCycle ?: PaydayRule(1))
            Text("Preview financial cycle", style = typography.titleMd)
            Text("Current: ${data.cycle.displayLabel()}", style = typography.bodyMd)
            Text("After saving: ${next.displayLabel()}", style = typography.bodyMd)
            PrimaryButton("Save cycle", {
                val rule = proposedCycle ?: PaydayRule(1)
                saveSettings { it.copy(paydayDay = rule.day, weekendAdjustment = rule.weekendAdjustment,
                    paydayConfigured = proposedCycle != null, paydayInvalid = false) }
            }, Modifier.fillMaxWidth(), enabled = !busy)
            error?.let { SetupError(it) }
            SecondaryAction("Cancel", ::closeSheet, Modifier.fillMaxWidth(), enabled = !busy)
        }

        SettingsSheet.SPENDING_METHOD -> AdaptiveSheetOrDialog(true, ::closeSheet, paneLabel = "Spending method") {
            val flags = data.snapshot.assetBook.flags
            Text("Spending method", style = typography.titleMd)
            SecondaryAction("Available Cash", {
                saveSettings { it.copy(spendingMethod = app.financialgps.domain.SafeToSpendMethod.AVAILABLE_CASH) }
            }, Modifier.fillMaxWidth(), enabled = !busy)
            Text("Budget-based requires category budgets with this cycle's dates.", style = typography.bodySm)
            SecondaryAction("Budget-based", {
                saveSettings { it.copy(spendingMethod = app.financialgps.domain.SafeToSpendMethod.BUDGET_BASED) }
            }, Modifier.fillMaxWidth(), enabled = !busy)
            if (flags[app.financialgps.domain.FeatureFlag.BUDGETS] == false) {
                SecondaryAction("Manage Features", { closeSheet(); onOptionalFeatures() }, Modifier.fillMaxWidth(), enabled = !busy)
            }
            error?.let { SetupError(it) }
            SecondaryAction("Cancel", ::closeSheet, Modifier.fillMaxWidth(), enabled = !busy)
        }

        SettingsSheet.BACKUP -> AdaptiveSheetOrDialog(true, ::closeSheet, paneLabel = "Back up data") {
            Text("Back up data", style = typography.titleMd)
            Text("This file can include account details and the original text of captured notifications. Keep it somewhere private.",
                style = typography.bodyMd)
            PrimaryButton("Save backup", {
                closeSheet()
                export(ExportFormat.SQLITE)
            }, Modifier.fillMaxWidth(), enabled = !busy)
            SecondaryAction("Cancel", ::closeSheet, Modifier.fillMaxWidth(), enabled = !busy)
        }

        SettingsSheet.EXPORT -> AdaptiveSheetOrDialog(true, ::closeSheet, paneLabel = "Export Transactions") {
            Text("Export Transactions", style = typography.titleMd)
            Text("Save a CSV with local timestamps, wallet and category names, amounts, and notes.", style = typography.bodyMd)
            PrimaryButton("All Transactions", { export(ExportFormat.CSV) }, Modifier.fillMaxWidth(), enabled = !busy)
            if (currentFilter != TransactionFilter()) {
                SecondaryAction("Current Transaction Filters", { export(ExportFormat.CSV, currentFilter) }, Modifier.fillMaxWidth(), enabled = !busy)
            }
            SecondaryAction("Cancel", ::closeSheet, Modifier.fillMaxWidth(), enabled = !busy)
        }

        SettingsSheet.RESTORE -> restoreTarget?.let { (file, filename) ->
            AdaptiveSheetOrDialog(true, ::closeSheet, paneLabel = "Restore backup") {
                Text("Restore backup?", style = typography.titleMd)
                SingleLineText(filename, style = typography.labelLg)
                Text("This backup will replace local data and settings. BudgetBuddy will issue a new automation key.", style = typography.bodyMd)
                error?.let { SetupError(it) }
                DestructiveButton(
                    if (busy) "Restoring…" else "Replace Local Data", {
                        runTask("Couldn't restore this file. Choose a valid BudgetBuddy backup.", {
                            file.restoreInto(portability, markOnboardingCompleted = false)
                        }) {
                            closeSheet()
                            onDatabaseReplaced()
                        }
                    }, Modifier.fillMaxWidth(), enabled = !busy,
                )
                SecondaryAction("Cancel", ::closeSheet, Modifier.fillMaxWidth(), enabled = !busy)
            }
        }

        SettingsSheet.RESET -> ResetSheet(busy, error, cloudSync?.state?.value?.host != null, ::closeSheet) {
            runTask("Couldn't reset the local database.", {
                check(cloudSync?.disconnect() != false)
                portability.resetAllData()
            }) {
                closeSheet()
                onDatabaseReplaced()
            }
        }

        null -> Unit
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
        SingleLineText(title, Modifier.padding(horizontal = AppSpacing.xs), style = LocalAppTypography.current.titleMd)
        FinanceCard(Modifier.fillMaxWidth(), padding = 0.dp, spacing = 0.dp, content = content)
    }
}

@Composable
internal fun SettingsDivider() = HorizontalDivider(color = LocalAppColors.current.outlineVariant)

@Composable
private fun SettingsRow(
    title: String,
    icon: DrawableResource,
    enabled: Boolean,
    onClick: () -> Unit,
    detail: String? = null,
    preset: PresetColor? = null,
    destructive: Boolean = false,
    detailPill: Boolean = false,
) {
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp).clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = AppSpacing.md, vertical = AppSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically,
    ) {
        PastelIconBubble(
            painterResource(icon), preset ?: if (destructive) PresetColor.CRIMSON else PresetColor.SAPPHIRE,
            size = 40.dp,
        )
        Column(Modifier.weight(1f).padding(end = AppSpacing.md)) {
            SingleLineText(title, style = typography.labelLg, color = if (destructive) colors.onErrorContainer else colors.onSurface)
        }
        if (detail != null) {
            Box(Modifier.widthIn(max = 104.dp)) {
                if (detailPill) StatusPill(detail, colors.primaryContainer, colors.onPrimaryContainer)
                else SingleLineText(detail, style = typography.bodySm.tabularNumerals(), color = colors.onSurfaceVariant)
            }
        }
        FinanceIcon(Res.drawable.ph_caret_right, 16.dp, colors.onSurfaceVariant)
    }
}

@Composable
private fun ActiveCycleBanner(range: DateRange, adjustment: WeekendAdjustment?) {
    val colors = LocalAppColors.current
    val typography = LocalAppTypography.current
    Row(
        Modifier.fillMaxWidth().padding(start = AppSpacing.md, end = AppSpacing.md, bottom = AppSpacing.md)
            .background(colors.surfaceContainerLow, AppShapes.standard)
            .border(1.dp, colors.outlineVariant, AppShapes.standard).padding(AppSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        verticalAlignment = Alignment.Top,
    ) {
        PastelIconBubble(Res.drawable.ph_calendar_blank, colors.primary)
        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
            Text("Active Cycle", style = typography.labelMd, color = colors.onSurfaceVariant)
            SingleLineText(range.displayLabel(), style = typography.titleMd.tabularNumerals())
            adjustment?.let { StatusPill("Adjusted to ${it.label()}", colors.surfaceContainerHigh, colors.onSurfaceVariant) }
        }
    }
}

@Composable
private fun ResetSheet(saving: Boolean, error: String?, connected: Boolean, onClose: () -> Unit, onReset: () -> Unit) {
    var confirmationStep by remember { mutableStateOf(false) }
    var phrase by remember { mutableStateOf("") }
    val typography = LocalAppTypography.current
    val colors = LocalAppColors.current
    AdaptiveSheetOrDialog(true, onClose, paneLabel = "Reset All Local Data") {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
        ) {
            PastelIconBubble(painterResource(Res.drawable.ph_warning_octagon), PresetColor.CRIMSON, size = 44.dp)
            Text("Reset All Local Data?", style = typography.headlineMd, textAlign = TextAlign.Center)
            Text(
                "This permanently deletes your Wallets, transactions, Budgets, templates, debts, and custom categories from this device.",
                style = typography.bodyMd, color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            if (connected) Text("This also disconnects Cloud Sync on this device.", style = typography.bodyMd,
                color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            FinanceCard(Modifier.fillMaxWidth(), padding = AppSpacing.md, containerColor = colors.warningContainer) {
                Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                    FinanceIcon(Res.drawable.ph_download_simple, 18.dp, colors.onWarningContainer)
                    Text("You can save a backup from More before resetting.", style = typography.labelMd, color = colors.onWarningContainer)
                }
            }
            if (confirmationStep) {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)) {
                    FieldLabel("Type RESET to confirm")
                    WalletTextField(phrase, { phrase = it }, "Type RESET to confirm", Modifier.fillMaxWidth(), "RESET", !saving)
                }
            }
            error?.let { SetupError(it) }
        }
        DestructiveButton(
            when {
                saving -> "Resetting…"
                confirmationStep -> "Delete all data"
                else -> "Continue"
            },
            onClick = { if (confirmationStep) onReset() else confirmationStep = true },
            modifier = Modifier.fillMaxWidth(), enabled = !saving && (!confirmationStep || phrase == "RESET"),
        )
        SecondaryAction("Cancel", onClose, Modifier.fillMaxWidth(), enabled = !saving)
    }
}

internal fun WeekendAdjustment.label() = when (this) {
    WeekendAdjustment.EXACT_DATE -> "Exact Date"
    WeekendAdjustment.PREVIOUS_FRIDAY -> "Previous Friday"
    WeekendAdjustment.NEXT_MONDAY -> "Next Monday"
}
