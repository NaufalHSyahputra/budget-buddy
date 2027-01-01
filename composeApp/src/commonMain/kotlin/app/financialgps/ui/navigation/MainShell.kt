package app.financialgps.ui.navigation

import app.financialgps.resources.*
import app.financialgps.domain.DashboardWidget
import app.financialgps.ui.budgets.AddedBudgetDetail
import app.financialgps.ui.budgets.AddedBudgetEditor
import app.financialgps.ui.budgets.BudgetWorkspace
import app.financialgps.ui.reports.ReportsWorkspace
import app.financialgps.ui.assets.PortfolioWorkspace
import app.financialgps.ui.assets.PortfolioActions
import app.financialgps.ui.assets.SavingsBalanceDialog
import app.financialgps.ui.debts.DebtWorkspace
import app.financialgps.ui.categories.CategoryWorkspace
import app.financialgps.ui.templates.TemplateWorkspace

import app.financialgps.ui.theme.LocalAppTypography
import app.financialgps.ui.rules.RuleEditorRequest
import app.financialgps.ui.rules.ruleRequestFromTransaction
import app.financialgps.data.RuleApplyScope
import app.financialgps.ui.rules.RuleBuilderDialog
import app.financialgps.ui.rules.CategoryRulesScreen
import app.financialgps.ui.components.SingleLineText
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.Text
import androidx.compose.material3.Snackbar
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import app.financialgps.data.FinanceStore
import app.financialgps.data.setWalletFavorite
import app.financialgps.data.setWalletSpendingEligibility
import app.financialgps.data.setDefaultTransactionWallet
import app.financialgps.data.IntelligenceAction
import app.financialgps.ui.intelligence.IntelligenceScreen
import app.financialgps.data.FinancialChatEngine
import app.financialgps.data.categoryBudget
import app.financialgps.data.transactionDetailsOrNull
import app.financialgps.domain.Budget as FinanceBudget
import app.financialgps.domain.AddedBudgetDraft
import app.financialgps.domain.MascotMood
import app.financialgps.receipts.supplementReceipt
import app.financialgps.data.SQLitePortabilityService
import app.financialgps.data.RecurringPosted
import app.financialgps.data.coveringSeries
import app.financialgps.domain.RecurringAmountScope
import app.financialgps.domain.RecurringItem
import app.financialgps.domain.RecurringStatus
import app.financialgps.domain.ThemePreference
import app.financialgps.domain.categoryDisplayName
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.formatIdr
import app.financialgps.domain.RecurringSeries
import app.financialgps.ui.recurring.InstallmentEditorSheet
import app.financialgps.ui.recurring.InstallmentList
import app.financialgps.ui.recurring.InstallmentPaymentSheet
import app.financialgps.ui.recurring.RecurringView
import app.financialgps.ui.recurring.AddEditRecurringSheet
import app.financialgps.ui.recurring.ConfirmEditOccurrenceSheet
import app.financialgps.ui.recurring.RecurringEditRequest
import app.financialgps.ui.recurring.RecurringScreen
import app.financialgps.ui.recurring.RecurringWorkspace
import app.financialgps.data.GoldPriceSyncService
import app.financialgps.data.GoldRefreshResult
import app.financialgps.reminders.ReminderPlatform
import app.financialgps.reminders.notification
import app.financialgps.quickactions.AppLaunchEvent
import app.financialgps.quickactions.AppLaunchInbox
import app.financialgps.quickactions.AppRoute
import app.financialgps.receipts.LocalReceiptTextInputFocus
import app.financialgps.receipts.ReceiptTextInputFocus
import app.financialgps.receipts.ReceiptLoadingSheet
import app.financialgps.receipts.ReceiptParserEngine
import app.financialgps.receipts.ReceiptPlatform
import app.financialgps.receipts.ReceiptReview
import app.financialgps.ui.debts.DebtHub
import app.financialgps.ui.debts.DebtSheet
import androidx.compose.runtime.LaunchedEffect
import app.financialgps.domain.AppSettings
import app.financialgps.domain.DebtStatus
import app.financialgps.domain.AssetGroup
import app.financialgps.domain.AssetType
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.GoldSource
import app.financialgps.ui.assets.AssetAction
import app.financialgps.ui.assets.AssetEditor
import app.financialgps.ui.assets.AssetOperationSheet
import app.financialgps.ui.assets.AssetsScreen
import app.financialgps.ui.assets.OptionalFeaturesScreen
import app.financialgps.domain.BudgetType
import app.financialgps.domain.CategoryType
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.TransactionType
import app.financialgps.ui.budgets.BudgetDetail
import app.financialgps.ui.budgets.BudgetsScreen
import app.financialgps.ui.budgets.BudgetTypeSheet
import app.financialgps.ui.budgets.DeleteBudgetSheet
import app.financialgps.ui.budgets.EditBudgetForm
import app.financialgps.ui.budgets.NewBudgetForm
import app.financialgps.ui.categories.CategoriesScreen
import app.financialgps.ui.categories.CategoryDeleteSheet
import app.financialgps.ui.categories.CategoryDetail
import app.financialgps.ui.categories.CategoryForm
import app.financialgps.ui.components.AdaptiveSheetOrDialog
import app.financialgps.ui.components.ScreenHeader
import app.financialgps.ui.components.displayLabel
import app.financialgps.ui.files.ExportFormat
import app.financialgps.ui.files.ExportResult
import app.financialgps.ui.files.FileExport
import app.financialgps.ui.files.rememberFileExporter
import app.financialgps.ui.components.FinanceCard
import app.financialgps.ui.components.PastelIconBubble
import app.financialgps.ui.components.SecondaryAction
import app.financialgps.ui.components.SelectionRow
import app.financialgps.ui.home.HomeLanding
import app.financialgps.ui.home.HomeReturnDismissal
import app.financialgps.ui.home.HomeWorkspaceActions
import app.financialgps.ui.home.HomeWidgetActions
import app.financialgps.ui.home.CustomizeHomeSheet
import app.financialgps.domain.UpcomingKind
import app.financialgps.ui.transactions.ReportLedgerFilter
import app.financialgps.ui.onboarding.SetupError
import app.financialgps.ui.reports.ReportsScreen
import app.financialgps.domain.ReportWindow
import app.financialgps.ui.reports.ReportsSelection
import app.financialgps.ui.settings.MoreDestination
import app.financialgps.ui.settings.MoreHub
import app.financialgps.ui.settings.SettingsPane
import app.financialgps.ui.settings.SettingsSection
import app.financialgps.ui.settings.rememberCloudStatus
import app.financialgps.sync.LocalSyncEngine
import app.financialgps.ui.settings.SettingsWorkspace
import app.financialgps.ui.settings.moreHubUiState
import app.financialgps.ui.templates.TemplateDeleteSheet
import app.financialgps.ui.templates.TemplateForm
import app.financialgps.ui.templates.TemplatesScreen
import app.financialgps.ui.theme.AppSpacing
import app.financialgps.ui.theme.LocalAppColors
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.transactions.EntryRequest
import app.financialgps.ui.transactions.EntrySaveFeedback
import app.financialgps.ui.transactions.TransactionSavedMessage
import app.financialgps.ui.transactions.canUseTemplate
import app.financialgps.ui.transactions.TransactionEntryDialogs
import app.financialgps.ui.transactions.TransactionEntryState
import app.financialgps.ui.transactions.DraftNotPendingException
import app.financialgps.ui.transactions.saveTransactionEntry
import app.financialgps.ui.transactions.HistoryFilters
import app.financialgps.ui.transactions.TransactionsScreen
import app.financialgps.ui.transactions.TransactionsWorkspace
import app.financialgps.ui.transactions.LedgerWorkspaceActions
import app.financialgps.domain.CategoryRuleDraft
import app.financialgps.ui.wallets.AdjustBalanceSheet
import app.financialgps.ui.wallets.PayBillSheet
import app.financialgps.ui.wallets.WalletActions
import app.financialgps.ui.wallets.WalletDetail
import app.financialgps.ui.wallets.WalletForm
import app.financialgps.ui.wallets.WalletsScreen
import app.financialgps.ui.wallets.WalletWorkspace
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import app.financialgps.automation.*
import app.financialgps.ui.automation.*
import app.financialgps.data.storageDispatcher
import app.financialgps.data.withDatabaseLock
import app.financialgps.domain.clearedCreditBalance
import app.financialgps.domain.reachedSavingsTarget
import app.financialgps.domain.Account
import app.financialgps.domain.AccountGroup
import app.financialgps.ui.components.LocalMascotSpeech
import app.financialgps.ui.components.MascotSpeech
import app.financialgps.ui.components.MascotSpeechOverlay
import app.financialgps.ui.components.MascotEmptyContext
import app.financialgps.ui.components.MascotEmptyState
import app.financialgps.ui.components.PastelConfettiOverlay
import app.financialgps.ui.components.SegmentedPillRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

private sealed interface Page {
    data object Intelligence : Page
    data object Timeline : Page
    data object Merchants : Page
    data object AutomationInbox : Page
    data object Wallets : Page
    data class CreditWallets(val accountId: Long? = null) : Page
    data object Recurring : Page
    data class RecurringDetail(val id: String) : Page
    data object AssetOverview : Page
    data class Assets(val group: AssetGroup, val id: String? = null) : Page
    data class OptionalFeatures(val highlight: FeatureFlag? = null) : Page
    data class Debts(val person: String? = null) : Page
    data class Settings(val section: SettingsSection, val export: Boolean = false) : Page
    data class Wallet(val id: Long) : Page
    data class EditWallet(val id: Long?, val creditDefault: Boolean = false) : Page
    data object Budgets : Page
    data class Budget(val id: Long) : Page
    data class EventBudget(val id: String) : Page
    data class NewBudget(val type: BudgetType, val categoryId: Long? = null, val initial: FinanceBudget? = null, val onSaved: (() -> Unit)? = null) : Page
    data class EditBudget(val id: Long) : Page
    data object Categories : Page
    data class Category(val id: Long) : Page
    data class EditCategory(val id: Long?) : Page
    data object CategoryRules : Page
    data object Templates : Page
    data class EditTemplate(val id: Long?) : Page
}

private data class EventBudgetEditorRequest(val id: String? = null, val initial: AddedBudgetDraft? = null, val onSaved: (() -> Unit)? = null)

private data class BillPaymentRequest(val accountId: Long, val amount: Long)

private data class OccurrenceRequest(val id: String, val payProjected: Boolean = false)

private data class CardScanRequest(val walletId: Long?)

private fun Page?.isEditor() = this is Page.EditWallet || this is Page.EditCategory || this is Page.EditTemplate ||
    this is Page.EditBudget || this is Page.NewBudget

private fun Page?.hasInspector() =
    this == Page.Wallets || this is Page.CreditWallets || this is Page.Wallet || this == Page.Recurring || this is Page.RecurringDetail ||
        this == Page.Budgets || this == Page.AssetOverview || this is Page.Assets || this is Page.Debts ||
        this == Page.Categories || this == Page.Templates

private fun workspaceDestination(page: Page?, tab: MainTab) = when (page) {
    Page.Wallets, is Page.CreditWallets, is Page.Wallet, is Page.EditWallet -> WorkspaceDestination.WALLETS
    Page.Recurring, is Page.RecurringDetail -> WorkspaceDestination.RECURRING
    Page.AssetOverview, is Page.Assets -> WorkspaceDestination.ASSETS
    is Page.Debts -> WorkspaceDestination.DEBTS
    Page.Budgets, is Page.EventBudget, is Page.Budget, is Page.NewBudget, is Page.EditBudget -> WorkspaceDestination.BUDGETS
    Page.Categories, is Page.Category, is Page.EditCategory -> WorkspaceDestination.CATEGORIES
    Page.CategoryRules -> WorkspaceDestination.RULES
    Page.Templates, is Page.EditTemplate -> WorkspaceDestination.TEMPLATES
    Page.Intelligence, Page.Timeline, Page.Merchants -> WorkspaceDestination.REPORTS
    Page.AutomationInbox -> WorkspaceDestination.TRANSACTIONS
    is Page.Settings, is Page.OptionalFeatures -> WorkspaceDestination.SETTINGS
    null -> when (tab) {
        MainTab.HOME -> WorkspaceDestination.DASHBOARD
        MainTab.TRANSACTIONS -> WorkspaceDestination.TRANSACTIONS
        MainTab.REPORTS -> WorkspaceDestination.REPORTS
        MainTab.WALLETS -> WorkspaceDestination.WALLETS
        MainTab.MORE -> WorkspaceDestination.SETTINGS
    }
}

private sealed interface MasterDataDeletion {
    data class Category(val id: Long) : MasterDataDeletion
    data class Template(val id: Long) : MasterDataDeletion
    data class Budget(val id: Long) : MasterDataDeletion
}

private sealed interface AssetSheet {
    data class Editor(val type: AssetType, val id: String? = null) : AssetSheet
    data class Operation(val id: String, val action: AssetAction) : AssetSheet
    data class Balance(val id: String) : AssetSheet
}

@Composable
internal fun MainShell(
    store: FinanceStore, settings: AppSettings, reminders: ReminderPlatform,
    launchInbox: AppLaunchInbox?, receiptPlatform: ReceiptPlatform,
    goldPrices: GoldPriceSyncService,
    homeReturnDismissal: HomeReturnDismissal?,
) {
    val platformTextFocus = LocalReceiptTextInputFocus.current
    val textFocus = remember(platformTextFocus) { platformTextFocus ?: ReceiptTextInputFocus() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val window = AppWindowSizeClass.forWidth(maxWidth.value)
        CompositionLocalProvider(LocalAppWindowSizeClass provides window, LocalReceiptTextInputFocus provides textFocus) {
            MainShellContent(store, settings, reminders, launchInbox, receiptPlatform, goldPrices, homeReturnDismissal)
        }
    }
}

@Composable
@OptIn(ExperimentalComposeUiApi::class, ExperimentalResourceApi::class)
private fun MainShellContent(
    store: FinanceStore, settings: AppSettings, reminders: ReminderPlatform,
    launchInbox: AppLaunchInbox?, platformReceipts: ReceiptPlatform,
    goldPrices: GoldPriceSyncService,
    homeReturnDismissal: HomeReturnDismissal?,
) {
    val size = LocalAppWindowSizeClass.current
    val wide = size.isWide
    val simpleFinance = !wide && store.featurePlatform == app.financialgps.domain.FeaturePlatform.ANDROID
    val featureChoices by store.featureFlags.flagsState.collectAsState()
    fun enabled(flag: FeatureFlag) = featureChoices.getValue(flag)
    val receiptPlatform = if (enabled(FeatureFlag.OCR)) platformReceipts else ReceiptPlatform.None
    val colors = LocalAppColors.current
    val revision by store.revision.collectAsState()
    val zone = TimeZone.currentSystemDefault()
    val today by produceState(Clock.System.now().toLocalDateTime(zone).date, zone) {
        while (true) {
            value = Clock.System.now().toLocalDateTime(zone).date
            delay(30_000)
        }
    }
    val dismissedReminders = remember(today) { mutableStateListOf<String>() }
    val result by produceState<Result<Pair<Long, FinanceScreenData>>?>(null, store, revision, settings, today, zone) {
        value = withContext(storageDispatcher) {
            try {
                Result.success(revision to FinanceScreenData(store.snapshot(), settings, today, zone))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
        }
    }
    val snapshot = result?.getOrNull()
    val data = snapshot?.second
    val automationPlatform = LocalAutomationPlatform.current
    val assistantSession by remember(store) { lazy { AssistantSession() } }
    val assistantEngine by remember(store, automationPlatform.localSlm, zone) {
        lazy { FinancialChatEngine(store, automationPlatform.localSlm, zone) }
    }
    var automationOverlay by remember { mutableStateOf<AutomationInboxOverlay?>(null) }
    var voiceTranscript by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableStateOf(MainTab.HOME) }
    val pages = remember { mutableStateListOf<Page>() }
    val page = pages.lastOrNull() ?: Page.Wallets.takeIf { tab == MainTab.WALLETS }
    val observingAutomation = page == Page.AutomationInbox || (page as? Page.Settings)?.section == SettingsSection.AUTOMATION ||
        automationOverlay == AutomationInboxOverlay.Assistant || automationOverlay == AutomationInboxOverlay.Voice ||
        automationOverlay is AutomationInboxOverlay.Draft
    val automationState = if (observingAutomation) rememberAutomationInboxState(store.automation).value else null
    var masked by remember(settings.defaultPrivacyMask) { mutableStateOf(settings.defaultPrivacyMask) }
    var entrySaveFeedback by remember(store) { mutableStateOf<EntrySaveFeedback?>(null) }
    val dashboardPreferences by store.dashboardWidgets.preferences.collectAsState()
    val widgetConfigs = dashboardPreferences.widgets.filter { config ->
        when (config.widget) {
            DashboardWidget.CATEGORY_BUDGETS -> enabled(FeatureFlag.BUDGETS)
            DashboardWidget.STAGING_INBOX -> enabled(FeatureFlag.INBOX) || enabled(FeatureFlag.NOTIFICATIONS)
            DashboardWidget.SAVINGS_GOALS -> enabled(FeatureFlag.SAVINGS)
            DashboardWidget.BORROW_LEND -> enabled(FeatureFlag.DEBT)
            DashboardWidget.NEEDS_REVIEW -> enabled(FeatureFlag.AUTO_CATEGORIZE)
            else -> true
        }
    }
    val showHeroSavingsRate = dashboardPreferences.showHeroSavingsRate
    var customizingHome by remember { mutableStateOf(false) }
    var paletteOpen by remember { mutableStateOf(false) }
    var selectedDebt by remember { mutableStateOf<String?>(null) }
    var assetSheet by remember { mutableStateOf<AssetSheet?>(null) }
    var refreshingGold by remember { mutableStateOf(false) }
    var goldRefreshResults by remember { mutableStateOf<Map<GoldSource, GoldRefreshResult>>(emptyMap()) }
    var celebrationId by remember { mutableIntStateOf(0) }
    var celebrating by remember { mutableStateOf(false) }
    fun celebrate() {
        celebrationId++
        celebrating = true
    }
    var goldRetryLimited by remember { mutableStateOf<Set<GoldSource>>(emptySet()) }
    var ruleEditor by remember { mutableStateOf<RuleEditorRequest?>(null) }
    val transactionEntry = remember { TransactionEntryState() }
    val transactionEntryUi = transactionEntry.uiState
    val entry = transactionEntryUi.request
    val loadingReceipt = transactionEntryUi.loadingReceipt
    var billPayment by remember { mutableStateOf<BillPaymentRequest?>(null) }
    var recurringEditor by remember { mutableStateOf<RecurringEditRequest?>(null) }
    var installmentEditor by remember { mutableStateOf<RecurringEditRequest?>(null) }
    var installmentPayment by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var installmentDeletion by remember { mutableStateOf<RecurringSeries?>(null) }
    var recurringView by remember { mutableStateOf(RecurringView.ALL) }
    var recurringOccurrence by remember { mutableStateOf<OccurrenceRequest?>(null) }
    var recurringRefresh by remember { mutableIntStateOf(0) }
    val cardScanner = app.financialgps.cards.LocalCardScanner.current.takeIf { enabled(FeatureFlag.SMART_CARD_SCAN) }
    var scanRequest by remember(page, tab, cardScanner) { mutableStateOf<CardScanRequest?>(null) }
    val openCardScan: ((Long?) -> Unit)? = cardScanner?.let {
        { walletId -> scanRequest = CardScanRequest(walletId) }
    }
    var adjustWallet by remember { mutableStateOf<Long?>(null) }
    var categoryType by remember { mutableStateOf(CategoryType.EXPENSE) }
    var deletion by remember { mutableStateOf<MasterDataDeletion?>(null) }
    var budgetType by remember { mutableStateOf(BudgetType.REPEATED) }
    var choosingBudgetType by remember { mutableStateOf(false) }
    var eventBudgetEditor by remember { mutableStateOf<EventBudgetEditorRequest?>(null) }
    var historyFilters by remember { mutableStateOf(HistoryFilters()) }
    var reportSelection by remember { mutableStateOf(ReportsSelection()) }
    var reportOrigin by remember { mutableStateOf<Pair<MainTab, List<Page>>?>(null) }
    var settingsBusy by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(entrySaveFeedback, result) {
        val pendingFeedback = entrySaveFeedback ?: return@LaunchedEffect
        val feedback = snapshot?.let { (snapshotRevision, _) -> pendingFeedback.onSnapshot(snapshotRevision) }
            ?: TransactionSavedMessage.takeIf { result?.isFailure == true }
        if (feedback != null) {
            entrySaveFeedback = null
            scope.launch { snackbar.showSnackbar(feedback) }
        }
    }
    val homeScroll = rememberScrollState()
    val moreScroll = rememberScrollState()
    val homeState = rememberSaveableStateHolder()
    fun routeFeature(target: Page): FeatureFlag? = when (target) {
        Page.Budgets, is Page.NewBudget, is Page.EditBudget, is Page.Budget, is Page.EventBudget -> FeatureFlag.BUDGETS
        Page.Recurring, is Page.RecurringDetail -> FeatureFlag.RECURRING
        Page.Templates, is Page.EditTemplate -> FeatureFlag.TEMPLATES
        Page.CategoryRules -> FeatureFlag.AUTO_CATEGORIZE
        is Page.Debts -> FeatureFlag.DEBT.takeIf { target.person == null }
        is Page.Assets -> if (target.id != null) null
            else if (target.group == AssetGroup.SAVINGS) FeatureFlag.SAVINGS else FeatureFlag.INVESTMENTS
        Page.Intelligence -> FeatureFlag.INTELLIGENCE
        Page.Timeline -> FeatureFlag.TIMELINE
        Page.Merchants -> FeatureFlag.MERCHANTS
        else -> null
    }

    fun canReviewDrafts() = enabled(FeatureFlag.INBOX) || enabled(FeatureFlag.NOTIFICATIONS)
    fun pageAvailable(target: Page): Boolean {
        if (routeFeature(target)?.let { !enabled(it) } == true) return false
        return when (target) {
            Page.AutomationInbox -> canReviewDrafts()
            is Page.Settings -> when (target.section) {
                SettingsSection.AUTOMATION -> app.financialgps.domain.automationFeatures.any(::enabled)
                SettingsSection.CYCLE_AND_HOME -> enabled(FeatureFlag.PAYDAY) || enabled(FeatureFlag.SAFE_TO_SPEND) ||
                    data?.snapshot?.legacyCycleConflict != null
                else -> true
            }
            else -> true
        }
    }

    LaunchedEffect(featureChoices, saving, settingsBusy) {
        if (!saving && !settingsBusy) {
            pages.removeAll { !pageAvailable(it) }
            if (tab == MainTab.REPORTS && !enabled(FeatureFlag.REPORTS)) tab = MainTab.HOME
            if (automationOverlay == AutomationInboxOverlay.Assistant && !enabled(FeatureFlag.ASSISTANT) ||
                automationOverlay == AutomationInboxOverlay.Voice && !enabled(FeatureFlag.VOICE)) automationOverlay = null
        }
    }

    fun open(target: Page) {
        if (saving || settingsBusy) return
        if (!pageAvailable(target)) return
        error = null
        pages.add(target)
    }

    fun select(target: MainTab) {
        if (saving || settingsBusy || target == MainTab.REPORTS && !enabled(FeatureFlag.REPORTS)) return
        error = null
        if (target == MainTab.REPORTS && tab != MainTab.REPORTS) reportOrigin = tab to pages.toList()
        if (target != MainTab.REPORTS) reportOrigin = null
        pages.clear()
        tab = target
    }

    fun back() {
        if (saving || settingsBusy) return
        error = null
        if (pages.isNotEmpty()) {
            pages.removeAt(pages.lastIndex)
        } else if (tab == MainTab.REPORTS) {
            val origin = reportOrigin
            reportOrigin = null
            tab = origin?.first ?: MainTab.HOME
            pages.addAll(origin?.second.orEmpty().filter(::pageAvailable))
        } else {
            tab = MainTab.HOME
        }
    }

    fun showEntry(request: EntryRequest) {
        if (saving || settingsBusy) return
        val source = request.source
        val category = request.category
        if (request.entry == null && source != null && data?.accounts?.get(source)?.isArchived != false) {
            scope.launch { snackbar.showSnackbar("This wallet is no longer available") }
            return
        }
        if (category != null && data?.categories?.get(category)?.let { !it.isSystem && it.type.name == request.type.name } != true) {
            scope.launch { snackbar.showSnackbar("This category is unavailable for the transaction type") }
            return
        }
        if (request.merchant != null && !enabled(FeatureFlag.MERCHANTS)) return
        error = null
        transactionEntry.open(request)
    }

    fun openAutomationInbox() {
        if (pages.lastOrNull() != Page.AutomationInbox &&
            canReviewDrafts()) open(Page.AutomationInbox)
    }

    fun openAssistant() {
        if (!saving && !settingsBusy && enabled(FeatureFlag.ASSISTANT)) automationOverlay = AutomationInboxOverlay.Assistant
    }

    fun openVoice() {
        if (!saving && !settingsBusy && enabled(FeatureFlag.VOICE)) automationOverlay = AutomationInboxOverlay.Voice
    }

    fun editAssistantProposal(proposal: FinancialProposal, onSaved: () -> Unit): Boolean {
        when (proposal) {
            is FinancialProposal.Transaction -> {
                val prefill = proposal.transactionDetailsOrNull(Clock.System.now()) ?: return false
                automationOverlay = null
                val split = if (proposal.action == TransactionAction.SPLIT_EXPENSE) {
                    app.financialgps.ui.debts.ExpenseSplit(proposal.counterparty.orEmpty(), proposal.lentAmount)
                } else null
                showEntry(EntryRequest(prefill = prefill, useDetailed = true,
                    initialSplit = split, onSaved = onSaved))
            }
            is FinancialProposal.Plan -> when (proposal.kind) {
                PlanningKind.CATEGORY_RULE -> {
                    val category = proposal.categoryId ?: return false
                    if (proposal.titleOrKeyword.isBlank()) return false
                    automationOverlay = null
                    ruleEditor = RuleEditorRequest(draft = CategoryRuleDraft(proposal.titleOrKeyword, category), onSaved = onSaved)
                }
                PlanningKind.CATEGORY_BUDGET -> {
                    if (proposal.categoryId == null || proposal.amountLimit <= 0) return false
                    val initial = categoryBudget(proposal, today, settings.paydayRule)
                    automationOverlay = null
                    val type = if (proposal.cycle == PlanningCycle.ONE_TIME) BudgetType.ONE_TIME else BudgetType.REPEATED
                    open(Page.NewBudget(type, proposal.categoryId, initial, onSaved))
                }
                PlanningKind.EVENT_BUDGET -> {
                    if (proposal.titleOrKeyword.isBlank() || proposal.amountLimit <= 0) return false
                    automationOverlay = null
                    eventBudgetEditor = EventBudgetEditorRequest(initial = AddedBudgetDraft(proposal.titleOrKeyword, proposal.amountLimit), onSaved = onSaved)
                }
                PlanningKind.MERCHANT_AUTO_POST -> return false
            }
        }
        return true
    }

    fun reviewStaging(draft: StagingDraft) {
        val details = draft.ledgerDetails()
        if (details != null && draft.lent == 0L) {
            scope.launch {
                try {
                    val duplicates = withContext(storageDispatcher) { store.automation.reviewDuplicates(draft.id, zone) }
                    showEntry(EntryRequest(prefill = details, useDetailed = true, stagingId = draft.id,
                        reviewedDuplicates = duplicates))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    snackbar.showSnackbar("Couldn't open the draft for review")
                }
            }
        } else automationOverlay = AutomationInboxOverlay.Draft(draft)
    }

    fun dispatchAutomation(source: AutomationSource, payload: ProgrammableTransactionPayload) {
        if (!enabled(FeatureFlag.URI_AUTOMATION)) {
            scope.launch { snackbar.showSnackbar("URI automation is off") }
            return
        }
        scope.launch {
            try {
                val draft = withContext(storageDispatcher) {
                    store.automation.ingestWithAi(source, payload, automationPlatform.localSlm, zone)
                }
                if (draft?.status == StagingStatus.PENDING) {
                    open(Page.AutomationInbox)
                    if (draft.reviewReason == null && (source == AutomationSource.URI_TX || source == AutomationSource.URI_TEMPLATE)) {
                        reviewStaging(draft)
                    }
                } else if (draft?.status == StagingStatus.AUTO_POSTED) snackbar.showSnackbar("Transaction posted")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbar.showSnackbar("Couldn’t capture the transaction")
            }
        }
    }

    fun openAsset(group: AssetGroup, id: String? = null) {
        val flag = if (group == AssetGroup.SAVINGS) FeatureFlag.SAVINGS else FeatureFlag.INVESTMENTS
        val existing = id != null && data?.snapshot?.assetBook?.holdings?.any { it.id == id && it.group == group } == true
        open(if (existing || enabled(flag)) Page.Assets(group, id) else Page.OptionalFeatures(flag))
    }

    fun openEntry(row: LedgerEntry) {
        val asset = data?.snapshot?.assetBook?.holdings?.firstOrNull { it.id == row.assetId }
        if (asset != null) openAsset(asset.group, asset.id)
        else showEntry(EntryRequest(entry = row))
    }

    fun refreshGold(source: GoldSource?) {
        if (refreshingGold) return
        val sources = source?.let(::listOf) ?: data?.snapshot?.assetBook?.visible.orEmpty()
            .mapNotNull { it.details.source }.filterNot { it == GoldSource.MANUAL }.distinct()
        if (sources.isEmpty()) return
        refreshingGold = true
        goldRetryLimited = goldRetryLimited - sources.toSet()
        scope.launch {
            try {
                for (provider in sources) {
                    when (val result = goldPrices.refresh(provider)) {
                        GoldRefreshResult.TRY_AGAIN_SOON -> goldRetryLimited = goldRetryLimited + provider
                        GoldRefreshResult.SKIPPED -> Unit
                        else -> goldRefreshResults = goldRefreshResults + (provider to result)
                    }
                }
            } finally {
                refreshingGold = false
            }
        }
    }

    fun dismissWorkspaceSheets() {
        transactionEntry.reset()
        billPayment = null
        eventBudgetEditor = null
        installmentEditor = null
        installmentPayment = null
        installmentDeletion = null
        recurringEditor = null
        recurringOccurrence = null
        selectedDebt = null
        assetSheet = null
        ruleEditor = null
        adjustWallet = null
        deletion = null
        choosingBudgetType = false
        customizingHome = false
        paletteOpen = false
        automationOverlay = null
        if (pages.lastOrNull().isEditor()) pages.removeAt(pages.lastIndex)
        error = null
    }

    fun resetForLaunch() {
        dismissWorkspaceSheets()
        select(MainTab.HOME)
    }

    val pending = launchInbox?.pending?.collectAsState()?.value?.firstOrNull()
    val sheetIsOpen = entry != null || billPayment != null || selectedDebt != null || adjustWallet != null || deletion != null ||
        choosingBudgetType || loadingReceipt != null || ruleEditor != null || assetSheet != null || customizingHome ||
        recurringEditor != null || recurringOccurrence != null || eventBudgetEditor != null ||
        installmentEditor != null || installmentPayment != null || installmentDeletion != null || page.isEditor()
    val modalIsOpen = sheetIsOpen || paletteOpen || automationOverlay != null || scanRequest != null
    LaunchedEffect(pending, data != null, saving, settingsBusy, modalIsOpen) {
        val delivery = pending ?: return@LaunchedEffect
        val screen = data ?: return@LaunchedEffect
        if (saving || settingsBusy || (delivery.waitForFreeSheet && modalIsOpen) ||
            launchInbox?.take(delivery, settings.onboardingCompleted) != true) return@LaunchedEffect
        val launch = delivery.event
        val disabled = when (launch) {
            is AppLaunchEvent.Route -> !launch.available(receiptPlatform.supported, ::enabled)
            is AppLaunchEvent.Receipt, is AppLaunchEvent.ImageUnavailable -> !receiptPlatform.supported
            is AppLaunchEvent.Document -> !enabled(FeatureFlag.STATEMENT_IMPORT) &&
                (!receiptPlatform.supported || !launch.shared || !launch.name.endsWith(".pdf", ignoreCase = true))
        }
        if (disabled) {
            if (launch is AppLaunchEvent.Receipt) launch.bytes.fill(0)
            if (launch is AppLaunchEvent.Document) launch.bytes.fill(0)
            scope.launch { snackbar.showSnackbar("This feature is off. You can turn it on in Manage features.") }
            return@LaunchedEffect
        }
        resetForLaunch()
        when (launch) {
            is AppLaunchEvent.Route -> when (val route = launch.destination) {
                is AppRoute.New -> showEntry(EntryRequest(
                    type = route.type.transactionType ?: TransactionType.EXPENSE,
                    startInDebt = route.type.transactionType == null,
                ))
                is AppRoute.Template -> {
                    val template = screen.snapshot.templates.firstOrNull { it.id == route.id && screen.canUseTemplate(it.details) }
                    if (launch.fromWidget && masked) {
                        select(MainTab.HOME)
                        scope.launch { snackbar.showSnackbar("Open the template inside BudgetBuddy to review its details") }
                        return@LaunchedEffect
                    }
                    showEntry(EntryRequest(template = template?.details))
                    if (template == null) scope.launch { snackbar.showSnackbar("Template unavailable. Enter the transaction manually.") }
                }
                AppRoute.Voice -> openVoice()
                is AppRoute.Automation -> dispatchAutomation(route.source, route.payload)
                AppRoute.Scan -> showEntry(EntryRequest(openScanner = true))
                AppRoute.Templates -> {
                    select(MainTab.MORE)
                    open(Page.Templates)
                }
                AppRoute.Investments -> {
                    select(MainTab.MORE)
                    openAsset(AssetGroup.INVESTMENT)
                }
            }
            is AppLaunchEvent.Document -> {
                scope.launch {
                    try {
                        val rows = withContext(storageDispatcher) {
                            val text = if (launch.name.endsWith(".csv", true)) launch.bytes.decodeToString()
                                else checkNotNull(automationPlatform.extractPdf) { "PDF reading is unavailable" }(launch.bytes)
                            statementRows(launch.name, text, zone).filter { it.text.isNotBlank() }
                        }
                        if (rows.isEmpty()) snackbar.showSnackbar("No transactions found in this file")
                        else if (rows.any(StatementRow::isStatement)) {
                            error = null
                            if (enabled(FeatureFlag.STATEMENT_IMPORT)) automationOverlay = AutomationInboxOverlay.Statement(rows)
                            else snackbar.showSnackbar("Statement import is off")
                        } else if (receiptPlatform.supported || enabled(FeatureFlag.STATEMENT_IMPORT)) {
                            val captured = withContext(storageDispatcher) {
                                rows.mapNotNull { row ->
                                    store.automation.ingestWithAi(AutomationSource.OCR_SHARE,
                                        ProgrammableTransactionPayload(rawText = row.text, transactionDate = row.date?.toString(),
                                            source = if (launch.shared) "share_sheet" else "statement"),
                                        automationPlatform.localSlm, zone)
                                }.filter { it.status == StagingStatus.PENDING }
                            }
                            if (captured.isNotEmpty()) {
                                open(Page.AutomationInbox)
                                if (launch.shared) captured.singleOrNull()?.let(::reviewStaging)
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        snackbar.showSnackbar("Couldn’t read this receipt or statement")
                    } finally {
                        launch.bytes.fill(0)
                    }
                }
            }
            is AppLaunchEvent.ImageUnavailable -> showEntry(EntryRequest(imageUnavailable = true))
            is AppLaunchEvent.Receipt -> {
                transactionEntry.loadReceipt(scope, launch) {
                    try {
                        val normalized = try {
                            receiptPlatform.prepareImage(launch.bytes)
                        } finally {
                            launch.bytes.fill(0)
                        }
                        try {
                            val bitmap = withContext(storageDispatcher) { normalized.decodeToImageBitmap() }
                            val lines = receiptPlatform.engine.recognizeText(normalized).getOrElse {
                                if (it is CancellationException) throw it
                                emptyList()
                            }
                            val deterministic = withContext(storageDispatcher) {
                                ReceiptParserEngine.parse(lines, screen.snapshot.accounts, screen.snapshot.categories,
                                    screen.snapshot.ledger, screen.zone).let { receipt ->
                                    val remembered = receipt.externalAccountKey?.let(store::lookupReceiptRecipient)
                                    if (remembered == null) receipt else receipt.copy(
                                        title = remembered.last_title, rememberedCategoryId = remembered.last_category_id,
                                    )
                                }
                            }
                            val parsed = if (launch.shared && automationPlatform.localSlm.isSupported) {
                                val directory = withContext(storageDispatcher) { store.automation.snapshot().directory }
                                supplementReceipt(deterministic, lines, directory, automationPlatform.localSlm)
                            } else deterministic
                            val staged = if (launch.shared && parsed.amount != null) withContext(storageDispatcher) {
                                store.automation.ingest(AutomationSource.OCR_SHARE,
                                    ProgrammableTransactionPayload(rawText = lines.joinToString("\n") { it.text }.take(1000),
                                        source = "share_sheet"), zone = zone, receipt = parsed)
                            } else null
                            if (staged?.status == StagingStatus.DISMISSED) {
                                snackbar.showSnackbar("This transaction was already captured")
                            } else {
                                if (staged != null) open(Page.AutomationInbox)
                                showEntry(EntryRequest(receipt = ReceiptReview(bitmap, parsed), prefill = staged?.ledgerDetails(),
                                    stagingId = staged?.id))
                            }
                        } finally {
                            normalized.fill(0)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        showEntry(EntryRequest(imageUnavailable = true))
                    }
                }
            }
        }
    }

    val destination by reminders.destination.collectAsState()
    LaunchedEffect(data, destination, saving, settingsBusy, pending) {
        val target = destination ?: return@LaunchedEffect
        if (data != null && !saving && !settingsBusy && pending == null) {
            resetForLaunch()
            if (target.briefing) {
                select(MainTab.MORE)
                open(if (enabled(FeatureFlag.INTELLIGENCE)) Page.Intelligence else Page.Timeline)
            } else if (target.recurringId != null) {
                select(MainTab.MORE)
                open(Page.Recurring)
                data.openRecurring.firstOrNull { it.occurrence.id == target.recurringId }?.let { item ->
                    if (item.series.installment == null) recurringOccurrence = OccurrenceRequest(item.occurrence.id)
                    else installmentPayment = item.series.id to false
                }
            } else if (target.assetId != null) {
                select(MainTab.MORE)
                openAsset(AssetGroup.INVESTMENT, target.assetId)
            } else if (target.accountId == null) showEntry(EntryRequest())
            else data.accounts[target.accountId]?.let { wallet ->
                if (wallet.details.group == AccountGroup.CREDIT_CARD) open(Page.CreditWallets(wallet.id))
                else open(Page.Wallet(wallet.id))
            }
            reminders.consumeDestination()
        }
    }

    fun pay(wallet: Long, amount: Long) {
        if (saving || settingsBusy) return
        error = null
        billPayment = BillPaymentRequest(wallet, amount)
    }

    fun <T> changeWithResult(message: String, operation: () -> T, done: (T) -> Unit) {
        if (saving || settingsBusy) return
        saving = true
        error = null
        scope.launch {
            try {
                val result = withContext(storageDispatcher) { operation() }
                saving = false
                done(result)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: DraftNotPendingException) {
                error = "This draft changed. Close the editor and check the Draft Inbox."
            } catch (_: Exception) {
                error = message
            } finally {
                saving = false
            }
        }
    }

    fun change(message: String, operation: () -> Unit, done: () -> Unit = {}) =
        changeWithResult(message, operation) { done() }

    fun closeAutomationOverlay() {
        if (automationOverlay is AutomationInboxOverlay.Statement) error = null
        automationOverlay = null
    }

    fun importStatement(wallet: Long, rows: List<StatementRow>) {
        if (!enabled(FeatureFlag.STATEMENT_IMPORT)) return
        changeWithResult("Couldn’t import the statement", { store.automation.importStatement(wallet, rows, zone) }) {
            closeAutomationOverlay()
            if (it.imported > 0) openAutomationInbox()
            scope.launch { snackbar.showSnackbar("${it.imported} imported · ${it.skipped} skipped · ${it.ambiguous} unclear") }
        }
    }

    fun captureVoice(transcript: String) {
        if (!enabled(FeatureFlag.VOICE)) return
        if (voiceTranscript != null) return
        voiceTranscript = transcript
        scope.launch {
            try {
                val drafts = withContext(storageDispatcher) { store.automation.voice(transcript, zone, automationPlatform.localSlm) }
                closeAutomationOverlay()
                val pendingDrafts = drafts.filter { it.status == StagingStatus.PENDING }
                when {
                    pendingDrafts.size == 1 -> reviewStaging(pendingDrafts.single())
                    pendingDrafts.size > 1 -> open(Page.AutomationInbox)
                    drafts.any { it.status == StagingStatus.AUTO_POSTED } -> snackbar.showSnackbar("Transaction posted")
                    else -> snackbar.showSnackbar("No new draft")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                closeAutomationOverlay()
                snackbar.showSnackbar("Couldn’t capture voice entry")
            } finally {
                voiceTranscript = null
            }
        }
    }

    fun publishRecurring(posted: List<RecurringPosted>) {
        if (posted.isEmpty()) return
        posted.forEach { reminders.notifyRecurring(it.notification(Clock.System.now(), masked)) }
        scope.launch {
            for (record in posted) {
                val signed = if (record.type == TransactionType.EXPENSE) -record.amount else record.amount
                val amount = if (masked) "Rp •••••••" else signed.formatIdr()
                val action = snackbar.showSnackbar("Auto-recorded: ${record.title} $amount", actionLabel = "Undo",
                    duration = SnackbarDuration.Long)
                if (action == SnackbarResult.ActionPerformed) {
                    change("Couldn't undo the recurring entry.", { store.recurring.undo(record.occurrenceId, zone) })
                }
            }
        }
    }

    fun scanRecurring() {
        changeWithResult("Couldn't scan transaction history.", { store.recurring.refresh(zone) }) {
            publishRecurring(it.posted)
            scope.launch {
                val message = when (it.suggestions) {
                    0 -> "No new patterns found"
                    1 -> "1 new pattern found"
                    else -> "${it.suggestions} new patterns found"
                }
                snackbar.showSnackbar(message)
            }
        }
    }

    val recurringEnabled = enabled(FeatureFlag.RECURRING)
    LaunchedEffect(store, today, recurringRefresh, recurringEnabled) {
        if (!recurringEnabled) return@LaunchedEffect
        try {
            val refreshed = withContext(storageDispatcher) {
                store.recurring.refresh(zone, scan = store.featureFlags.isEnabled(FeatureFlag.RECURRING))
            }
            publishRecurring(refreshed.posted)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            snackbar.showSnackbar("Couldn't refresh recurring transactions.")
        }
    }

    LaunchedEffect(data, recurringOccurrence, saving) {
        val id = recurringOccurrence?.id ?: return@LaunchedEffect
        if (data != null && !saving && data.openRecurring.none { it.occurrence.id == id }) recurringOccurrence = null
    }

    fun showOccurrence(item: RecurringItem) {
        error = null
        if (item.series.installment == null) recurringOccurrence = OccurrenceRequest(item.occurrence.id)
        else installmentPayment = item.series.id to false
    }

    fun skipOccurrence(item: RecurringItem) {
        if (item.series.installment != null) return
        change("Couldn't skip this occurrence.", { store.recurring.skip(item.occurrence.id, zone) }) {
            recurringOccurrence = null
            recurringRefresh++
        }
    }

    fun openRuleFromTransaction(details: TransactionDetails, applyScope: RuleApplyScope = RuleApplyScope.UNCATEGORIZED) {
        if (!enabled(FeatureFlag.AUTO_CATEGORIZE)) return
        transactionEntry.close()
        error = null
        ruleEditor = ruleRequestFromTransaction(details, applyScope)
    }

    fun offerRuleForSimilar(previous: LedgerEntry?, updated: TransactionDetails) {
        if (!enabled(FeatureFlag.AUTO_CATEGORIZE) || previous == null || previous.details.categoryId == updated.categoryId) return
        val category = data?.categories?.get(updated.categoryId)?.takeUnless { it.isSystem } ?: return
        scope.launch {
            val count = withContext(storageDispatcher) { store.categorization.countSimilar(updated, previous.id) }
            if (count >= 2) {
                val result = snackbar.showSnackbar(
                    "Apply '${category.name.categoryDisplayName()}' to $count similar transactions & save as rule?",
                    actionLabel = "Review rule", duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) openRuleFromTransaction(updated, RuleApplyScope.ALL)
            }
        }
    }

    fun commitWithMilestone(creditWallet: Long?, newIncome: Boolean, commit: () -> Unit): Boolean = withDatabaseLock {
        val before = creditWallet?.let { id ->
            store.listAccounts().firstOrNull { it.id == id && it.details.group == AccountGroup.CREDIT_CARD }?.balance
        }
        commit()
        val after = if (before != null && before < 0L)
            store.listAccounts().firstOrNull { it.id == creditWallet }?.balance else null
        newIncome || clearedCreditBalance(before, after)
    }

    fun confirmOccurrence(item: RecurringItem) {
        val (series, occurrence) = item
        if (series.installment != null) {
            showOccurrence(item)
            return
        }
        val payment = TransactionDetails(series.type, occurrence.expected, series.walletId, series.destinationId,
            series.categoryId, series.notes ?: series.title, today.atStartOfDayIn(zone), rawMerchant = series.matchedRawName)
        changeWithResult("Couldn't confirm this occurrence.", {
            commitWithMilestone(payment.toAccountId, payment.type == TransactionType.INCOME) {
                store.recurring.resolve(occurrence.id, zone, occurrence.expected, RecurringAmountScope.ONLY_THIS, payment)
            }
        }) { milestone ->
            if (milestone) celebrate()
            recurringRefresh++
        }
    }

    fun closeDeletion() {
        deletion = null
        error = null
    }

    BackHandler(
        enabled = settingsBusy || (entry == null && billPayment == null && selectedDebt == null && adjustWallet == null && deletion == null &&
            !choosingBudgetType && ruleEditor == null && assetSheet == null && !customizingHome &&
            recurringEditor == null && recurringOccurrence == null && (page != null || tab != MainTab.HOME)),
    ) { back() }

    fun deleteBudget(id: Long) {
        error = null
        deletion = MasterDataDeletion.Budget(id)
    }

    BackHandler(enabled = customizingHome) {
        customizingHome = false
        error = null
    }
    fun destinationEnabled(destination: WorkspaceDestination) = when (destination) {
        WorkspaceDestination.BUDGETS -> enabled(FeatureFlag.BUDGETS)
        WorkspaceDestination.RECURRING -> enabled(FeatureFlag.RECURRING)
        WorkspaceDestination.ASSETS -> enabled(FeatureFlag.SAVINGS) || enabled(FeatureFlag.INVESTMENTS)
        WorkspaceDestination.DEBTS -> enabled(FeatureFlag.DEBT)
        WorkspaceDestination.REPORTS -> enabled(FeatureFlag.REPORTS)
        WorkspaceDestination.TEMPLATES -> enabled(FeatureFlag.TEMPLATES)
        WorkspaceDestination.RULES -> enabled(FeatureFlag.AUTO_CATEGORIZE)
        else -> true
    }

    fun navigate(destination: WorkspaceDestination) {
        if (!destinationEnabled(destination)) return
        select(when (destination) {
            WorkspaceDestination.DASHBOARD -> MainTab.HOME
            WorkspaceDestination.TRANSACTIONS -> MainTab.TRANSACTIONS
            WorkspaceDestination.REPORTS -> MainTab.REPORTS
            else -> MainTab.MORE
        })
        when (destination) {
            WorkspaceDestination.WALLETS -> open(Page.Wallets)
            WorkspaceDestination.BUDGETS -> open(Page.Budgets)
            WorkspaceDestination.RECURRING -> open(Page.Recurring)
            WorkspaceDestination.ASSETS -> open(Page.AssetOverview)
            WorkspaceDestination.DEBTS -> open(Page.Debts())
            WorkspaceDestination.RULES -> open(Page.CategoryRules)
            WorkspaceDestination.CATEGORIES -> open(Page.Categories)
            WorkspaceDestination.TEMPLATES -> open(Page.Templates)
            else -> Unit
        }
    }

    val exportBackup = rememberFileExporter { outcome ->
        settingsBusy = false
        when (outcome) {
            ExportResult.SAVED -> scope.launch { snackbar.showSnackbar("Database backup saved") }
            ExportResult.FAILED -> scope.launch { snackbar.showSnackbar("Couldn't save the backup") }
            ExportResult.CANCELLED -> Unit
        }
    }
    val portability = remember(store) { SQLitePortabilityService(store) }
    fun backup() {
        settingsBusy = true
        val date = today.toString().replace("-", "")
        exportBackup(FileExport("budgetbuddy_backup_$date.db", ExportFormat.SQLITE, portability::exportDatabaseFile))
    }

    val activeEditor = page?.takeIf { wide && it.isEditor() }
    val workspace = remember { WorkspaceKeyboard() }
    val modals = remember { WorkspaceModals() }
    val mascotSpeech = remember { MascotSpeech() }
    val dispatcher = remember { KeyboardShortcutDispatcher() }
    val editable = LocalReceiptTextInputFocus.current
    val workspaceFocus = remember { FocusRequester() }
    val available = data != null && !saving && !settingsBusy
    fun openPalette() {
        if (available) paletteOpen = true
    }
    fun togglePalette(): Boolean {
        if (!available) return false
        paletteOpen = !paletteOpen
        return true
    }
    fun performShortcut(action: KeyboardAction?, fromModal: Boolean = false): Boolean {
        return when {
            action == null -> false
            action == KeyboardAction.COMMAND_PALETTE -> togglePalette()
            action == KeyboardAction.ESCAPE && paletteOpen -> {
                paletteOpen = false
                true
            }
            action == KeyboardAction.ESCAPE && !fromModal && modals.isOpen -> modals.dismissTop()
            !wide || fromModal || modalIsOpen || modals.isOpen || !available -> false
            action == KeyboardAction.VOICE_ENTRY -> {
                automationOverlay = AutomationInboxOverlay.Voice
                true
            }
            action == KeyboardAction.NEW_TRANSACTION -> {
                if (workspace.handler?.invoke(action) != true) showEntry(EntryRequest())
                true
            }
            else -> workspace.handler?.invoke(action) == true
        }
    }
    fun handleShortcut(event: KeyEvent, fromModal: Boolean = false): Boolean {
        dispatcher.isTextInputFocused = editable?.hasFocus == true
        return performShortcut(dispatcher.resolve(event, modalOpen = fromModal || modalIsOpen || modals.isOpen), fromModal)
    }
    val platformKeys = LocalWorkspaceKeyListener.current
    val dispatchPlatformKey by rememberUpdatedState<(Key, Boolean, Boolean, Boolean, Boolean) -> Boolean>(
        { key, command, alt, shift, isEditable ->
            dispatcher.isTextInputFocused = isEditable || editable?.hasFocus == true
            performShortcut(dispatcher.resolve(key, command, alt, shift, modalOpen = modalIsOpen || modals.isOpen))
        },
    )
    DisposableEffect(platformKeys) {
        val detach = platformKeys?.register { key, command, alt, shift, isEditable ->
            dispatchPlatformKey(key, command, alt, shift, isEditable)
        }
        onDispose { detach?.invoke() }
    }

    LaunchedEffect(size, modalIsOpen, page, tab) {
        if (!modalIsOpen) workspaceFocus.requestFocus()
    }

    val editPage: @Composable ColumnScope.(Page) -> Unit = { target ->
        if (data != null) when (target) {
            is Page.EditWallet -> {
                val account = data.accounts[target.id]
                WalletForm(
                    account,
                    data.snapshot.accounts.filter { it.id != target.id }.map { it.details.name },
                    activeAccounts = data.activeAccounts,
                    checkLinks = { withContext(storageDispatcher) { store.accountDeletion.hasLinks(checkNotNull(account).id) } },
                    saving = saving,
                    saveError = error,
                    onClose = ::back,
                    creditDefault = target.creditDefault,
                    onSave = { wallet ->
                        change("Couldn't save the wallet. Check the details and try again.", {
                            if (account == null) store.createAccount(wallet)
                            else store.editAccount(account.id, wallet.details)
                        }, done = ::back)
                    },
                    onDelete = { resolution, targetId ->
                        if (account != null) change("Couldn't update this account.", { store.removeAccount(account.id, resolution, targetId) }) {
                            while (pages.lastOrNull() is Page.EditWallet || pages.lastOrNull() is Page.Wallet) {
                                pages.removeAt(pages.lastIndex)
                            }
                        }
                    },
                )
            }
            is Page.EditCategory -> {
                val category = data.categories[target.id]
                CategoryForm(
                    data, category, categoryType, saving, error.takeIf { deletion == null }, ::back,
                    onSave = { name, type, color, icon ->
                        change("Couldn't save the category. Check the name and type.", {
                            if (category == null) store.createCategory(name, type, color.key, icon)
                            else store.editCategory(category.id, name, type, color.key, icon)
                        }) {
                            categoryType = type
                            back()
                        }
                    },
                    onDelete = {
                        if (category != null) {
                            error = null
                            deletion = MasterDataDeletion.Category(category.id)
                        }
                    },
                )
            }
            is Page.EditTemplate -> {
                val template = data.snapshot.templates.firstOrNull { it.id == target.id }
                TemplateForm(
                    data, template, saving, error.takeIf { deletion == null }, ::back,
                    onSave = { details ->
                        change("Couldn't save the template. Check the details and try again.", {
                            store.saveTemplate(details, template?.id)
                        }, done = ::back)
                    },
                    onDelete = {
                        if (template != null) {
                            error = null
                            deletion = MasterDataDeletion.Template(template.id)
                        }
                    },
                )
            }
            is Page.NewBudget -> NewBudgetForm(data = data, type = target.type, paydayRule = settings.paydayRule,
                saving = saving, error = error, onBack = ::back, initialCategoryId = target.categoryId, initialBudget = target.initial,
                onSave = { budget ->
                    change("Couldn't create the budget. Check the limit, dates, and category availability.", {
                        store.createBudget(budget)
                    }) {
                        budgetType = target.type
                        target.onSaved?.invoke()
                        back()
                    }
                },
            )
            is Page.EditBudget -> data.budgets.firstOrNull { it.stored.id == target.id }?.let { summary ->
                EditBudgetForm(summary, data.today, saving, error.takeIf { deletion == null }, ::back,
                    onSave = { terms ->
                        change("Couldn't save the budget.", { store.editBudgetTerms(target.id, terms, data.today) }, done = ::back)
                    },
                    onDelete = { deleteBudget(target.id) },
                )
            }
            else -> Unit
        }
    }

    val cloudAvailable = LocalSyncEngine.current != null
    val cloudLabel = rememberCloudStatus().second.takeIf { cloudAvailable }
    val settingsPane: @Composable (FinanceScreenData, Page.Settings) -> Unit = { screen, route ->
        if (route.section == SettingsSection.FEATURES) {
            OptionalFeaturesScreen(store, screen.snapshot.assetBook.preferences, null, ::back,
                { message -> scope.launch { snackbar.showSnackbar(message) } }, reminders::requestPermission,
                showHeader = false)
        } else if (route.section == SettingsSection.AUTOMATION) {
            automationState?.let { AutomationSettingsPane(it, store.automation, ::openAutomationInbox, ::openAssistant, featureChoices) }
        } else SettingsPane(route.section, screen, settings, store,
            historyFilters.copy(
                wallet = historyFilters.wallet?.takeIf { it in screen.accounts },
                category = historyFilters.category?.takeIf { screen.categories[it]?.isHidden == false },
            ).toQuery(screen.zone),
            onAlerts = { open(Page.CreditWallets()) },
            onOptionalFeatures = { open(Page.OptionalFeatures()) },
            reminders = reminders,
            onBusy = { settingsBusy = it },
            onCustomizeHome = { error = null; customizingHome = true },
            initialExport = route.export,
            onDatabaseReplaced = {
                scope.launch { withContext(storageDispatcher) { store.automation.loadKey() } }
                goldRefreshResults = emptyMap()
                goldRetryLimited = emptySet()
                historyFilters = HistoryFilters()
                reportSelection = ReportsSelection()
                masked = store.settings.value.defaultPrivacyMask
                budgetType = BudgetType.REPEATED
                recurringRefresh++
                select(MainTab.HOME)
            },
        )
    }

    fun selectSettings(section: SettingsSection) {
        if (saving || settingsBusy) return
        val route = Page.Settings(section)
        if (wide && pages.lastOrNull() is Page.Settings) pages[pages.lastIndex] = route
        else open(route)
    }

    CompositionLocalProvider(
        LocalWorkspaceKeyboard provides workspace.takeIf { wide },
        LocalWorkspaceModals provides modals,
        LocalMascotSpeech provides mascotSpeech,
        LocalModalShortcutHandler provides { handleShortcut(it, fromModal = true) },
    ) {
        val dashboardBackground = if (customizingHome) {
            Modifier.focusProperties { canFocus = false }
        } else Modifier
        BoxWithConstraints(Modifier.fillMaxSize().imePadding().onPreviewKeyEvent { handleShortcut(it) }
            .focusRequester(workspaceFocus).then(dashboardBackground).focusable()) {
            val destinationPage = if (activeEditor == null) page else pages.getOrNull(pages.lastIndex - 1)
            val currentDestination = workspaceDestination(pages.firstOrNull(), tab)
            Row(Modifier.fillMaxSize()) {
                if (wide) WorkspaceNavigation(size, currentDestination, available, data?.cycle?.displayLabel(),
                    (data?.snapshot?.recurringSeries?.count { it.status == RecurringStatus.SUGGESTED } ?: 0) +
                        (data?.openRecurring?.count { it.occurrence.date <= today } ?: 0),
                    ::navigate, { showEntry(EntryRequest()) }, ::openPalette,
                    hasContextualAdd = destinationPage.hasInspector(),
                    destinations = WorkspaceDestination.entries.filter(::destinationEnabled),
                    onTheme = {
                        val theme = if (colors.isDark) ThemePreference.LIGHT else ThemePreference.DARK
                        change("Couldn't change the theme.", { store.saveTheme(theme) })
                    },
                )
                Column(Modifier.weight(1f).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    val page = destinationPage
                    val editing = page.isEditor()
                    val contentWidth = when {
                        !wide -> 520.dp
                        currentDestination == WorkspaceDestination.SETTINGS || currentDestination == WorkspaceDestination.RULES -> 960.dp
                        else -> 1360.dp
                    }
                    key(tab, page) {
                        val hasInspector = wide && page.hasInspector()
                        val wideSettings = wide && (page is Page.Settings || page == null && tab == MainTab.MORE)
                        val fixedContent = editing || page == Page.CategoryRules || hasInspector || wideSettings ||
                            (page == null && (tab == MainTab.TRANSACTIONS || tab == MainTab.REPORTS))
                        val scroll = when {
                            fixedContent -> Modifier
                            page == null && tab == MainTab.HOME -> Modifier.verticalScroll(homeScroll)
                            page == null && tab == MainTab.MORE -> Modifier.verticalScroll(moreScroll)
                            else -> Modifier.verticalScroll(rememberScrollState())
                        }
                        Column(
                            Modifier.weight(1f).widthIn(max = contentWidth).fillMaxWidth().then(scroll)
                                .padding(horizontal = AppSpacing.pageMargin, vertical = AppSpacing.lg),
                            verticalArrangement = Arrangement.spacedBy(if (page == null && tab == MainTab.HOME) 12.dp else AppSpacing.md),
                        ) {
                            if (data == null) {
                                ScreenHeader(tab.label)
                                if (result?.isFailure == true) SetupError("Couldn't load your data.")
                                else if (page == null && tab == MainTab.HOME) Text("Loading your ledger")
                            } else when (page) {
                                Page.Intelligence, Page.Timeline, Page.Merchants -> IntelligenceScreen(store, today, zone, masked,
                                    initialSection = when (page) {
                                        Page.Timeline -> app.financialgps.ui.intelligence.IntelligenceSection.TIMELINE
                                        Page.Merchants -> app.financialgps.ui.intelligence.IntelligenceSection.MERCHANTS
                                        else -> app.financialgps.ui.intelligence.IntelligenceSection.OVERVIEW
                                    },
                                    canNotify = reminders.supportsBriefing,
                                    onRequestPermission = reminders::requestPermission,
                                    onBack = ::back, onMask = { masked = !masked },
                                    onAction = { action ->
                                        when (action) {
                                            IntelligenceAction.NEW_TRANSACTION -> showEntry(EntryRequest())
                                            IntelligenceAction.DRAFTS -> openAutomationInbox()
                                            IntelligenceAction.BUDGETS -> open(Page.Budgets)
                                            IntelligenceAction.RECURRING -> open(Page.Recurring)
                                        }
                                    }, onTransaction = ::openEntry, data = data,
                                    onMerchantEntry = { alias -> showEntry(EntryRequest(merchant = alias)) })
                                Page.AutomationInbox -> {
                                    ScreenHeader("Draft Inbox", ::back) {
                                        TextButton({ masked = !masked }) {
                                            Text(if (masked) "Show amounts" else "Hide amounts")
                                        }
                                    }
                                    error?.let { SetupError(it) }
                                    automationState?.let { state ->
                                        StagingInboxScreen(state, saving, masked, zone = zone,
                                            onSettings = { open(Page.Settings(SettingsSection.AUTOMATION)) },
                                            onConfirm = { draft -> changeWithResult("Couldn’t confirm the draft. Check its details and try again.", {
                                                store.automation.confirm(draft.id, zone)
                                            }) { posted ->
                                                if (posted) entrySaveFeedback = EntrySaveFeedback(store.revision.value)
                                                else scope.launch { snackbar.showSnackbar("Check the current draft in the Inbox") }
                                            } },
                                            onEdit = ::reviewStaging,
                                            onDismiss = { draft -> change("Couldn’t dismiss the draft", { store.automation.dismiss(draft.id) }) },
                                            onUpdate = { draft -> change("Couldn’t update the draft", { store.automation.edit(draft) }) },
                                        )
                                    }
                                }
                                is Page.Settings -> if (wide) {
                                    SettingsWorkspace(moreHubUiState(data, settings, masked, cloudLabel), page.section, available, ::selectSettings, ::back) {
                                        settingsPane(data, page)
                                    }
                                } else {
                                    ScreenHeader(page.section.title, ::back)
                                    settingsPane(data, page)
                                }
                                is Page.OptionalFeatures -> OptionalFeaturesScreen(store, data.snapshot.assetBook.preferences,
                                    page.highlight, ::back, { message -> scope.launch { snackbar.showSnackbar(message) } },
                                    reminders::requestPermission)
                                Page.AssetOverview, is Page.Assets -> if (wide &&
                                    !(page is Page.Assets && page.id != null &&
                                        !enabled(if (page.group == AssetGroup.SAVINGS) FeatureFlag.SAVINGS else FeatureFlag.INVESTMENTS))) {
                                    val route = page as? Page.Assets
                                    PortfolioWorkspace(data, route?.group, route?.id, masked, saving,
                                        error.takeUnless { modalIsOpen }, refreshingGold, goldRefreshResults, goldRetryLimited, ::back,
                                        PortfolioActions(
                                            create = { assetSheet = AssetSheet.Editor(it); error = null },
                                            edit = { assetSheet = AssetSheet.Editor(it.details.type, it.id); error = null },
                                            setBalance = { assetSheet = AssetSheet.Balance(it.id); error = null },
                                            savePrice = { asset, price ->
                                                change("Couldn't update the buyback price.", {
                                                    store.assetRepository.edit(asset.id, asset.details.copy(manualPrice = price))
                                                })
                                            },
                                            move = { asset, action -> assetSheet = AssetSheet.Operation(asset.id, action); error = null },
                                            refresh = ::refreshGold,
                                        ))
                                } else {
                                    if (page == Page.AssetOverview) {
                                        ScreenHeader("Savings & Investments", ::back)
                                        if (data.snapshot.assetBook.visible.isEmpty()) {
                                            MascotEmptyState(MascotEmptyContext.SAVINGS_AND_INVESTMENTS, enabled = !saving,
                                                onAction = { assetSheet = AssetSheet.Editor(AssetType.SAVINGS_POCKET) })
                                        }
                                        FinanceCard(Modifier.fillMaxWidth()) {
                                            SecondaryAction("Savings", { openAsset(AssetGroup.SAVINGS) }, Modifier.fillMaxWidth(), icon = Res.drawable.ph_piggy_bank)
                                    if (data.snapshot.assetBook.investmentsEnabled) {
                                                SecondaryAction("Investments", { openAsset(AssetGroup.INVESTMENT) }, Modifier.fillMaxWidth(), icon = Res.drawable.ph_trend_up)
                                            }
                                        }
                                    } else if (page is Page.Assets) AssetsScreen(
                                        data.snapshot.assetBook, page.group, page.id, data.today, masked, refreshingGold, goldRefreshResults, goldRetryLimited,
                                        ::back, { assetSheet = AssetSheet.Editor(it); error = null },
                                        { openAsset(it.group, it.id) },
                                        { assetSheet = AssetSheet.Editor(it.details.type, it.id); error = null },
                                        { asset, action -> assetSheet = AssetSheet.Operation(asset.id, action); error = null },
                                        ::refreshGold,
                                    )
                                }
                                Page.CategoryRules -> {
                                    CategoryRulesScreen(data, saving, ::back,
                                        onOpenEditor = {
                                            error = null
                                            ruleEditor = it
                                        },
                                        onToggle = { rule, enabled ->
                                            change("Couldn't update the rule.", { store.categorization.setEnabled(rule.id, enabled) })
                                        },
                                        onMove = { rule, offset ->
                                            change("Couldn't reorder the rules.", { store.categorization.moveRule(rule.id, offset) })
                                        },
                                        matchCounts = store.categorization::previewCounts,
                                        onScanHistory = {
                                            changeWithResult("Couldn't scan past transactions.", store.categorization::backfillLearnedRulesFromHistory) { count ->
                                                scope.launch { snackbar.showSnackbar(when (count) {
                                                    0 -> "No new learned rules"
                                                    1 -> "Learned 1 rule from past transactions"
                                                    else -> "Learned $count rules from past transactions"
                                                }) }
                                            }
                                        },
                                        onForget = { rule ->
                                            changeWithResult("Couldn't forget the rule.", { store.categorization.forget(rule.normalizedKeyword) }) { forgotten ->
                                                if (forgotten != null) scope.launch {
                                                    val action = snackbar.showSnackbar("Rule forgotten", actionLabel = "Undo", duration = SnackbarDuration.Long)
                                                    if (action == SnackbarResult.ActionPerformed) {
                                                        change("Couldn't restore the rule.", { store.categorization.undoForget(forgotten) })
                                                    }
                                                }
                                            }
                                        },
                                    )
                                    if (ruleEditor == null) error?.let { SetupError(it) }
                                }
                                Page.Wallets, is Page.CreditWallets, is Page.Wallet -> {
                                    val focusCredit = page is Page.CreditWallets
                                    val initialId = (page as? Page.Wallet)?.id ?: (page as? Page.CreditWallets)?.accountId
                                    val addWallet = { open(Page.EditWallet(null, creditDefault = focusCredit)) }
                                    val addCredit = { open(Page.EditWallet(null, creditDefault = true)) }
                                    val orderWallets: (List<Long>) -> Unit = { ids ->
                                        change("Couldn't save the wallet order.", { store.reorderAccounts(ids) })
                                    }
                                    val actions = WalletActions(
                                        edit = { open(Page.EditWallet(it)) },
                                        transfer = { showEntry(EntryRequest(TransactionType.TRANSFER, source = it.id)) },
                                        pay = { account, amount -> pay(account.id, amount) },
                                        adjust = { account -> error = null; adjustWallet = account.id },
                                        installment = { series -> error = null; installmentPayment = series.id to false },
                                        unarchive = { id -> change("Couldn't restore the account.", { store.unarchiveAccount(id) }) },
                                        onAddTransaction = { showEntry(EntryRequest(source = it)) },
                                        onFavorite = { id, value -> change("Couldn't save favorite.", { store.setWalletFavorite(id, value) }) },
                                        onSpendingEligibility = { id, value ->
                                            change("Couldn't save spending wallet.", { store.setWalletSpendingEligibility(id, value) })
                                        },
                                        onDefaultWallet = { id ->
                                            change("Couldn't save default wallet.", { store.setDefaultTransactionWallet(id) })
                                        },
                                        onCardScan = openCardScan,
                                        cardReviewStore = store.takeIf { enabled(FeatureFlag.SMART_CARD_REVIEW) },
                                        onCopyResult = { copied ->
                                            scope.launch {
                                                snackbar.currentSnackbarData?.dismiss()
                                                snackbar.showSnackbar(if (copied) "Account details copied" else "Couldn't copy account details")
                                            }
                                        },
                                    )
                                    if (wide) {
                                        error?.takeUnless { modalIsOpen }?.let { SetupError(it) }
                                        WalletWorkspace(data, initialId, focusCredit, masked, saving, ::back,
                                            addWallet, addCredit, orderWallets, { open(Page.Debts()) }, actions, ::openEntry)
                                    } else if (page is Page.Wallet) {
                                        WalletDetail(data, page.id, ::back, { actions.edit(it.id) }, actions.transfer, actions.pay,
                                            actions.adjust, ::openEntry, masked = masked, onInstallment = actions.installment, actions = actions, busy = saving)
                                    } else {
                                        WalletsScreen(data, focusCredit, initialId, masked, saving, ::back, addWallet, addCredit,
                                            { open(Page.Wallet(it)) }, orderWallets, { open(Page.Debts()) }, actions)
                                    }
                                }
                                is Page.Debts -> {
                                    val record: (String) -> Unit = { error = null; selectedDebt = it }
                                    if (wide) DebtWorkspace(data, page.person, masked, saving, ::back,
                                        { showEntry(EntryRequest(startInDebt = true)) }, record)
                                    else DebtHub(data, page.person, ::back, { open(Page.Debts(it)) }, record) { showEntry(EntryRequest(startInDebt = true)) }
                                }
                                Page.Recurring, is Page.RecurringDetail -> {
                                    val addSeries = {
                                        error = null
                                        if (recurringView == RecurringView.INSTALLMENTS) installmentEditor = RecurringEditRequest()
                                        else recurringEditor = RecurringEditRequest()
                                    }
                                    val controls: @Composable () -> Unit = {
                                        SegmentedPillRow(RecurringView.entries, recurringView, { recurringView = it },
                                            RecurringView::label, groupLabel = "Recurring plans")
                                    }
                                    val installments = data.snapshot.recurringSeries.filter { it.installment != null }
                                    val installmentContent: (@Composable () -> Unit)? =
                                        if (recurringView == RecurringView.REGULAR || (installments.isEmpty() && recurringView == RecurringView.ALL)) null
                                        else {{
                                            if (installments.isEmpty()) SingleLineText("No installment plans", style = LocalAppTypography.current.bodyMd)
                                            InstallmentList(installments, masked, saving,
                                                onPayment = { series, early -> error = null; installmentPayment = series.id to early },
                                                onEdit = { error = null; installmentEditor = RecurringEditRequest(seriesId = it.id) },
                                                onDelete = { installmentDeletion = it })
                                        }}
                                    val editSeries: (RecurringSeries) -> Unit = {
                                        error = null
                                        recurringEditor = RecurringEditRequest(seriesId = it.id)
                                    }
                                    val changeStatus: (RecurringSeries, RecurringStatus) -> Unit = { series, status ->
                                        change("Couldn't update the recurring transaction.", { store.recurring.changeStatus(series.id, status, zone) }) {
                                            recurringRefresh++
                                        }
                                    }
                                    val clean = {
                                        changeWithResult("Couldn't clean up stale series.", { store.recurring.cleanStale(today) }) {
                                            scope.launch { snackbar.showSnackbar(if (it == 0) "No stale series found" else "$it moved to Inactive") }
                                        }
                                    }
                                    val undo: (String) -> Unit = { id ->
                                        change("Couldn't undo the recurring entry.", { store.recurring.undo(id, zone) })
                                    }
                                    if (wide) {
                                        RecurringWorkspace(data, (page as? Page.RecurringDetail)?.id, masked, saving,
                                            error.takeUnless { modalIsOpen }, ::back, addSeries, editSeries, changeStatus,
                                            onDelete = { id -> change("Couldn't delete the recurring series.", { store.recurring.delete(id) }) },
                                            onScan = ::scanRecurring, onClean = clean, onOpen = ::showOccurrence, onUndo = undo,
                                            onConfirm = ::confirmOccurrence, onSkip = ::skipOccurrence,
                                            controls = controls, installmentContent = installmentContent, showRegular = recurringView != RecurringView.INSTALLMENTS)
                                    } else {
                                        RecurringScreen(data, masked, saving, ::back, addSeries, editSeries, changeStatus,
                                            ::scanRecurring, clean, ::showOccurrence, undo, controls, installmentContent, recurringView != RecurringView.INSTALLMENTS)
                                    }
                                }
                                Page.Categories -> if (wide) CategoryWorkspace(data, saving, ::back,
                                    onNew = { categoryType = it; open(Page.EditCategory(null)) },
                                    onOpen = { open(Page.Category(it)) }, onEdit = { open(Page.EditCategory(it)) },
                                    onOrder = { kind, ids ->
                                        change("Couldn't save the category order.", { store.reorderCategories(kind, ids) })
                                    })
                                else CategoriesScreen(
                                    data, categoryType, { categoryType = it }, ::back, { open(Page.EditCategory(null)) },
                                    { open(Page.Category(it)) },
                                    onOrder = { ids ->
                                        val type = categoryType
                                        change("Couldn't save the category order.", { store.reorderCategories(type, ids) })
                                    },
                                    enabled = !saving,
                                )
                                is Page.Category -> data.categories[page.id]?.let { category ->
                                    CategoryDetail(
                                        data, category, ::back, { open(Page.EditCategory(page.id)) },
                                        { open(Page.Budget(it)) }, ::openEntry,
                                        onAdd = { showEntry(EntryRequest(type = if (category.type == CategoryType.INCOME)
                                            TransactionType.INCOME else TransactionType.EXPENSE, category = category.id)) },
                                        masked = masked,
                                    )
                                }
                                Page.Templates -> if (wide) TemplateWorkspace(data, masked, saving, ::back,
                                    { open(Page.EditTemplate(null)) }, { showEntry(EntryRequest(template = it.details)) },
                                    { open(Page.EditTemplate(it)) },
                                    { ids -> change("Couldn't save the template order.", { store.reorderTemplates(ids) }) })
                                else TemplatesScreen(
                                    data, ::back, { open(Page.EditTemplate(null)) }, { open(Page.EditTemplate(it)) },
                                    onOrder = { ids -> change("Couldn't save the template order.", { store.reorderTemplates(ids) }) },
                                    enabled = !saving,
                                )
                                is Page.Budget -> BudgetDetail(
                                    data, page.id, ::back, { open(Page.EditBudget(page.id)) }, { deleteBudget(page.id) }, ::openEntry,
                                )
                                is Page.EventBudget -> data.addedBudgets.firstOrNull { it.budget.id == page.id }?.let { progress ->
                                    AddedBudgetDetail(progress, data, masked, saving, error.takeUnless { eventBudgetEditor != null },
                                        ::back, { error = null; eventBudgetEditor = EventBudgetEditorRequest(page.id) }, ::openEntry,
                                        onAssign = { ids, budget, done ->
                                            change("Couldn't update the linked expenses.", { store.assignAddedBudget(ids, budget, zone) }, done)
                                        },
                                        onDelete = { change("Couldn't delete this budget.", { store.deleteBudget(page.id.toLong()) }, ::back) },
                                    )
                                }
                                Page.Budgets -> if (wide) BudgetWorkspace(data, budgetType, { budgetType = it }, masked, saving,
                                    error.takeUnless { modalIsOpen }, ::back, { choosingBudgetType = true }, { open(Page.Budget(it)) },
                                    onSetLimit = { open(Page.NewBudget(BudgetType.REPEATED, it)) },
                                    onSaveLimit = { id, limit, done ->
                                        change("Couldn't update the current budget limit.", { store.setBudgetLimit(id, limit, data.today) }, done)
                                    },
                                    onCopy = { done ->
                                        changeWithResult("Couldn't copy last cycle's limits.", { store.copyPreviousBudgetCycle(data.cycle, data.today) }) { count ->
                                            done()
                                            scope.launch { snackbar.showSnackbar("Copied limits for $count budgets") }
                                        }
                                    }, onAddEvent = { eventBudgetEditor = EventBudgetEditorRequest() }, onEvent = { open(Page.EventBudget(it)) })
                                else BudgetsScreen(data, budgetType, { budgetType = it },
                                    { choosingBudgetType = true }, { open(Page.Budget(it)) }, ::back,
                                    onEdit = { open(Page.EditBudget(it)) }, masked = masked,
                                    onAddEvent = { eventBudgetEditor = EventBudgetEditorRequest() }, onEvent = { open(Page.EventBudget(it)) })
                                is Page.EditWallet, is Page.EditCategory, is Page.EditTemplate, is Page.NewBudget, is Page.EditBudget ->
                                    editPage(page)
                                null -> when (tab) {
                                    MainTab.HOME -> homeState.SaveableStateProvider("home") {
                                        HomeLanding(
                                            data = data,
                                            widgets = widgetConfigs,
                                            showSavingsRate = showHeroSavingsRate,
                                            hasSavedLayout = dashboardPreferences.hasSavedLayout,
                                            refreshing = snapshot?.first != revision || data.today != today ||
                                                data.paydayRule != settings.paydayRule || data.spendingMethod != settings.spendingMethod ||
                                                data.zone != zone,
                                            workspace = if (wide) HomeWorkspaceActions(
                                                newTransaction = { showEntry(EntryRequest()) },
                                                transfer = { showEntry(EntryRequest(TransactionType.TRANSFER)) },
                                                confirm = ::confirmOccurrence,
                                                skip = ::skipOccurrence,
                                                busy = !available,
                                            ) else null,
                                            masked = masked,
                                            onMaskedChange = { masked = it },
                                            onCustomize = { error = null; customizingHome = true },
                                            onAssistant = (::openAssistant).takeIf { enabled(FeatureFlag.ASSISTANT) },
                                            onScan = { showEntry(EntryRequest(openScanner = true)) }.takeIf { available && receiptPlatform.supported },
                                            simpleFinance = simpleFinance,
                                            syncStatus = cloudLabel?.takeUnless { it == "Not configured" }.takeIf { simpleFinance },
                                            onSpendingSettings = {
                                                open(Page.Settings(SettingsSection.CYCLE_AND_HOME))
                                            }.takeIf { enabled(FeatureFlag.SAFE_TO_SPEND) },
                                            onReports = { window: ReportWindow ->
                                                reportSelection = ReportsSelection(window = window)
                                                select(MainTab.REPORTS)
                                            }.takeIf { enabled(FeatureFlag.REPORTS) },
                                            onTemplate = { showEntry(EntryRequest(template = it)) },
                                            onTransactions = {
                                                historyFilters = HistoryFilters()
                                                select(MainTab.TRANSACTIONS)
                                            },
                                            onEntry = ::openEntry,
                                            actions = HomeWidgetActions(
                                                wallets = { open(Page.Wallets) },
                                                walletDetail = { open(Page.Wallet(it)) },
                                                pay = ::pay,
                                                upcoming = { item ->
                                                    when (item.kind) {
                                                        UpcomingKind.CREDIT -> item.walletId?.let { pay(it, item.amount) }
                                                        UpcomingKind.DEPOSIT -> openAsset(AssetGroup.INVESTMENT, item.id)
                                                        UpcomingKind.RECURRING -> data.openRecurring.firstOrNull { it.occurrence.id == item.id }?.let(::showOccurrence)
                                                        UpcomingKind.BORROW, UpcomingKind.LEND -> selectedDebt = item.id
                                                    }
                                                },
                                                savings = { openAsset(AssetGroup.SAVINGS) },
                                                newPocket = { assetSheet = AssetSheet.Editor(AssetType.SAVINGS_POCKET); error = null },
                                                topUpPocket = { assetSheet = AssetSheet.Operation(it, AssetAction.ADD); error = null },
                                                review = {
                                                    historyFilters = HistoryFilters(dates = data.cycle,
                                                        report = ReportLedgerFilter("Needs Category Review", categoryReview = true))
                                                    select(MainTab.TRANSACTIONS)
                                                },
                                                budgets = { open(Page.Budgets) },
                                                newBudget = {
                                                    open(Page.Budgets)
                                                    choosingBudgetType = true
                                                },
                                                budget = { open(Page.Budget(it)) },
                                                debts = { open(Page.Debts()) },
                                                settleDebt = { selectedDebt = it },
                                                automationInbox = ::openAutomationInbox,
                                            ),
                                            eveningReminder = settings.dailyReminder.takeIf { reminders.fallbackBanner },
                                            onLog = { showEntry(EntryRequest()) },
                                            dismissedReminders = dismissedReminders,
                                            returnDismissal = homeReturnDismissal,
                                        )
                                    }
                                    MainTab.TRANSACTIONS -> {
                                        AutomationBanner(data.snapshot.pendingStagingCount, ::openAutomationInbox)
                                        automationPlatform.importStatement?.takeIf { enabled(FeatureFlag.STATEMENT_IMPORT) }?.let { import ->
                                            TextButton(import, enabled = available) { Text("Import Receipt / Statement") }
                                        }
                                        val review: (Long) -> Unit = { id ->
                                            change("Couldn't mark the transaction reviewed.", { store.markCategoryReviewed(id) })
                                        }
                                        if (wide) TransactionsWorkspace(data, historyFilters, { historyFilters = it }, masked, saving,
                                            error.takeUnless { modalIsOpen }, LedgerWorkspaceActions(
                                                add = { showEntry(EntryRequest()) },
                                                edit = ::openEntry,
                                                change = { row, details, done ->
                                                    change("Couldn't update the transaction.", { store.editTransaction(row.id, details) }) {
                                                        done()
                                                        offerRuleForSimilar(row, details)
                                                    }
                                                },
                                                duplicate = { showEntry(EntryRequest(prefill = it.details)) },
                                                rule = { row -> openRuleFromTransaction(row.details) },
                                                recurring = { recurringEditor = RecurringEditRequest(origin = it); error = null },
                                                delete = { row, cascade, done ->
                                                    change("Couldn't delete the transaction.", { store.deleteTransaction(row.id, cascade) }, done)
                                                },
                                                bulk = { ids, edit, done ->
                                                    change("Couldn't update the selected transactions.", { store.editLedgerSelection(ids, edit) }, done)
                                                },
                                                review = review,
                                                openOccurrence = ::showOccurrence,
                                                payOccurrence = {
                                                    error = null
                                                    recurringOccurrence = OccurrenceRequest(it.occurrence.id, payProjected = true)
                                                },
                                                confirmOccurrence = ::confirmOccurrence,
                                                skipOccurrence = ::skipOccurrence,
                                            ))
                                        else TransactionsScreen(data, historyFilters, { historyFilters = it }, ::openEntry,
                                            onAdd = { showEntry(EntryRequest()) }, onMarkReviewed = review, reviewPending = saving, masked = masked,
                                            onOccurrence = ::showOccurrence, onConfirmOccurrence = ::confirmOccurrence,
                                            onSkipOccurrence = ::skipOccurrence)
                                    }
                                    MainTab.WALLETS -> Unit // A wallet tab uses the same page as a wallet route.
                                    MainTab.REPORTS -> {
                                        if (enabled(FeatureFlag.INTELLIGENCE))
                                            TextButton({ open(Page.Intelligence) }) { Text("Financial intelligence") }
                                        val ledger: (HistoryFilters) -> Unit = {
                                            historyFilters = it
                                            select(MainTab.TRANSACTIONS)
                                        }
                                        if (wide) ReportsWorkspace(data, settings.paydayRule, reportSelection, { reportSelection = it },
                                            masked, { masked = it }, { openAsset(it.group, it.id) }, ledger, onBack = ::back)
                                        else ReportsScreen(data, settings.paydayRule, reportSelection, { reportSelection = it },
                                            masked, { masked = it }, { openAsset(it.group, it.id) }, ledger, onBack = ::back)
                                    }
                                    MainTab.MORE -> {
                                        val state = remember(data, settings, masked, cloudLabel, simpleFinance) {
                                            moreHubUiState(data, settings, masked, cloudLabel, simpleFinance)
                                        }
                                        if (wide) SettingsWorkspace(state, null, available, ::selectSettings, ::back) { section ->
                                            settingsPane(data, Page.Settings(section))
                                        } else MoreHub(state, available, simpleFinance) { destination ->
                                            when (destination) {
                                                MoreDestination.WALLETS -> open(Page.Wallets)
                                                MoreDestination.BUDGETS -> open(Page.Budgets)
                                                MoreDestination.RECURRING -> open(Page.Recurring)
                                                MoreDestination.SAVINGS -> openAsset(AssetGroup.SAVINGS)
                                                MoreDestination.DEBTS -> open(Page.Debts())
                                                MoreDestination.CATEGORIES -> open(Page.Categories)
                                                MoreDestination.TEMPLATES -> open(Page.Templates)
                                                MoreDestination.RULES -> open(Page.CategoryRules)
                                                MoreDestination.INVESTMENTS -> openAsset(AssetGroup.INVESTMENT)
                                                MoreDestination.REPORTS -> select(MainTab.REPORTS)
                                                MoreDestination.INTELLIGENCE -> open(Page.Intelligence)
                                                MoreDestination.TIMELINE -> open(Page.Timeline)
                                                MoreDestination.MERCHANTS -> open(Page.Merchants)
                                                MoreDestination.WIDGETS -> open(Page.OptionalFeatures(FeatureFlag.WIDGETS))
                                                MoreDestination.AUTOMATION_INBOX -> openAutomationInbox()
                                                MoreDestination.ASSISTANT -> openAssistant()
                                                else -> open(Page.Settings(checkNotNull(destination.settings), export = destination == MoreDestination.EXPORT))
                                            }
                                        }
                                    }
                                }
                            }
                            if (entry == null && billPayment == null && selectedDebt == null && adjustWallet == null && deletion == null && assetSheet == null &&
                                recurringEditor == null && recurringOccurrence == null && !customizingHome && !fixedContent) {
                                error?.let { SetupError(it) }
                            }
                        }
                    }
                    if (!wide && !editing) {
                        NavigationBar(tab, ::select, { showEntry(EntryRequest()) }, enabled = available,
                            onVoice = (::openVoice).takeIf { enabled(FeatureFlag.VOICE) },
                            simpleFinance = simpleFinance, showReports = enabled(FeatureFlag.REPORTS))
                    }
                }
            }
            MascotSpeechOverlay(mascotSpeech)
            if (celebrating) PastelConfettiOverlay(celebrationId, Modifier.fillMaxSize()) { celebrating = false }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter)
                .padding(horizontal = AppSpacing.pageMargin).padding(bottom = if (wide) 24.dp else 88.dp)) { data ->
                Snackbar(action = data.visuals.actionLabel?.let { label ->
                    { TextButton(onClick = data::performAction, colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    )) {
                        SingleLineText(label, style = LocalAppTypography.current.labelMd)
                    } }
                }) {
                    Text(data.visuals.message, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        if (cardScanner != null && data != null) scanRequest?.let { request ->
            val wallet = data.accounts[request.walletId]
            if (request.walletId == null || wallet?.isArchived == false) {
                app.financialgps.ui.cards.CardScanDialog(cardScanner, wallet?.details?.name) { scanRequest = null }
            } else {
                LaunchedEffect(request) { scanRequest = null }
            }
        }

        if (activeEditor != null && data != null) key(activeEditor) {
            val label = when (activeEditor) {
                is Page.EditWallet -> if (activeEditor.id == null) "New Wallet" else "Edit Wallet"
                is Page.EditCategory -> if (activeEditor.id == null) "New Category" else "Edit Category"
                is Page.EditTemplate -> if (activeEditor.id == null) "New Template" else "Edit Template"
                is Page.NewBudget -> "New Budget"
                is Page.EditBudget -> "Edit Budget"
                else -> error("Expected an editor page")
            }
            AdaptiveSheetOrDialog(true, ::back, label, fillDialogHeight = true) { editPage(activeEditor) }
        }

        if (data != null) {
            if (tab == MainTab.HOME && page == null && entry == null) {
                app.financialgps.ui.assets.LinkedFeatureRecommendations(store, data.snapshot, settings)
                if (data.snapshot.legacyCycleConflict != null) {
                    androidx.compose.runtime.LaunchedEffect(store, data.snapshot.legacyCycleConflict) {
                        val choice = snackbar.showSnackbar("An older payday setting needs a choice", actionLabel = "Review")
                        if (choice == SnackbarResult.ActionPerformed) pages.add(Page.Settings(SettingsSection.CYCLE_AND_HOME))
                    }
                }
            }
            val dashboardManager = store.dashboardWidgets
            CustomizeHomeSheet(customizingHome, widgetConfigs, showHeroSavingsRate, !saving, error,
                onClose = { customizingHome = false; error = null },
                onShowSavingsRate = { change("Couldn't update Home.", { dashboardManager.toggleHeroSavingsRate(it) }) },
                onToggle = { widget, enabled -> change("Couldn't update Home.", { dashboardManager.toggleWidget(widget, enabled) }) },
                onUp = { change("Couldn't reorder the widget.", { dashboardManager.moveWidgetUp(it) }) },
                onDown = { change("Couldn't reorder the widget.", { dashboardManager.moveWidgetDown(it) }) },
                onReset = { change("Couldn't reset Home.", dashboardManager::resetToDefaults) },
            )
            val book = data.snapshot.assetBook
            fun closeAsset() {
                if (!saving) { assetSheet = null; error = null }
            }
            assetSheet?.let { sheet ->
                key(sheet) {
                    when (sheet) {
                        is AssetSheet.Balance -> book.visible.firstOrNull { it.id == sheet.id }?.let { asset ->
                            SavingsBalanceDialog(asset, data.activeAccounts, masked, saving, error, ::closeAsset) { wallet, target ->
                                changeWithResult("Couldn't update the savings balance.", {
                                    store.assetRepository.setSavingsBalance(asset.id, wallet, target)
                                }) { reached ->
                                    closeAsset()
                                    if (reached) celebrate()
                                }
                            }
                        }
                        is AssetSheet.Editor -> AssetEditor(sheet.type, book.holdings.firstOrNull { it.id == sheet.id },
                            data.activeAccounts, data.today, book.preferences.autoSync, saving, error, ::closeAsset) { draft ->
                            changeWithResult("Couldn't save. Check the amount and available wallet balance.", {
                                if (sheet.id == null) {
                                    store.assetRepository.create(draft.details, draft.principal, draft.quantity, draft.wallet, draft.optIn,
                                        taxOverride = draft.details.tax)
                                    sheet.type == AssetType.SAVINGS_POCKET && reachedSavingsTarget(0, draft.principal, draft.details.target)
                                } else {
                                    store.assetRepository.edit(sheet.id, draft.details)
                                    false
                                }
                            }) { reached ->
                                closeAsset()
                                if (reached) celebrate()
                            }
                        }
                        is AssetSheet.Operation -> book.holdings.firstOrNull { it.id == sheet.id }?.let { asset ->
                            AssetOperationSheet(asset, sheet.action, data.activeAccounts, data.today, saving, error, ::closeAsset) { value ->
                                changeWithResult("Couldn't save. Check the amount and available balance.", {
                                    with(store.assetRepository) {
                                        when (sheet.action) {
                                            AssetAction.ADD, AssetAction.WITHDRAW ->
                                                return@with moveSavings(asset.id, requireNotNull(value.wallet), value.amount, sheet.action == AssetAction.WITHDRAW)
                                            AssetAction.BUY -> buyMore(asset.id, requireNotNull(value.quantity), value.amount, value.wallet)
                                            AssetAction.SELL -> sell(asset.id, requireNotNull(value.quantity), value.amount, requireNotNull(value.wallet))
                                            AssetAction.DISBURSE, AssetAction.ROLLOVER -> settleDeposit(asset.id, value.wallet, value.amount,
                                                rollover = sheet.action == AssetAction.ROLLOVER, compound = value.compound, nextMaturity = value.nextMaturity)
                                        }
                                        false
                                    }
                                }) { reached ->
                                    closeAsset()
                                    if (reached) celebrate()
                                }
                            }
                        }
                    }
                }
            }
            ruleEditor?.let { request ->
                val closeRule = { ruleEditor = null; error = null }
                val saveRule: (CategoryRuleDraft) -> Unit = { draft ->
                    change("Couldn't save the rule. Check its fields and try again.", {
                        store.categorization.saveRule(draft, request.id)
                    }) {
                        closeRule()
                        request.onSaved?.invoke()
                        scope.launch { snackbar.showSnackbar("Rule saved") }
                    }
                }
                val deleteRule: () -> Unit = {
                    request.id?.let { id ->
                        change("Couldn't delete the rule.", { store.categorization.deleteRule(id) }, closeRule)
                    }
                }
                RuleBuilderDialog(request, data, saving, error, masked, closeRule,
                    store.categorization::preview, saveRule, onApply = { draft, applyScope ->
                        changeWithResult("Couldn't apply this rule.", { store.categorization.saveAndApply(draft, request.id, applyScope) }) { count ->
                            closeRule()
                            request.onSaved?.invoke()
                            scope.launch {
                                snackbar.showSnackbar(if (count == 1) "Rule applied to 1 transaction" else "Rule applied to $count transactions")
                            }
                        }
                    }, onDelete = deleteRule)
            }
            if (loadingReceipt != null) ReceiptLoadingSheet(transactionEntry::cancelReceipt)
            if (choosingBudgetType) BudgetTypeSheet(
                onClose = { choosingBudgetType = false },
                onAdded = { choosingBudgetType = false; eventBudgetEditor = EventBudgetEditorRequest() },
                onSelect = { type ->
                    choosingBudgetType = false
                    open(Page.NewBudget(type))
                },
            )
            eventBudgetEditor?.let { request ->
                val budget = data.snapshot.addedBudgets.firstOrNull { it.id == request.id }
                AddedBudgetEditor(budget, today, saving, error, { eventBudgetEditor = null; error = null }, initialDraft = request.initial) { draft ->
                    changeWithResult("Couldn't save this budget.", { store.saveAddedBudget(draft, request.id) }) { id ->
                        eventBudgetEditor = null
                        request.onSaved?.invoke()
                        if (request.id == null) open(Page.EventBudget(id))
                    }
                }
            }
            installmentEditor?.let { request ->
                val existing = data.snapshot.recurringSeries.firstOrNull { it.id == request.seriesId }
                val close = { installmentEditor = null; error = null }
                key(request) {
                    InstallmentEditorSheet(data, existing, request.origin, saving, error, close,
                        onCreate = { details, draft, title, origin ->
                            change("Couldn't create the installment plan.", {
                                store.installments.create(details, draft, zone, allowRuleCategory = false, title = title, originId = origin)
                            }) {
                                close()
                                reminders.requestPermission()
                                recurringView = RecurringView.ALL
                            }
                        },
                        onEdit = { title, monthly ->
                            change("Couldn't update the installment plan.", {
                                store.installments.edit(checkNotNull(existing).id, title, monthly)
                            }, close)
                        },
                        onRegular = if (existing != null) null else {{
                            close()
                            recurringView = RecurringView.ALL
                            recurringEditor = request
                        }},
                    )
                }
            }
            installmentPayment?.let { (id, early) ->
                data.snapshot.recurringSeries.firstOrNull { it.id == id && it.status == RecurringStatus.ACTIVE }?.let { series ->
                    key(id, early) {
                        InstallmentPaymentSheet(series, early, data, masked, saving, error,
                            { installmentPayment = null; error = null }) { source ->
                            changeWithResult("Couldn't record this payment.", {
                                commitWithMilestone(series.walletId, false) { store.installments.pay(id, source, early, zone, expectedPaid = series.installment?.paid) }
                            }) { milestone ->
                                installmentPayment = null
                                if (milestone) celebrate()
                                scope.launch { snackbar.showSnackbar("Installment payment recorded") }
                            }
                        }
                    }
                }
            }
            installmentDeletion?.let { series ->
                androidx.compose.material3.AlertDialog(onDismissRequest = { if (!saving) installmentDeletion = null },
                    title = { Text("Delete this installment plan?") },
                    text = { Text("The original purchase and recorded payments will stay in the ledger.") },
                    confirmButton = {
                        androidx.compose.material3.TextButton({
                            change("Couldn't delete the installment plan.", { store.recurring.delete(series.id) }) { installmentDeletion = null }
                        }, enabled = !saving) { Text("Delete") }
                    },
                    dismissButton = { androidx.compose.material3.TextButton({ installmentDeletion = null }) { Text("Cancel") } })
            }
            recurringEditor?.let { request ->
                key(request) {
                    val duplicate = request.origin?.let {
                        coveringSeries(data.snapshot.recurringSeries, data.snapshot.recurringOccurrences, it, zone)
                    }
                    AddEditRecurringSheet(request, data, duplicate, saving, error,
                        onClose = { recurringEditor = null; error = null },
                        onExisting = { recurringEditor = RecurringEditRequest(seriesId = it.id); error = null },
                        onInstallment = if (request.seriesId != null || request.origin?.let {
                            it.details.type != TransactionType.EXPENSE || data.accounts[it.details.accountId]?.details?.group != AccountGroup.CREDIT_CARD
                        } == true) null else {{
                            recurringEditor = null
                            installmentEditor = request
                        }},
                        onSave = { draft, separate ->
                            change("Couldn't save the recurring transaction. Check the dates and accounts.", {
                                store.recurring.save(draft, zone, request.origin?.id, separate)
                            }) {
                                recurringEditor = null
                                if (draft.reminderDays >= 0 || draft.mode == app.financialgps.domain.RecurringMode.AUTO_RECORD) {
                                    reminders.requestPermission()
                                }
                                recurringRefresh++
                            }
                        },
                    )
                }
            }
            recurringOccurrence?.let { request ->
                val id = request.id
                data.openRecurring.firstOrNull { it.occurrence.id == id }?.let { item ->
                    key(id) {
                        ConfirmEditOccurrenceSheet(item, data, saving, error,
                            onClose = { recurringOccurrence = null; error = null },
                            onSave = { amount, amountScope, payment ->
                                changeWithResult("Couldn't update this occurrence.", {
                                    commitWithMilestone(payment?.toAccountId, payment?.type == TransactionType.INCOME) {
                                        store.recurring.resolve(id, zone, amount, amountScope, payment)
                                    }
                                }) { milestone ->
                                    recurringOccurrence = null
                                    if (milestone) celebrate()
                                    recurringRefresh++
                                }
                            }, onSkip = { skipOccurrence(item) }, payProjected = request.payProjected,
                        )
                    }
                }
            }

            billPayment?.let { request ->
                data.regularCreditAccounts[request.accountId]?.let { account ->
                    key(request) {
                        PayBillSheet(account, request.amount, data.activeAccounts, masked, saving, error,
                            onClose = { if (!saving) { billPayment = null; error = null } }) { source, amount ->
                            changeWithResult("Couldn't save the payment. Check the amount and wallets.", {
                                commitWithMilestone(account.id, false) {
                                    store.recordBillPayment(source, account.id, amount, zone)
                                }
                            }) { milestone ->
                                billPayment = null
                                recurringRefresh++
                                if (milestone) celebrate()
                                scope.launch { snackbar.showSnackbar("Bill payment saved as a transfer") }
                            }
                        }
                    }
                }
            }

            TransactionEntryDialogs(
                transactionEntryUi, data, wide, saving, error, receiptPlatform,
                onClose = { transactionEntry.close(); error = null },
                onDetailed = ::showEntry,
                onVoice = { transactionEntry.close(); openVoice() }.takeIf { enabled(FeatureFlag.VOICE) },
                onBuildRule = { openRuleFromTransaction(it) },
                onMakeRecurring = { row ->
                    transactionEntry.close()
                    error = null
                    recurringEditor = RecurringEditRequest(origin = row)
                },
                onEditParent = { id -> data.snapshot.ledger.firstOrNull { it.id == id }?.let(::openEntry) },
                onViewDebt = { id -> transactionEntry.close(); selectedDebt = id },
                onViewInstallment = { id ->
                    transactionEntry.close()
                    recurringView = RecurringView.INSTALLMENTS
                    open(Page.RecurringDetail(id))
                },
                onCreateSuggestedCategory = { suggestion, done ->
                    changeWithResult("Couldn't add the category.", { store.createSuggestedCategory(suggestion) }, done)
                },
                onCreateRule = { draft, done ->
                    change("Couldn't save the rule.", { store.categorization.saveRule(draft) }, done)
                },
                onLoan = { loan ->
                    change("Couldn't save the debt record.", {
                        store.recordLoan(loan.direction, loan.person, loan.amount, loan.wallet, loan.at, loan.due, loan.note)
                    }, transactionEntry::close)
                },
                onDelete = { id, cascade ->
                    change("Couldn't delete the transaction.", { store.deleteTransaction(id, cascade) }, transactionEntry::close)
                },
            ) { request, submission, done ->
                val details = submission.details
                changeWithResult("Couldn't save the transaction. Check the amounts and wallets.", {
                    commitWithMilestone(details.toAccountId, request.entry == null && details.type == TransactionType.INCOME) {
                        store.saveTransactionEntry(request, submission, zone)
                    }
                }) { milestone ->
                    if (!submission.keepOpen) transactionEntry.close()
                    done()
                    entrySaveFeedback = EntrySaveFeedback(store.revision.value)
                    request.onSaved?.invoke()
                    offerRuleForSimilar(request.entry, details)
                    if (milestone) celebrate()
                    recurringRefresh++
                }
            }

            selectedDebt?.let { id ->
                data.snapshot.debts.firstOrNull { it.id == id }?.let { record ->
                    DebtSheet(
                        data, record, saving, error, { selectedDebt = null; error = null },
                        onRepay = { amount, wallet, at, note ->
                            changeWithResult("Couldn't save the payment.", {
                                withDatabaseLock {
                                    store.repayDebt(id, amount, wallet, at, note)
                                    store.listDebts().any { it.id == id && it.status == DebtStatus.SETTLED }
                                }
                            }) { settled ->
                                selectedDebt = null
                                if (settled) celebrate()
                            }
                        },
                        onWriteOff = { change("Couldn't forgive the remaining balance.", { store.writeOffDebt(id) }) { selectedDebt = null } },
                        onDelete = { change("Couldn't delete this record.", { store.removeDebt(id) }) { selectedDebt = null } },
                    )
                }
            }

            when (val target = deletion) {
                is MasterDataDeletion.Category -> data.categories[target.id]?.let { category ->
                    CategoryDeleteSheet(category, data, saving, error, ::closeDeletion) { replacement, discardBudgets ->
                        change("Couldn't delete the category. Check the replacement and try again.", {
                            store.deleteCategory(category.id, replacement, discardBudgets)
                        }) {
                            closeDeletion()
                            while (pages.lastOrNull() is Page.EditCategory || pages.lastOrNull() is Page.Category) {
                                pages.removeAt(pages.lastIndex)
                            }
                        }
                    }
                }
                is MasterDataDeletion.Template -> data.snapshot.templates.firstOrNull { it.id == target.id }?.let { template ->
                    TemplateDeleteSheet(template, saving, error, ::closeDeletion) {
                        change("Couldn't delete the template.", { store.deleteTemplate(template.id) }) {
                            closeDeletion()
                            back()
                        }
                    }
                }
                is MasterDataDeletion.Budget -> data.budgets.firstOrNull { it.stored.id == target.id }?.let { summary ->
                    DeleteBudgetSheet(summary, saving, error, ::closeDeletion) {
                        change("Couldn't delete the budget.", { store.deleteBudget(target.id) }) {
                            closeDeletion()
                            while (pages.lastOrNull() is Page.EditBudget || pages.lastOrNull() is Page.Budget) {
                                pages.removeAt(pages.lastIndex)
                            }
                        }
                    }
                }
                null -> Unit
            }

            adjustWallet?.let { data.accounts[it] }?.let { account ->
                AdjustBalanceSheet(account, saving, error, onClose = {
                    adjustWallet = null
                    error = null
                }) { target ->
                    change("Couldn't save the balance adjustment.", { store.adjustBalance(account.id, target) }) {
                        adjustWallet = null
                    }
                }
            }
        }

        if (automationOverlay == AutomationInboxOverlay.Assistant && automationState != null && data != null) {
            val prompts = buildList {
                add("Sisa jatah harian sampai gajian?")
                add(if (data.dashboard.mascotMood == MascotMood.CAREFUL_SAVING) "Kenapa pengeluaran minggu ini cepat?" else "Berapa saldo bersih?")
                if (data.due.isNotEmpty()) add("Cek tagihan kartu kredit")
                else add("Sisa budget bulan ini?")
            }
            FinancialAssistantSheet(
                assistantEngine, assistantSession, checkNotNull(automationState), prompts, masked, { masked = !masked }, ::closeAutomationOverlay,
                { closeAutomationOverlay(); openAutomationInbox() },
                { closeAutomationOverlay(); open(Page.Settings(SettingsSection.AUTOMATION)) },
                ::editAssistantProposal,
            )
        }

        AutomationInboxDialogs(
            automationOverlay, automationState, data?.activeAccounts.orEmpty(), saving, error,
            voiceTranscript = voiceTranscript,
            onClose = ::closeAutomationOverlay,
            onEditDraft = { updated ->
                change("Couldn’t save the draft", { store.automation.edit(updated) }, ::closeAutomationOverlay)
            },
            onImport = ::importStatement,
            onVoice = ::captureVoice,
            onSmartPaste = { text ->
                closeAutomationOverlay()
                dispatchAutomation(AutomationSource.URI_INGEST, ProgrammableTransactionPayload(rawText = text, source = "command_palette"))
            },
        )

        if (paletteOpen && data != null) {
            val commands = buildList {
                if (enabled(FeatureFlag.INTELLIGENCE)) add(PaletteCommand("intelligence:open", "Open financial intelligence", CommandGroup.ACTION,
                    Res.drawable.ph_trend_up) { open(Page.Intelligence) })
                if (enabled(FeatureFlag.TIMELINE)) add(PaletteCommand("timeline:open", "Open financial timeline", CommandGroup.ACTION,
                    Res.drawable.ph_calendar_blank) { open(Page.Timeline) })
                if (enabled(FeatureFlag.MERCHANTS)) add(PaletteCommand("merchants:open", "Open merchants", CommandGroup.ACTION,
                    Res.drawable.ph_tag) { open(Page.Merchants) })
                if (enabled(FeatureFlag.ASSISTANT)) add(PaletteCommand("automation:assistant", "Open financial assistant", CommandGroup.ACTION, Res.drawable.ph_wallet) { openAssistant() })
                if (canReviewDrafts()) add(PaletteCommand("automation:inbox", "Open Draft Inbox", CommandGroup.ACTION, Res.drawable.ph_tray_arrow_down) {
                    openAutomationInbox()
                })
                if (enabled(FeatureFlag.VOICE)) add(PaletteCommand("automation:voice", "Voice entry", CommandGroup.ACTION, Res.drawable.ph_microphone) {
                    openVoice()
                })
                if (enabled(FeatureFlag.URI_AUTOMATION)) add(PaletteCommand("automation:paste", "Smart Paste", CommandGroup.ACTION, Res.drawable.ph_file_csv, "Ingest text") {
                    automationOverlay = AutomationInboxOverlay.SmartPaste
                })
                automationPlatform.importStatement?.takeIf { enabled(FeatureFlag.STATEMENT_IMPORT) }?.let { import ->
                    add(PaletteCommand("automation:import", "Import Receipt / Statement", CommandGroup.ACTION,
                        Res.drawable.ph_upload_simple, "PDF CSV", import))
                }
                data.snapshot.templates.forEach { template ->
                    add(PaletteCommand("template:run:${template.id}", "Run ${template.details.name}", CommandGroup.ACTION,
                        Res.drawable.ph_push_pin, "Template") {
                        showEntry(EntryRequest(template = template.details))
                    })
                }
                WorkspaceDestination.entries.filter(::destinationEnabled).forEach { destination ->
                    add(PaletteCommand(destination.name, destination.label, CommandGroup.DESTINATION,
                        destination.icon, destination.aliases) { navigate(destination) })
                }
                add(PaletteCommand("wallets:credit", "Credit & PayLater wallets", CommandGroup.ACTION, Res.drawable.ph_credit_card, "Bills") {
                    select(MainTab.MORE)
                    open(Page.CreditWallets())
                })
                TransactionType.entries.forEach { type ->
                    val name = type.name.lowercase().replaceFirstChar(Char::uppercase)
                    val icon = when (type) {
                        TransactionType.EXPENSE -> Res.drawable.ph_arrow_up_right
                        TransactionType.INCOME -> Res.drawable.ph_arrow_down_left
                        TransactionType.TRANSFER -> Res.drawable.ph_arrows_left_right
                    }
                    add(PaletteCommand("new:$name", "New $name", CommandGroup.ACTION, icon) {
                        showEntry(EntryRequest(type = type))
                    })
                }
                add(PaletteCommand("rule:new", "Create Rule", CommandGroup.ACTION, Res.drawable.ph_sparkle, "Auto-categorize") {
                    navigate(WorkspaceDestination.RULES)
                    ruleEditor = RuleEditorRequest()
                })
                add(PaletteCommand("recurring:scan", "Scan Recurring Patterns", CommandGroup.ACTION, Res.drawable.ph_arrows_clockwise, "History") {
                    navigate(WorkspaceDestination.RECURRING)
                    scanRecurring()
                })
                add(PaletteCommand("backup", "Export Backup", CommandGroup.ACTION, Res.drawable.ph_download_simple, "Database SQLite") {
                    navigate(WorkspaceDestination.SETTINGS)
                    backup()
                })
                data.activeAccounts.forEach { wallet ->
                    add(PaletteCommand("wallet:${wallet.id}", wallet.details.name, CommandGroup.WALLET, Res.drawable.ph_wallet) {
                        navigate(WorkspaceDestination.WALLETS)
                        open(Page.Wallet(wallet.id))
                    })
                }
                data.snapshot.categories.filterNot { it.isHidden || it.isSystem }.forEach { category ->
                    add(PaletteCommand("category:${category.id}", category.name.categoryDisplayName(), CommandGroup.CATEGORY, Res.drawable.ph_tag) {
                        categoryType = category.type
                        navigate(WorkspaceDestination.CATEGORIES)
                        open(Page.Category(category.id))
                    })
                }
                data.snapshot.recurringSeries.filter { it.status == RecurringStatus.ACTIVE }.forEach { series ->
                    add(PaletteCommand("series:${series.id}", series.title, CommandGroup.RECURRING, Res.drawable.ph_arrows_clockwise, "Subscription") {
                        navigate(WorkspaceDestination.RECURRING)
                        if (wide) open(Page.RecurringDetail(series.id))
                        else if (series.installment != null) installmentEditor = RecurringEditRequest(seriesId = series.id)
                        else recurringEditor = RecurringEditRequest(seriesId = series.id)
                    })
                }
            }
            CommandPalette(commands, { paletteOpen = false }) { command ->
                if (available) {
                    if (modals.isOpen) modals.dismissTop()
                    if (sheetIsOpen) dismissWorkspaceSheets()
                    paletteOpen = false
                    command.run()
                }
            }
        }
    }
}
