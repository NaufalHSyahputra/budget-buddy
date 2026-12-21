package app.financialgps.data

import app.financialgps.data.sql.Accounts
import app.financialgps.data.sql.AssetEvents
import app.financialgps.data.sql.App_settings
import app.financialgps.data.sql.Budgets
import app.financialgps.data.sql.Categories
import app.financialgps.data.sql.Debt_records
import app.financialgps.data.sql.Debt_repayments
import app.financialgps.data.sql.FinanceQueries
import app.financialgps.data.sql.Transaction_templates
import app.financialgps.data.sql.Transactions
import app.financialgps.domain.AccentTheme
import app.financialgps.domain.SpendingTag
import app.financialgps.domain.WalletCardStyle
import app.financialgps.domain.CreditAccountType
import app.financialgps.domain.Account
import app.financialgps.domain.RecurringSeries
import app.financialgps.domain.RecurringOccurrence
import app.financialgps.domain.AccountDetails
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AppSettings
import app.financialgps.domain.AssetBook
import app.financialgps.domain.AssetEvent
import app.financialgps.domain.Budget
import app.financialgps.domain.BudgetRevision
import app.financialgps.domain.BudgetSchedule
import app.financialgps.domain.BudgetTerms
import app.financialgps.domain.BudgetType
import app.financialgps.domain.Category
import app.financialgps.domain.DailyReminderSettings
import app.financialgps.domain.DebtDirection
import app.financialgps.domain.DebtStatus
import app.financialgps.domain.DebtRecord
import app.financialgps.domain.DebtRepayment
import app.financialgps.domain.DebtEntryRole
import app.financialgps.domain.CategoryType
import app.financialgps.domain.CycleFrequency
import app.financialgps.domain.DateRange
import app.financialgps.domain.InstantRange
import app.financialgps.domain.LedgerEntry
import app.financialgps.domain.PaydayRule
import app.financialgps.domain.ReportsAnalyticsEngine
import app.financialgps.domain.TemplateDetails
import app.financialgps.domain.ThemePreference
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionTemplate
import app.financialgps.domain.TransactionType
import app.financialgps.domain.WeekendAdjustment
import app.financialgps.domain.categoryDisplayName
import app.financialgps.domain.displayNote
import app.financialgps.domain.needsCategoryReview
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

data class TransactionFilter(
    val period: InstantRange? = null,
    val accountId: Long? = null,
    val categoryId: Long? = null,
    val type: TransactionType? = null,
    val keyword: String? = null,
    val categoryIds: Set<Long>? = null,
    val debtId: String? = null,
    val reportCashflowOnly: Boolean = false,
    val categoryReviewOnly: Boolean = false,
    val spendingTag: SpendingTag? = null,
)

internal fun LedgerEntry.matchesReportScope(
    filter: TransactionFilter, category: Category?, debtSource: Long?, reviewed: Set<Long> = emptySet(),
): Boolean =
    (filter.spendingTag == null || details.spendingTag == filter.spendingTag) &&
        (filter.categoryIds == null || details.categoryId in filter.categoryIds) &&
        (filter.debtId == null || debtRecordId == filter.debtId || id == debtSource) &&
        (!filter.reportCashflowOnly || ReportsAnalyticsEngine.includes(this, category)) &&
        (!filter.categoryReviewOnly || (id !in reviewed && needsCategoryReview(category)))

internal fun LedgerEntry.matchesKeyword(
    keyword: String?,
    accounts: (Long) -> String?,
    categories: (Long) -> String?,
): Boolean {
    if (keyword.isNullOrBlank()) return true
    val category = details.categoryId?.let(categories)
    return sequenceOf(
        details.note, details.title, displayNote(), accounts(details.accountId), details.toAccountId?.let(accounts),
        category, category?.categoryDisplayName(),
    ).any { it?.contains(keyword, ignoreCase = true) == true }
}

data class StoredBudget(val id: Long, val budget: Budget, val createdAt: Instant, val updatedAt: Instant)

data class OpeningWallet(val details: AccountDetails, val openingBalance: Long = 0)

internal data class FinanceSnapshot(
    val accounts: List<Account>,
    val categories: List<Category>,
    val ledger: List<LedgerEntry>,
    val budgets: List<StoredBudget>,
    val templates: List<TransactionTemplate>,
    val debts: List<DebtRecord> = emptyList(),
    val repayments: List<DebtRepayment> = emptyList(),
    val categorization: CategorizationRules = CategorizationRules(),
    val assetBook: AssetBook = AssetBook(),
    val reviewedTransactions: Set<Long> = emptySet(),
    val recurringSeries: List<RecurringSeries> = emptyList(),
    val recurringOccurrences: List<RecurringOccurrence> = emptyList(),
    val transactionIdentities: Map<Long, String> = emptyMap(),
    val addedBudgets: List<app.financialgps.domain.AddedBudget> = emptyList(),
    val pendingStagingCount: Int = 0,
    val walletPreferences: WalletPreferences = WalletPreferences(),
    val recommendLinkedFeatures: Boolean = false,
    val legacyCycleConflict: Pair<app.financialgps.domain.PaydayRule, app.financialgps.domain.PaydayRule>? = null,
)

internal fun App_settings.toDomain() = AppSettings(
    ThemePreference.fromKey(theme_mode), payday_day.toInt(), WeekendAdjustment.valueOf(weekend_adjustment),
    default_privacy_mask != 0L, onboarding_completed != 0L,
    DailyReminderSettings(daily_reminder_enabled != 0L, daily_reminder_hour.toInt(), daily_reminder_minute.toInt(), daily_reminder_skip_if_logged != 0L),
    AccentTheme.fromKey(selected_accent_theme),
)

internal fun Accounts.toDomain() = Account(
    id,
    AccountDetails(
        name, AccountGroup.valueOf(account_group), color_key, icon_key,
        is_excluded != 0L, credit_limit, statement_day?.toInt(), due_day?.toInt(), reminder_enabled != 0L, reminder_days_before.toInt(), WalletCardStyle.fromKey(wallet_card_style),
        credit_type?.let(CreditAccountType::valueOf), account_number, account_holder_name,
    ),
    balance, sort_order, created_at.asInstant(), is_archived == 1L,
)

internal fun Categories.toDomain() =
    Category(id, name, CategoryType.valueOf(type), color_key, icon_key, is_system != 0L, sort_order)

internal fun Transactions.toDomain() = LedgerEntry(
    id,
    TransactionDetails(TransactionType.valueOf(type), amount, account_id, to_account_id, category_id, note, transaction_at.asInstant(),
        admin_fee, rawMerchant = raw_merchant, spendingTag = SpendingTag.fromKey(spending_tag), title = title,
        excludeFromBudget = exclude_from_budget != 0L, addedBudgetId = added_budget_id, recurringId = recurring_id),
    created_at.asInstant(), updated_at.asInstant(), parent_transaction_id?.toLong(), debt_record_id, debt_entry_role?.let(DebtEntryRole::valueOf),
)

internal fun Transaction_templates.toDomain() = TransactionTemplate(
    id, TemplateDetails(name, TransactionType.valueOf(type), amount, account_id, to_account_id, category_id, note, admin_fee), sort_order,
)

internal fun Debt_records.toDomain() = DebtRecord(
    id, DebtDirection.valueOf(direction), counterparty_name, counterparty_normalized, principal_amount, repaid_amount,
    DebtStatus.valueOf(status), wallet_id.toLong(), source_transaction_id?.toLong(), linked_category_id?.toLong(),
    due_date?.let { LocalDate.fromEpochDays(it) }, note, created_at.asInstant(), updated_at.asInstant(),
)

internal fun Debt_repayments.toDomain() = DebtRepayment(
    id, debt_record_id, amount, wallet_id.toLong(), transaction_id?.toLong(), note, paid_at.asInstant(),
)

internal fun BudgetTerms.toSql(queries: FinanceQueries, budgetId: Long, updatedAt: Instant) {
    queries.updateBudgetTerms(baseLimit, rolloverEnabled.toSqlFlag(), updatedAt.toEpochMilliseconds(), budgetId)
}

internal fun FinanceQueries.loadBudget(row: Budgets): StoredBudget {
    val start = LocalDate.parse(row.start_date)
    val schedule = when (BudgetType.valueOf(row.budget_type)) {
        BudgetType.ONE_TIME -> BudgetSchedule.OneTime(DateRange(start, LocalDate.parse(requireNotNull(row.end_date))))
        BudgetType.REPEATED -> BudgetSchedule.Repeated(
            start, CycleFrequency.valueOf(requireNotNull(row.cycle_frequency)), row.custom_days?.toInt(),
            row.payday_day?.let { PaydayRule(it.toInt(), WeekendAdjustment.valueOf(requireNotNull(row.weekend_adjustment))) },
            LocalDate.parse(requireNotNull(row.anchor_date)),
        )
    }
    val revisions = budgetRevisions(row.id).executeAsList().map {
        BudgetRevision(LocalDate.parse(it.effective_on), BudgetTerms(it.limit_amount, it.rollover_enabled != 0L))
    }
    val budget = Budget(row.category_id, schedule, BudgetTerms(row.limit_amount, row.rollover_enabled != 0L), revisions)
    return StoredBudget(row.id, budget, row.created_at.asInstant(), row.updated_at.asInstant())
}

internal fun FinanceQueries.filteredTransactions(
    filter: TransactionFilter, events: List<AssetEvent>? = null,
): List<LedgerEntry> {
    val query = filter.keyword?.trim()?.takeIf { it.isNotEmpty() }
    val saved = transactions(
        filter.period?.start?.databaseBoundary(), filter.period?.endExclusive?.databaseBoundary(),
        filter.accountId, filter.categoryId, null, null,
    ).executeAsList()
    val rows = ledgerEntries(saved, events ?: assetEvents().executeAsList().map(AssetEvents::toEvent))
        .filter { filter.type == null || it.ledgerType == filter.type }
    if (query == null && filter.categoryIds == null && filter.debtId == null && !filter.reportCashflowOnly && !filter.categoryReviewOnly && filter.spendingTag == null) return rows
    val categories = categories().executeAsList().map(Categories::toDomain).associateBy(Category::id)
    val accountNames = if (query == null) emptyMap() else accounts().executeAsList().associate { it.id to it.name }
    val debtSource = filter.debtId?.let { debt(it).executeAsOneOrNull()?.source_transaction_id?.toLongOrNull() }
    val reviewed = if (filter.categoryReviewOnly) reviewedTransactionIds().executeAsList().toSet() else emptySet()
    return rows.filter {
        it.matchesReportScope(filter, categories[it.details.categoryId], debtSource, reviewed) &&
            it.matchesKeyword(query, accountNames::get) { id -> categories[id]?.name }
    }
}

internal fun FinanceQueries.ledgerEntries(rows: List<Transactions>, events: List<AssetEvent>): List<LedgerEntry> {
    val excludedBudgetIds = addedBudgets().executeAsList().filter { it.exclude_from_category_budgets != 0L }
        .mapTo(mutableSetOf()) { it.id.toString() }
    return rows.map { row ->
        row.toDomain().copy(excludedFromCategoryBudgets = row.added_budget_id in excludedBudgetIds)
    }.attachAssetLinks(events)
}

internal fun FinanceQueries.readSettings(): AppSettings = applyFinancialSettings(settings().executeAsOne().toDomain())

internal fun FinanceQueries.writeSettings(settings: AppSettings) = updateSettings(
    settings.themeMode.key, settings.paydayDay.toLong(), settings.weekendAdjustment.name,
    settings.defaultPrivacyMask.toSqlFlag(), settings.onboardingCompleted.toSqlFlag(),
    settings.dailyReminder.enabled.toSqlFlag(), settings.dailyReminder.hour.toLong(), settings.dailyReminder.minute.toLong(),
    settings.dailyReminder.skipIfLogged.toSqlFlag(), settings.accentTheme.key,
)

private fun Long.asInstant() = Instant.fromEpochMilliseconds(this)

// Rows store whole milliseconds. Both half-open bounds round up to the first eligible millisecond.
internal fun Instant.databaseBoundary(): Long {
    val millis = toEpochMilliseconds()
    return if (this > millis.asInstant()) millis + 1 else millis
}
