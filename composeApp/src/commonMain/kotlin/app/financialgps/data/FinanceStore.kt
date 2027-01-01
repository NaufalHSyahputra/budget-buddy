package app.financialgps.data

import app.cash.sqldelight.db.use
import app.financialgps.sync.LocalSyncLedger
import app.financialgps.sync.LocalSyncIdentity
import app.financialgps.sync.SyncRecord
import app.financialgps.sync.SqlValue
import app.financialgps.sync.financialPreferenceTable
import app.financialgps.sync.HybridLogicalClock
import app.financialgps.sync.SyncSecretStorage
import app.financialgps.data.sql.Accounts
import app.financialgps.data.sql.Categories
import app.financialgps.data.sql.Debt_records
import app.financialgps.data.sql.Debt_repayments
import app.financialgps.data.sql.Transactions
import app.financialgps.data.sql.FinanceDatabase
import app.financialgps.data.sql.FinanceQueries
import app.financialgps.data.sql.Transaction_templates
import app.financialgps.domain.AddedBudgetDraft
import app.financialgps.domain.regularCreditBalance
import app.financialgps.domain.Account
import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AppSettings
import app.financialgps.domain.Budget
import app.financialgps.domain.BudgetEngine
import app.financialgps.domain.BudgetSchedule
import app.financialgps.domain.BudgetTerms
import app.financialgps.domain.BudgetType
import app.financialgps.domain.Category
import app.financialgps.domain.CategoryType
import app.financialgps.domain.CycleFrequency
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.MissingCategorySuggestion
import app.financialgps.domain.SmartCategorizationEngine
import app.financialgps.domain.TemplateDetails
import app.financialgps.domain.ThemePreference
import app.financialgps.domain.FeaturePlatform
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionTemplate
import app.financialgps.domain.TransactionType
import app.financialgps.domain.DebtAccounting
import app.financialgps.domain.DebtDirection
import app.financialgps.domain.DebtEntryRole
import app.financialgps.domain.DebtRecord
import app.financialgps.domain.DebtStatus
import app.financialgps.domain.balanceAfterLedgerChanges
import app.financialgps.domain.billPayment
import app.financialgps.domain.transferFeeExpense
import app.financialgps.domain.addIdr
import app.financialgps.domain.subtractIdr
import app.financialgps.domain.needsCategoryReview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import okio.Path
import okio.Path.Companion.toPath
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Single-file SQLite store. Connection lifetimes are scoped to each operation so an atomic file
 * move cannot leave stale handles pointing to the prior database. Call long operations off the UI thread.
 */
@OptIn(ExperimentalUuidApi::class)
class FinanceStore internal constructor(
    databasePath: String,
    automationKeys: SyncSecretStorage,
    private val clock: Clock = Clock.System,
    internal val featurePlatform: FeaturePlatform = FeaturePlatform.ANDROID,
) {
    constructor(databasePath: String, clock: Clock = Clock.System) :
        this(databasePath, InMemoryAutomationKeys(), clock)

    internal val path: Path = databasePath.toPath(normalize = true).also {
        require(it.isAbsolute && it.parent != null)
    }

    private val currentSettings = MutableStateFlow(
        withDatabaseLock {
            databaseFileSystem.createDirectories(checkNotNull(path.parent))
            FinanceSchema.initialize(path.toString(), clock.now().toEpochMilliseconds())
            persistDatabaseFile(path)
            read(FinanceQueries::readSettings)
        },
    )
    val settings = currentSettings.asStateFlow()

    private val currentWalletCount = MutableStateFlow(read { walletCount().executeAsOne() })
    val walletCount = currentWalletCount.asStateFlow()

    private val currentRevision = MutableStateFlow(0L)
    internal val revision = currentRevision.asStateFlow()
    private val currentSyncRevision = MutableStateFlow(0L)
    internal val syncRevision = currentSyncRevision.asStateFlow()
    private val currentTemplateRevision = MutableStateFlow(0L)
    internal val templateRevision = currentTemplateRevision.asStateFlow()

    internal val categorization = SmartCategorizationRepository(this, clock)
    internal val accountDeletion = DeleteAccountUseCase(this)
    internal val featureFlags = StoreFeatureFlagManager(this)
    internal val recurring = RecurringRepository(this, clock)
    internal val installments = InstallmentRepository(this, clock)
    internal val assetRepository = AssetRepository(this, clock)
    internal val dashboardWidgets = DashboardWidgetManager(SQLiteDashboardWidgetRepository(this))
    internal val intelligence = IntelligenceService(this)
    internal val intelligenceLocal = IntelligenceRepository(this)
    internal val automation = AutomationIngestionEngine(this, clock, automationKeys)

    internal fun snapshot(): FinanceSnapshot = read {
        val assetBook = readAssetBook(featureFlags.flagsState.value)
        FinanceSnapshot(
            accounts().executeAsList().map(Accounts::toDomain),
            categories().executeAsList().map(Categories::toDomain),
            filteredTransactions(TransactionFilter()),
            budgets().executeAsList().map(::loadBudget),
            templates().executeAsList().map(Transaction_templates::toDomain),
            allDebts().executeAsList().map(Debt_records::toDomain),
            allRepayments().executeAsList().map(Debt_repayments::toDomain),
            categorizationRules(),
            assetBook,
            reviewedTransactionIds().executeAsList().toSet(),
            recurringSeries().executeAsList().map { it.asRecurring() },
            recurringOccurrences().executeAsList().map { it.asOccurrence() },
            transactionIdentities().executeAsList().associate { it.transaction_id to it.uuid },
            activeAddedBudgets(),
            pendingStagingCount().executeAsOne().toInt(),
            readWalletPreferences(),
            featureFlags().executeAsList().any { it.key == LINKED_FEATURE_RECOMMENDATIONS && it.is_enabled != 0L },
            cycleConflict(),
        )
    }

    fun saveTheme(preference: ThemePreference) = updateSettings {
        it.copy(themeMode = preference)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) =
        updateSettings(TimeZone.currentSystemDefault(), transform)

    fun updateSettings(zone: TimeZone, transform: (AppSettings) -> AppSettings) = withDatabaseLock {
        val updated = write {
            val previous = readSettings()
            val requested = transform(previous)
            val next = if (requested.paydayRule != previous.paydayRule && requested.paydayRule != app.financialgps.domain.PaydayRule(1))
                requested.copy(paydayConfigured = true) else requested
            require(next.onboardingCompleted == previous.onboardingCompleted) {
                "Use onboarding, restore or reset to change onboarding completion"
            }
            if (next.paydayRule != previous.paydayRule) {
                val now = clock.now()
                val date = now.toLocalDateTime(zone).date
                budgets().executeAsList().filter { it.cycle_frequency == CycleFrequency.PAYDAY.name }.forEach { row ->
                    val original = loadBudget(row).budget
                    val updated = BudgetEngine.updatePaydayRule(original, next.paydayRule, date)
                    if (updated == original) return@forEach
                    updateBudgetPayday(next.paydayRule.day.toLong(), next.paydayRule.weekendAdjustment.name, row.id)
                    updated.initialTerms.toSql(this, row.id, now)
                    deleteAllBudgetRevisions(row.id)
                    updated.revisions.forEach { revision ->
                        insertRevision(row.id, revision.effectiveOn.storageKey(), revision.terms.baseLimit,
                            revision.terms.rolloverEnabled.toSqlFlag())
                    }
                }
            }
            if (next.paydayRule != previous.paydayRule || next.paydayConfigured != previous.paydayConfigured || next.paydayInvalid != previous.paydayInvalid) {
                putFinancialPreference(CYCLE_PREFERENCE, if (next.paydayConfigured) next.paydayRule.preferenceValue() else "calendar")
                putFeatureFlag(LEGACY_CYCLE_RESOLVED, 1L)
            }
            if (next.spendingMethod != previous.spendingMethod) {
                putFinancialPreference(SPENDING_METHOD_PREFERENCE, checkNotNull(next.spendingMethod).name)
            }
            if (next != previous) {
                // Keep the pre-sync cycle until an explicit cycle edit resolves any legacy conflict.
                val legacy = settings().executeAsOne().toDomain()
                writeSettings(next.copy(paydayDay = legacy.paydayDay, weekendAdjustment = legacy.weekendAdjustment))
            }
            readSettings()
        }
        currentSettings.value = updated
    }

    fun completeOnboarding(settings: AppSettings, wallets: List<OpeningWallet>) = withDatabaseLock {
        require(wallets.isNotEmpty()) { "Set up at least one wallet" }
        val (completed, count) = write {
            val existingCount = walletCount().executeAsOne()
            check(!readSettings().onboardingCompleted || existingCount == 0L) { "Onboarding is already complete" }
            FinanceSchema.seedCategories(this)
            val now = clock.now()
            wallets.forEach { createWallet(it, now) }
            writeSettings(settings.copy(onboardingCompleted = true))
            if (settings.paydayConfigured) putFinancialPreference(CYCLE_PREFERENCE, settings.paydayRule.preferenceValue())
            readSettings() to walletCount().executeAsOne()
        }
        currentSettings.value = completed
        currentWalletCount.value = count
    }

    internal fun completeLinkedOnboarding() = withDatabaseLock {
        val linked = write {
            check(walletCount().executeAsOne() > 0L)
            val legacy = settings().executeAsOne().toDomain()
            writeSettings(legacy.copy(onboardingCompleted = true))
            if (featureFlags().executeAsList().any { it.key == MINIMAL_FEATURE_DEFAULTS && it.is_enabled == 1L }) {
                putFeatureFlag(LINKED_FEATURE_RECOMMENDATIONS, 1L)
            }
            readSettings()
        }
        currentSettings.value = linked
    }

    fun listAccounts(): List<Account> = read { accounts().executeAsList().map(Accounts::toDomain) }

    fun createAccount(wallet: OpeningWallet): Long = withDatabaseLock {
        val (id, count) = write { createWallet(wallet, clock.now()) to walletCount().executeAsOne() }
        currentWalletCount.value = count
        id
    }

    fun editAccount(id: Long, details: AccountDetails) = write {
        val current = requireAccount(id)
        validateAccountName(details.name, exceptId = id)
        require(details.group != AccountGroup.CREDIT_CARD || current.balance != Long.MIN_VALUE)
        val excluded = current.isArchived || details.isExcluded || details.group == AccountGroup.CREDIT_CARD
        updateAccount(
            details.name.trim(), details.group.name, details.cardStyle?.representativeHex ?: details.colorKey, details.iconKey, excluded.toSqlFlag(),
            details.creditLimit, details.statementDay?.toLong(), details.dueDay?.toLong(),
            details.reminderEnabled.toSqlFlag(), details.reminderDaysBefore.toLong(), details.cardStyle?.key, details.creditType?.name,
            details.accountNumber.forAccountGroup(details.group), details.accountHolderName.forAccountGroup(details.group), id,
        )
        Unit
    }

    internal fun recordCardBalanceObservation(
        walletId: Long, balance: Long, observedAt: Instant, zone: TimeZone = TimeZone.currentSystemDefault(),
    ): Boolean = write { recordCardBalanceObservation(walletId, balance, observedAt, zone, clock.now(), featurePlatform) }

    fun adjustBalance(accountId: Long, target: Long, note: String? = null, at: Instant = clock.now()): Long? = write {
        val account = requireAccount(accountId)
        val delta = subtractIdr(target, account.balance)
        if (delta == 0L) return@write null
        insertLedger(systemAdjustment(accountId, delta, BALANCE_CORRECTION_CATEGORY, note, at), clock.now())
    }

    fun deleteAccount(id: Long) = removeAccount(id, AccountRemoval.EMPTY)

    internal fun removeAccount(id: Long, resolution: AccountRemoval, destination: Long? = null) = withDatabaseLock {
        currentWalletCount.value = write(templatesChanged = true) {
            accountDeletion.execute(this, requireAccount(id), resolution, destination, clock.now())
            walletCount().executeAsOne()
        }
    }

    internal fun unarchiveAccount(id: Long) = withDatabaseLock {
        currentWalletCount.value = write(templatesChanged = true) {
            requireAccount(id)
            setAccountArchived(0L, id)
            walletCount().executeAsOne()
        }
    }

    fun reorderAccounts(ids: List<Long>) = write {
        requireOrder(ids, accounts().executeAsList().filter { it.is_archived == 0L }.map(Accounts::id))
        ids.forEachIndexed { index, id -> orderAccount(index.toLong(), id) }
    }

    fun listCategories(type: CategoryType? = null): List<Category> = read {
        visibleCategories(type?.name).executeAsList().map(Categories::toDomain)
    }

    /** Includes hidden categories for ledger labels and cashflow classification. */
    fun ledgerCategories(): List<Category> = read { categories().executeAsList().map(Categories::toDomain) }

    fun createCategory(name: String, type: CategoryType, colorKey: String, iconKey: String): Long = write {
        require(type != CategoryType.SYSTEM)
        validateCategoryName(name, type)
        val order = nextOrder(visibleCategories(type.name).executeAsList().map(Categories::sort_order))
        insertCategory(null, name.trim(), type.name, colorKey, iconKey, 0, order)
        newId()
    }

    internal fun createSuggestedCategory(suggestion: MissingCategorySuggestion): Long = write {
        val existing = visibleCategories(CategoryType.EXPENSE.name).executeAsList()
        existing.firstOrNull { it.is_system == 0L &&
            (it.name.equals(suggestion.name, ignoreCase = true) || it.icon_key == suggestion.iconKey) }?.id
            ?: run {
                insertCategory(null, suggestion.name, CategoryType.EXPENSE.name, suggestion.colorKey, suggestion.iconKey,
                    0L, nextOrder(existing.map(Categories::sort_order)))
                newId()
            }
    }

    fun editCategory(id: Long, name: String, type: CategoryType, colorKey: String, iconKey: String) = write {
        val old = requireCategory(id)
        require(!old.isHidden && type != CategoryType.SYSTEM)
        if (old.type != type) require(!old.isSystem && categoryUsage(id).executeAsOne() == 0L)
        validateCategoryName(name, type, exceptId = id)
        updateCategory(name.trim(), type.name, colorKey, iconKey, id)
        Unit
    }

    fun reorderCategories(type: CategoryType, ids: List<Long>) = write {
        require(type != CategoryType.SYSTEM)
        requireOrder(ids, visibleCategories(type.name).executeAsList().map(Categories::id))
        ids.forEachIndexed { index, id -> orderCategory(index.toLong(), id) }
    }

    fun deleteCategory(id: Long, replacementId: Long? = null, discardConflictingBudgets: Boolean = false) = write {
        val old = requireCategory(id)
        require(!old.isSystem) { "System categories are protected" }
        val uses = categoryUsage(id).executeAsOne()
        if (uses != 0L) {
            val replacement = requireCategory(requireNotNull(replacementId) { "Select a replacement category" })
            require(replacement.id != id && replacement.type == old.type)
            val now = clock.now().toEpochMilliseconds()
            if (budgetCount(id).executeAsOne() > 0L) {
                if (budgetCount(replacement.id).executeAsOne() > 0L) {
                    require(discardConflictingBudgets) { "Confirm removing this category's budgets" }
                    deleteCategoryBudgets(id)
                } else {
                    reassignBudgets(replacement.id, now, id)
                }
            }
            reassignTransactions(replacement.id, now, id)
            reassignTemplates(replacement.id, id)
            reassignDebtCategories(replacement.id.toString(), id.toString())
            reassignRecurringCategory(replacement.id.toString(), id.toString())
        }
        deleteCategory(id)
        Unit
    }

    fun listTransactions(filter: TransactionFilter = TransactionFilter()): List<LedgerEntry> =
        read { filteredTransactions(filter) }

    fun suggestedWallet(categoryId: Long? = null): Long? = read {
        recentWallet(categoryId).executeAsOneOrNull() ?: recentWallet(null).executeAsOneOrNull()
    }

    /** Returns the principal entry ID and its linked fee entry when applicable. */
    fun recordTransaction(
        details: TransactionDetails,
        zone: TimeZone = TimeZone.currentSystemDefault(),
        receiptRecipientKey: String? = null,
        allowRuleCategory: Boolean = true,
    ): List<Long> = write {
        val confirmed = categorization.applyToNewTransaction(this, details, zone, allowRuleCategory)
        recordLedgerTransaction(confirmed, clock.now(), zone).also { rememberRecipient(receiptRecipientKey, confirmed) }
    }

    internal fun lookupReceiptRecipient(key: String) = read { receiptRecipient(key).executeAsOneOrNull() }

    private fun FinanceQueries.rememberRecipient(key: String?, details: TransactionDetails) {
        if (key == null || details.type != TransactionType.EXPENSE) return
        val title = details.title?.takeIf(String::isNotBlank) ?: details.rawMerchant?.takeIf(String::isNotBlank) ?: return
        saveReceiptRecipient(key, title, details.categoryId)
    }

    internal fun recordBillPayment(sourceId: Long, creditId: Long, amount: Long, zone: TimeZone): Long = write {
        val now = clock.now()
        val regularBalance = requireActiveAccount(creditId).regularCreditBalance(recurringSeries().executeAsList().map { it.asRecurring() })
        val transfer = billPayment(requireActiveAccount(sourceId), regularBalance, amount, now)
        recordLedgerTransaction(categorization.applyToNewTransaction(this, transfer, zone, true), now, zone).single()
    }

    internal fun FinanceQueries.recordLedgerTransaction(
        details: TransactionDetails, now: Instant, zone: TimeZone, matchRecurring: Boolean = true, learn: Boolean = true,
    ): List<Long> {
        validateCategoryFor(details.type, details.categoryId)
        checkedAddedBudget(details, zone)
        val fee = feeExpense(details)
        applyLedgerChanges(emptyList(), listOfNotNull(LedgerEntry(0, details), fee?.let { LedgerEntry(0, it) }))
        val id = insertLedger(details, now, applyBalance = false)
        if (learn) categorization.recordTransactionConfirmation(this, details, now)
        if (matchRecurring) recurring.linkManual(this, id, details, now, zone)
        return listOfNotNull(id, fee?.let { insertLedger(it, now, parent = id, applyBalance = false) })
    }

    fun editTransaction(
        id: Long, details: TransactionDetails, preserveLegacyMetadata: Boolean = false, changeAddedBudget: Boolean = false,
        zone: TimeZone = TimeZone.currentSystemDefault(), changeTitle: Boolean = false,
    ) = write {
        require(assetLink(id).executeAsOneOrNull() == null) { "This entry belongs to a holding" }
        val previous = requireLedger(id)
        requireInstallmentUnlinked(previous)
        if (details.accountId != previous.details.accountId) requireActiveAccount(details.accountId)
        details.toAccountId?.takeIf { it != previous.details.toAccountId }?.let { requireActiveAccount(it) }
        val confirmed = details.copy(
            rawMerchant = previous.details.rawMerchant ?: details.rawMerchant,
            excludeFromBudget = previous.details.excludeFromBudget,
            recurringId = previous.details.recurringId,
            addedBudgetId = if (details.type != TransactionType.EXPENSE) null
                else if (changeAddedBudget) details.addedBudgetId else previous.details.addedBudgetId,
            title = details.title ?: previous.details.title.takeIf { preserveLegacyMetadata && !changeTitle },
            spendingTag = if (preserveLegacyMetadata && details.type == TransactionType.EXPENSE)
                previous.details.spendingTag else details.spendingTag,
        )
        if (confirmed.addedBudgetId != previous.details.addedBudgetId ||
            (confirmed.addedBudgetId != null && confirmed.transactionAt != previous.details.transactionAt)) checkedAddedBudget(confirmed, zone)
        require(previous.parentTransactionId == null && previous.debtRole == null) { "Edit the parent record instead" }
        val split = debtsFromTransaction(id.toString()).executeAsList()
        if (split.isNotEmpty()) {
            require(confirmed.type == TransactionType.EXPENSE && confirmed.accountId == previous.details.accountId &&
                confirmed.categoryId == previous.details.categoryId) { "Wallet and category are linked to the split bill" }
        }
        validateCategoryFor(confirmed.type, confirmed.categoryId, hiddenCategoryAllowed = previous.details.categoryId)
        val previousFee = feeForTransfer(id.toString()).executeAsOneOrNull()?.toDomain()
        val nextFee = feeExpense(confirmed, previousFee?.details?.categoryId)
        val now = clock.now()
        applyLedgerChanges(listOfNotNull(previous, previousFee), listOfNotNull(
            LedgerEntry(id, confirmed), nextFee?.let { LedgerEntry(previousFee?.id ?: 0, it) },
        ))
        updateLedger(id, confirmed, now)
        if (confirmed.categoryId != previous.details.categoryId) clearCategoryReview(id)
        when {
            nextFee != null && previousFee != null -> updateLedger(previousFee.id, nextFee, now)
            nextFee != null -> {
                val retired = deletedFeeForTransfer(id.toString()).executeAsOneOrNull()
                if (retired == null) insertLedger(nextFee, now, parent = id, applyBalance = false)
                else {
                    updateLedger(retired.id, nextFee, now)
                    restoreTransferFee(retired.id)
                }
            }
            previousFee != null -> deleteTransaction(previousFee.id)
        }
        if (confirmed.categoryId != previous.details.categoryId || confirmed.type != previous.details.type ||
            SmartCategorizationEngine.keyword(confirmed.categorizationInput()) !=
            SmartCategorizationEngine.keyword(previous.details.categorizationInput())) {
            if (confirmed.categoryId != previous.details.categoryId) learnConfirmedAlias(confirmed)
            categorization.recordTransactionConfirmation(this, confirmed, now,
                isManualOverride = confirmed.categoryId != previous.details.categoryId)
        }
        Unit
    }

    internal fun markCategoryReviewed(id: Long) = write {
        val entry = requireLedger(id)
        val category = entry.details.categoryId?.let { category(it).executeAsOneOrNull()?.toDomain() }
        require(entry.needsCategoryReview(category)) { "This transaction does not need a category review" }
        markCategoryReviewed(id)
    }

    fun deleteTransaction(id: Long, deleteLinkedDebt: Boolean? = null) = write {
        require(assetLink(id).executeAsOneOrNull() == null) { "This entry belongs to a holding" }
        val previous = requireLedger(id)
        requireInstallmentUnlinked(previous)
        require(previous.parentTransactionId == null && previous.debtRole == null) { "Delete the parent record instead" }
        val linked = debtsFromTransaction(id.toString()).executeAsList()
        require(linked.isEmpty() || deleteLinkedDebt != null) { "Specify whether to keep the linked receivable" }
        val removedDebts = linked.filter { deleteLinkedDebt == true }
        val removed = listOfNotNull(previous, feeForTransfer(id.toString()).executeAsOneOrNull()?.toDomain()) +
            removedDebts.flatMap { debtTransactions(it.id).executeAsList().map(Transactions::toDomain) }
        applyLedgerChanges(removed, emptyList())
        removedDebts.forEach { deleteDebt(it.id) }
        deleteTransaction(id)
        Unit
    }

    internal fun editLedgerSelection(identities: Set<String>, edit: LedgerSelectionEdit): Int = write {
        require(identities.isNotEmpty())
        val rows = identities.map { uuid ->
            val id = checkNotNull(transactionIdForUuid(uuid).executeAsOneOrNull()) { "A selected transaction changed" }
            requireLedger(id).also { entry ->
                requireInstallmentUnlinked(entry)
                require(isOrdinaryLedgerEntry(entry, entry.details.categoryId?.let { requireCategory(it) }) &&
                    assetLink(id).executeAsOneOrNull() == null && debtsFromTransaction(id.toString()).executeAsList().isEmpty()
                ) { "Edit linked transactions individually" }
            }
        }
        val now = clock.now()
        when (edit) {
            is LedgerSelectionEdit.Category -> {
                requireCategory(edit.categoryId).also { require(!it.isHidden) }
                require(rows.none { it.details.type == TransactionType.TRANSFER })
                rows.forEach { validateCategoryFor(it.details.type, edit.categoryId) }
                planLedgerSelection(rows, emptyList(), edit).replacement.forEach {
                    setTransactionCategory(edit.categoryId, now.toEpochMilliseconds(), it.id)
                    clearCategoryReview(it.id)
                }
            }
            is LedgerSelectionEdit.Wallet, LedgerSelectionEdit.Delete -> {
                if (edit is LedgerSelectionEdit.Wallet) requireActiveAccount(edit.walletId)
                val fees = rows.mapNotNull { feeForTransfer(it.id.toString()).executeAsOneOrNull()?.toDomain() }
                val plan = planLedgerSelection(rows, fees, edit)
                applyLedgerChanges(plan.removed, plan.replacement)
                if (edit == LedgerSelectionEdit.Delete) rows.forEach { deleteTransaction(it.id) }
                else plan.replacement.forEach { updateLedger(it.id, it.details, now) }
            }
        }
        rows.size
    }

    fun listDebts(): List<DebtRecord> = read { allDebts().executeAsList().map(Debt_records::toDomain) }

    fun recordLoan(
        direction: DebtDirection, person: String, amount: Long, wallet: Long, at: Instant,
        due: LocalDate? = null, note: String? = null,
    ): String = write { createDebt(direction, person, amount, wallet, at, due, note) }

    fun splitExpense(
        expense: TransactionDetails, person: String, lent: Long, receiptRecipientKey: String? = null,
        allowRuleCategory: Boolean = true, zone: TimeZone = TimeZone.currentSystemDefault(),
    ): String = write {
        val confirmed = categorization.applyToNewTransaction(this, expense, zone, allowRuleCategory)
        rememberRecipient(receiptRecipientKey, confirmed)
        require(confirmed.type == TransactionType.EXPENSE)
        validateCategoryFor(confirmed.type, confirmed.categoryId)
        checkedAddedBudget(confirmed, zone)
        val personal = DebtAccounting.personalExpense(confirmed.amount, lent)
        val now = clock.now()
        val expenseId = if (personal == 0L) null else insertLedger(confirmed.copy(amount = personal), now)
        if (expenseId != null) categorization.recordTransactionConfirmation(this, confirmed, now)
        createDebt(DebtDirection.LEND, person, lent, confirmed.accountId, confirmed.transactionAt, null, confirmed.note,
            expenseId, confirmed.categoryId)
    }

    fun repayDebt(id: String, amount: Long, wallet: Long, at: Instant, note: String? = null): Long = write {
        val record = requireDebt(id)
        val paid = DebtAccounting.repayment(record, amount)
        val (type, role) = DebtAccounting.movement(record.direction, initial = false)
        val now = clock.now()
        val tx = insertLedger(TransactionDetails(type, paid, wallet, categoryId = INITIAL_BALANCE_CATEGORY,
            note = note.cleaned() ?: record.counterparty, transactionAt = at), now, debtId = id, role = role)
        val total = addIdr(record.repaid, paid)
        val status = if (total == record.principal) DebtStatus.SETTLED else DebtStatus.PARTIAL
        insertRepayment(Uuid.random().toString(), id, paid, wallet.toString(), tx.toString(), note.cleaned(), at.toEpochMilliseconds())
        updateDebtStatus(total, status.name, now.toEpochMilliseconds(), id)
        paid
    }

    fun writeOffDebt(id: String, at: Instant = clock.now()) = write {
        val record = requireDebt(id)
        val category = DebtAccounting.writeOffCategory(record,
            record.linkedCategoryId ?: defaultExpenseCategory("Others", "indigo", "dots-three-circle"))
        val now = clock.now()
        insertLedger(TransactionDetails(TransactionType.EXPENSE, record.remaining, record.walletId,
            categoryId = category, note = "Debt forgiven: ${record.counterparty}", transactionAt = at), now,
            debtId = id, role = DebtEntryRole.WRITE_OFF_EXPENSE)
        updateDebtStatus(record.repaid, DebtStatus.WRITTEN_OFF.name, now.toEpochMilliseconds(), id)
        Unit
    }

    fun removeDebt(id: String) = write {
        requireDebt(id)
        applyLedgerChanges(debtTransactions(id).executeAsList().map(Transactions::toDomain), emptyList())
        deleteDebt(id)
        Unit
    }

    internal fun FinanceQueries.createDebt(
        direction: DebtDirection, person: String, amount: Long, wallet: Long, at: Instant, due: LocalDate?, note: String?,
        splitTransaction: Long? = null, category: Long? = null,
    ): String {
        val name = person.trim()
        require(name.isNotEmpty() && amount > 0L)
        val id = Uuid.random().toString()
        val now = clock.now()
        insertDebt(id, direction.name, name, name.lowercase(), amount, wallet.toString(), category?.toString(),
            due?.toEpochDays(), note.cleaned(), now.toEpochMilliseconds(), now.toEpochMilliseconds())
        val (type, role) = DebtAccounting.movement(direction, initial = true)
        val tx = insertLedger(TransactionDetails(type, amount, wallet, categoryId = INITIAL_BALANCE_CATEGORY,
            note = note.cleaned() ?: name, transactionAt = at), now, debtId = id, role = role)
        setDebtSource((splitTransaction ?: tx).toString(), id)
        return id
    }

    private fun FinanceQueries.requireDebt(id: String): DebtRecord =
        requireNotNull(debt(id).executeAsOneOrNull()) { "Debt record does not exist" }.toDomain()

    private fun FinanceQueries.feeExpense(details: TransactionDetails, existingCategory: Long? = null): TransactionDetails? =
        if (details.adminFee == 0L) null else transferFeeExpense(details,
            existingCategory ?: defaultExpenseCategory("Transfer & Bank Fees", "sapphire", "arrows-left-right",
                previousName = "Admin & Bank Fees"))

    private fun FinanceQueries.defaultExpenseCategory(name: String, color: String, icon: String, previousName: String? = null): Long =
        defaultCategory(name, color, icon, previousName)

    internal fun FinanceQueries.defaultCategory(
        name: String, color: String, icon: String, previousName: String? = null, type: CategoryType = CategoryType.EXPENSE,
    ): Long {
        val categories = visibleCategories(type.name).executeAsList()
        val match = categories.firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: categories.firstOrNull { it.name.equals(previousName, ignoreCase = true) }
        if (match != null) return match.id
        insertCategory(null, name, type.name, color, icon, 0,
            nextOrder(categories.map(Categories::sort_order)))
        return newId()
    }

    internal fun saveAddedBudget(draft: AddedBudgetDraft, id: String? = null): String =
        write { saveAddedBudget(draft, id, clock.now()) }

    internal fun assignAddedBudget(ids: Set<Long>, budgetId: String?, zone: TimeZone) = write {
        val at = clock.now().toEpochMilliseconds()
        for (id in ids) {
            val row = requireLedger(id)
            require(row.details.type == TransactionType.EXPENSE && row.parentTransactionId == null &&
                row.details.recurringId == null && !row.countsAsDebtMovement &&
                !requireCategory(requireNotNull(row.details.categoryId)).isSystem) { "Choose ordinary expenses" }
            checkedAddedBudget(row.details.copy(addedBudgetId = budgetId), zone)
            linkAddedBudget(budgetId, at, id)
        }
    }

    private fun FinanceQueries.requireInstallmentUnlinked(entry: LedgerEntry) {
        require(entry.details.recurringId == null && installmentOrigin(entry.id.toString()).executeAsOneOrNull() == null) {
            "Manage this transaction from its installment plan"
        }
    }

    fun listBudgets(): List<StoredBudget> = read { budgets().executeAsList().map(::loadBudget) }

    fun createBudget(budget: Budget): Long = write {
        require(budget.revisions.isEmpty())
        require(requireCategory(budget.categoryId).type == CategoryType.EXPENSE)
        val schedule = budget.schedule
        val repeated = schedule as? BudgetSchedule.Repeated
        val oneTime = schedule as? BudgetSchedule.OneTime
        val now = clock.now().toEpochMilliseconds()
        insertBudget(
            budget.categoryId, if (repeated == null) BudgetType.ONE_TIME.name else BudgetType.REPEATED.name,
            budget.initialTerms.baseLimit, repeated?.frequency?.name, repeated?.customDays?.toLong(),
            repeated?.anchorDate?.storageKey(), budget.initialTerms.rolloverEnabled.toSqlFlag(), schedule.start.storageKey(),
            oneTime?.period?.endInclusive?.storageKey(), repeated?.paydayRule?.day?.toLong(),
            repeated?.paydayRule?.weekendAdjustment?.name, now, now,
        )
        newId()
    }

    fun editBudgetTerms(id: Long, terms: BudgetTerms, asOf: LocalDate) = write {
        val old = loadBudget(checkNotNull(budget(id).executeAsOneOrNull()))
        val edited = BudgetEngine.applyEdit(old.budget, terms, asOf)
        edited.initialTerms.toSql(this, id, clock.now())
        if (edited.revisions != old.budget.revisions) {
            val latest = edited.revisions.last()
            deleteRevisionsFrom(id, latest.effectiveOn.storageKey())
            insertRevision(id, latest.effectiveOn.storageKey(), latest.terms.baseLimit, latest.terms.rolloverEnabled.toSqlFlag())
        }
    }

    internal fun setBudgetLimit(id: Long, limit: Long, date: LocalDate) = write {
        val stored = loadBudget(checkNotNull(budget(id).executeAsOneOrNull()))
        val terms = stored.budget.termsOn(date).copy(baseLimit = limit)
        persistCurrentBudget(stored, BudgetEngine.setCurrentTerms(stored.budget, terms, date), date, clock.now())
    }

    internal fun copyPreviousBudgetCycle(cycle: app.financialgps.domain.DateRange, date: LocalDate): Int = write {
        require(date in cycle)
        val now = clock.now()
        budgets().executeAsList().count { row ->
            val stored = loadBudget(row)
            persistCurrentBudget(stored, BudgetEngine.copyPreviousCycleTerms(stored.budget, cycle, date), date, now)
        }
    }

    private fun FinanceQueries.persistCurrentBudget(stored: StoredBudget, edited: Budget, date: LocalDate, now: Instant): Boolean {
        if (stored.budget == edited) return false
        edited.initialTerms.toSql(this, stored.id, now)
        val periodStart = BudgetEngine.periodFor(edited.schedule, date).start
        edited.revisions.firstOrNull { it.effectiveOn == periodStart }?.let { revision ->
            deleteBudgetRevision(stored.id, periodStart.storageKey())
            insertRevision(stored.id, periodStart.storageKey(), revision.terms.baseLimit, revision.terms.rolloverEnabled.toSqlFlag())
        }
        return true
    }

    fun deleteBudget(id: Long) = write {
        deleteBudget(id)
        Unit
    }

    fun listTemplates(): List<TransactionTemplate> =
        read { templates().executeAsList().map(Transaction_templates::toDomain) }

    fun saveTemplate(details: TemplateDetails, id: Long? = null): Long = write(templatesChanged = true) {
        validateCategoryFor(details.type, details.categoryId)
        requireActiveAccount(details.accountId)
        details.toAccountId?.let { requireActiveAccount(it) }
        if (id == null) {
            val order = nextOrder(templates().executeAsList().map(Transaction_templates::sort_order))
            insertTemplate(
                details.name.trim(), details.type.name, details.amount, details.accountId, details.toAccountId,
                details.categoryId, details.note, order, details.adminFee,
            )
            newId()
        } else {
            require(template(id).executeAsOneOrNull() != null)
            updateTemplate(
                details.name.trim(), details.type.name, details.amount, details.accountId, details.toAccountId,
                details.categoryId, details.note, details.adminFee, id,
            )
            id
        }
    }

    fun deleteTemplate(id: Long) = write(templatesChanged = true) {
        deleteTemplate(id)
        Unit
    }

    fun reorderTemplates(ids: List<Long>) = write(templatesChanged = true) {
        requireOrder(ids, templates().executeAsList().map(Transaction_templates::id))
        ids.forEachIndexed { index, id -> orderTemplate(index.toLong(), id) }
    }

    internal fun reloadSettings() = withDatabaseLock {
        val (settings, count) = read { readSettings() to walletCount().executeAsOne() }
        currentSettings.value = settings
        currentWalletCount.value = count
        featureFlags.reload()
        dashboardWidgets.reload()
        currentRevision.value++
        currentTemplateRevision.value++
        currentSyncRevision.value++
    }

    internal fun <T> read(block: FinanceQueries.() -> T): T = withDatabaseLock {
        BundledSqlDelightDriver(FinanceSchema.open(path.toString())).use { driver ->
            FinanceDatabase(driver).financeQueries.block()
        }
    }

    internal fun <T> write(templatesChanged: Boolean = false, block: FinanceQueries.() -> T): T =
        writeAtomically(templatesChanged) { block() }

    private fun <T> writeAtomically(
        templatesChanged: Boolean, block: FinanceQueries.(SQLiteConnection) -> T,
    ): T = withDatabaseLock {
        val connection = FinanceSchema.open(path.toString())
        var syncChanged = false
        val result = BundledSqlDelightDriver(connection).use { driver ->
            val database = FinanceDatabase(driver)
            database.transactionWithResult {
                val result = database.financeQueries.block(connection)
                syncChanged = LocalSyncLedger.stamp(connection, clock.now().toEpochMilliseconds())
                result
            }
        }
        persistDatabaseFile(path)
        currentRevision.value++
        if (syncChanged) currentSyncRevision.value++
        if (templatesChanged) currentTemplateRevision.value++
        result
    }

    internal fun syncIdentity(): LocalSyncIdentity = withDatabaseLock {
        FinanceSchema.open(path.toString()).use(LocalSyncLedger::identity)
    }

    internal fun legacyCycleBootstrap(identity: LocalSyncIdentity): SyncRecord? = withDatabaseLock {
        check(syncIdentity() == identity) { "The local database changed during sync" }
        read {
            if (financialPreferences().executeAsList().any { it.id == CYCLE_PREFERENCE }) return@read null
            val legacy = readLegacyCycle() ?: return@read null
            SyncRecord(financialPreferenceTable, CYCLE_PREFERENCE, HybridLogicalClock(identity.device).tick(0),
                identity.device, null, mapOf("preference_value" to SqlValue.Text(legacy.preferenceValue())))
        }
    }

    internal fun mergePreferenceChanges(records: List<SyncRecord>, identity: LocalSyncIdentity) = withDatabaseLock {
        check(syncIdentity() == identity) { "The local database changed during sync" }
        val versions = read { financialPreferences().executeAsList().associate { it.id to it.updated_hlc } }
        val changed = records.filter { it.hlc > versions[it.id].orEmpty() }
        if (changed.isNotEmpty()) {
            currentSettings.value = writeAtomically(templatesChanged = false) { connection ->
                LocalSyncLedger.merge(connection, changed, clock.now().toEpochMilliseconds())
                readSettings()
            }
        }
    }

    internal fun resolveLegacyCycle(useLocal: Boolean) = withDatabaseLock {
        currentSettings.value = write {
            val (legacy, _) = cycleConflict() ?: return@write readSettings()
            if (useLocal) putFinancialPreference(CYCLE_PREFERENCE, legacy.preferenceValue())
            putFeatureFlag(LEGACY_CYCLE_RESOLVED, 1L)
            readSettings()
        }
    }

    internal fun syncChanges(after: String, identity: LocalSyncIdentity = syncIdentity()): List<SyncRecord> = withDatabaseLock {
        FinanceSchema.open(path.toString()).use {
            check(LocalSyncLedger.identity(it) == identity) { "The local database changed during sync" }
            LocalSyncLedger.changes(it, after)
        }
    }

    internal fun mergeSyncChanges(records: List<SyncRecord>, identity: LocalSyncIdentity) {
        withDatabaseLock {
            check(syncIdentity() == identity) { "The local database changed during sync" }
            if (records.isEmpty()) return@withDatabaseLock
            currentWalletCount.value = writeAtomically(templatesChanged = true) { connection ->
                val now = clock.now()
                connection.execSQL("UPDATE sync_local_state SET capture = 0 WHERE id = 1")
                rememberLegacyAssetPrincipals()
                LocalSyncLedger.merge(connection, records, now.toEpochMilliseconds())
                accountDeletion.repairSyncedHistory(this, now)
                installments.reconcile(this, now)
                repairSyncedTransferFees(now)
                connection.execSQL("UPDATE sync_local_state SET capture = 0 WHERE id = 1")
                rememberLegacyAssetPrincipals()
                reconcileSyncedPositions()
                reconcileWalletBalances()
                connection.execSQL("UPDATE sync_local_state SET capture = 1 WHERE id = 1")
                walletCount().executeAsOne()
            }
            currentSettings.value = read { readSettings() }
        }
    }

    private fun FinanceQueries.reconcileSyncedPositions() {
        for (asset in assetPrincipalTotals().executeAsList()) {
            val principal = asset.ledger_principal.coerceAtLeast(0L)
            if (principal != asset.principal_idr) reconcileAssetPrincipal(principal, asset.id)
        }
        for (debt in debtRepaymentTotals().executeAsList()) {
            val repaid = debt.ledger_repaid ?: 0L
            val status = when {
                debt.has_write_off || debt.status == DebtStatus.WRITTEN_OFF.name -> DebtStatus.WRITTEN_OFF
                repaid == debt.principal_amount -> DebtStatus.SETTLED
                repaid > 0L -> DebtStatus.PARTIAL
                else -> DebtStatus.OPEN
            }
            if (repaid != debt.repaid_amount || status.name != debt.status) {
                reconcileDebtRepayments(repaid, status.name, debt.id)
            }
        }
    }

    private fun FinanceQueries.repairSyncedTransferFees(now: Instant) {
        retireInvalidTransferFees()
        for (parent in transfersWithIncompleteFee().executeAsList()) {
            val parentId = parent.id.toString()
            val active = feeForTransfer(parentId).executeAsOneOrNull()?.let { it.id to it.category_id }
            val keep = active ?: deletedFeeForTransfer(parentId).executeAsOneOrNull()?.let { it.id to it.category_id }
            val expected = checkNotNull(feeExpense(parent.toDomain().details, keep?.second))
            if (keep == null) {
                insertLedger(expected, now, parent = parent.id, applyBalance = false, allowArchived = true)
            } else {
                updateLedger(keep.first, expected, now)
                if (active == null) restoreTransferFee(keep.first)
            }
        }
    }

    private fun FinanceQueries.reconcileWalletBalances() {
        val ledgerByAccount = mutableMapOf<Long, MutableList<LedgerEntry>>()
        for (entry in filteredTransactions(TransactionFilter())) {
            ledgerByAccount.getOrPut(entry.details.accountId, ::mutableListOf).add(entry)
            entry.details.toAccountId?.let { ledgerByAccount.getOrPut(it, ::mutableListOf).add(entry) }
        }
        for (account in accounts().executeAsList()) {
            val balance = balanceAfterLedgerChanges(0L, account.id, emptyList(), ledgerByAccount[account.id].orEmpty())
            if (balance != account.balance) setAccountBalance(balance, account.id)
        }
    }

    private fun FinanceQueries.createWallet(wallet: OpeningWallet, now: Instant): Long {
        val details = wallet.details
        validateAccountName(details.name)
        val order = nextOrder(accounts().executeAsList().map(Accounts::sort_order))
        val excluded = details.isExcluded || details.group == AccountGroup.CREDIT_CARD
        insertAccount(
            details.name.trim(), details.group.name, details.cardStyle?.representativeHex ?: details.colorKey, details.iconKey, excluded.toSqlFlag(),
            details.creditLimit, details.statementDay?.toLong(), details.dueDay?.toLong(), order, now.toEpochMilliseconds(),
            details.reminderEnabled.toSqlFlag(), details.reminderDaysBefore.toLong(), details.cardStyle?.key, details.creditType?.name,
            details.accountNumber.forAccountGroup(details.group), details.accountHolderName.forAccountGroup(details.group),
        )
        val id = newId()
        if (wallet.openingBalance != 0L) {
            insertLedger(systemAdjustment(id, wallet.openingBalance, INITIAL_BALANCE_CATEGORY, null, now), now)
        }
        return id
    }

    internal fun FinanceQueries.insertLedger(
        details: TransactionDetails, now: Instant, parent: Long? = null,
        debtId: String? = null, role: DebtEntryRole? = null, applyBalance: Boolean = true, allowArchived: Boolean = false,
    ): Long {
        fun validate(id: Long) {
            if (allowArchived) requireAccount(id) else requireActiveAccount(id)
        }
        validate(details.accountId)
        details.toAccountId?.let(::validate)
        if (applyBalance) applyLedgerChanges(emptyList(), listOf(LedgerEntry(0L, details, debtRole = role)))
        insertTransaction(
            details.type.name, details.amount, details.accountId, details.toAccountId, details.categoryId,
            details.note, details.transactionAt.toEpochMilliseconds(), now.toEpochMilliseconds(), now.toEpochMilliseconds(),
            details.adminFee, parent?.toString(), debtId, role?.name, details.rawMerchant, details.spendingTag?.key, details.title, details.excludeFromBudget.toSqlFlag(), details.addedBudgetId, details.recurringId,
        )
        return newId()
    }

    internal fun FinanceQueries.updateLedger(id: Long, details: TransactionDetails, now: Instant) {
        updateTransaction(details.type.name, details.amount, details.accountId, details.toAccountId, details.categoryId,
            details.note, details.transactionAt.toEpochMilliseconds(), now.toEpochMilliseconds(), details.adminFee, details.rawMerchant,
            details.spendingTag?.key, details.title, details.excludeFromBudget.toSqlFlag(), details.addedBudgetId, details.recurringId, id)
    }

    internal fun FinanceQueries.applyLedgerChanges(removed: List<LedgerEntry>, added: List<LedgerEntry>) {
        val accountIds = (removed + added).flatMap { listOfNotNull(it.details.accountId, it.details.toAccountId) }.toSet()
        for (id in accountIds) {
            val account = requireAccount(id)
            setAccountBalance(balanceAfterLedgerChanges(account.balance, id, removed, added), id)
        }
    }

    private fun FinanceQueries.validateAccountName(name: String, exceptId: Long? = null) {
        require(accountNamed(name.trim()).executeAsOneOrNull().let { it == null || it == exceptId }) {
            "Wallet names must be unique"
        }
    }

    private fun FinanceQueries.validateCategoryName(name: String, type: CategoryType, exceptId: Long? = null) {
        require(name.isNotBlank())
        require(visibleCategories(type.name).executeAsList().none {
            it.id != exceptId && it.name.equals(name.trim(), ignoreCase = true)
        }) { "Category names must be unique per type" }
    }

    private fun FinanceQueries.validateCategoryFor(type: TransactionType, id: Long?, hiddenCategoryAllowed: Long? = null) {
        if (type == TransactionType.TRANSFER) return
        val category = requireCategory(requireNotNull(id))
        require(if (category.isHidden) id == hiddenCategoryAllowed else category.type.name == type.name) {
            "Select a category for this transaction type"
        }
    }

    internal fun FinanceQueries.requireAccount(id: Long) =
        requireNotNull(account(id).executeAsOneOrNull()) { "Wallet does not exist" }.toDomain()

    internal fun FinanceQueries.requireActiveAccount(id: Long) =
        requireAccount(id).also { require(!it.isArchived) { "Choose an active account" } }

    private fun String?.forAccountGroup(group: AccountGroup): String? =
        if (group == AccountGroup.CASH) null else this?.trim()?.takeIf(String::isNotEmpty)

    private fun FinanceQueries.requireCategory(id: Long) =
        requireNotNull(category(id).executeAsOneOrNull()) { "Category does not exist" }.toDomain()

    private fun FinanceQueries.requireLedger(id: Long) =
        requireNotNull(transaction(id).executeAsOneOrNull()) { "Transaction does not exist" }.toDomain()

    private fun FinanceQueries.newId(): Long = lastId().executeAsOne()

    private fun nextOrder(existing: List<Long>): Long = addIdr(existing.maxOrNull() ?: -1L, 1L)

    private fun requireOrder(proposed: List<Long>, existing: List<Long>) {
        require(proposed.size == existing.size && proposed.toSet() == existing.toSet())
    }

    private fun systemAdjustment(account: Long, delta: Long, category: Long, note: String?, at: Instant) = TransactionDetails(
        if (delta > 0) TransactionType.INCOME else TransactionType.EXPENSE,
        if (delta > 0) delta else subtractIdr(0, delta), account, categoryId = category, note = note, transactionAt = at,
    )

    private fun LocalDate.storageKey(): String {
        require(year in 1..9999)
        return toString()
    }
}

private fun String?.cleaned(): String? = this?.trim()?.takeIf(String::isNotEmpty)
