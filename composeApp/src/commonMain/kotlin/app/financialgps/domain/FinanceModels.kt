package app.financialgps.domain

import kotlin.time.Instant

enum class AccountGroup { CASH, BANK, E_WALLET, SAVINGS, CREDIT_CARD }
enum class CreditAccountType { CREDIT_CARD, PAY_LATER }
enum class CategoryType { EXPENSE, INCOME, SYSTEM }
@kotlinx.serialization.Serializable
enum class TransactionType { EXPENSE, INCOME, TRANSFER }

enum class SafeToSpendMethod { AVAILABLE_CASH, BUDGET_BASED }

data class AppSettings(
    val themeMode: ThemePreference = ThemePreference.SYSTEM,
    val paydayDay: Int = 1,
    val weekendAdjustment: WeekendAdjustment = WeekendAdjustment.EXACT_DATE,
    val defaultPrivacyMask: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val dailyReminder: DailyReminderSettings = DailyReminderSettings(),
    val accentTheme: AccentTheme = AccentTheme.CLASSIC_PERIWINKLE,
    val paydayConfigured: Boolean = true,
    val paydayInvalid: Boolean = false,
    val spendingMethod: SafeToSpendMethod? = SafeToSpendMethod.AVAILABLE_CASH,
) {
    init { require(paydayDay in 1..31) }

    val paydayRule: PaydayRule get() = PaydayRule(paydayDay, weekendAdjustment)
}

data class AccountDetails(
    val name: String,
    val group: AccountGroup,
    val colorKey: String = "indigo",
    val iconKey: String = "wallet",
    val isExcluded: Boolean = false,
    val creditLimit: Long? = null,
    val statementDay: Int? = null,
    val dueDay: Int? = null,
    val reminderEnabled: Boolean = true,
    val reminderDaysBefore: Int = 3,
    val cardStyle: WalletCardStyle? = null,
    val creditType: CreditAccountType? = null,
    val accountNumber: String? = null,
    val accountHolderName: String? = null,
) {
    init {
        require(name.isNotBlank())
        require(creditLimit == null || creditLimit > 0)
        require(statementDay == null || statementDay in 1..31)
        require(dueDay == null || dueDay in 1..31)
        require(reminderDaysBefore in billReminderLeadTimes)
        require(group == AccountGroup.CREDIT_CARD ||
            (creditLimit == null && statementDay == null && dueDay == null && creditType == null))
    }
}

data class Account(
    val id: Long,
    val details: AccountDetails,
    val balance: Long,
    val sortOrder: Long,
    val createdAt: Instant,
    val isArchived: Boolean = false,
)

data class Category(
    val id: Long,
    val name: String,
    val type: CategoryType,
    val colorKey: String,
    val iconKey: String,
    val isSystem: Boolean,
    val sortOrder: Long,
) {
    val isHidden: Boolean get() = type == CategoryType.SYSTEM
}

data class TransactionDetails(
    val type: TransactionType,
    val amount: Long,
    val accountId: Long,
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val note: String? = null,
    val transactionAt: Instant,
    val adminFee: Long = 0,
    val rawMerchant: String? = null,
    val spendingTag: SpendingTag? = null,
    val title: String? = null,
    val excludeFromBudget: Boolean = false,
    val addedBudgetId: String? = null,
    val recurringId: String? = null,
) {
    init {
        require(amount > 0)
        require(spendingTag == null || type == TransactionType.EXPENSE)
        require(adminFee >= 0 && (type == TransactionType.TRANSFER || adminFee == 0L))
        require(adminFee <= Long.MAX_VALUE - amount) { "Amount plus fee exceeds the supported IDR range" }
        requireTransactionRoute(type, accountId, toAccountId, categoryId)
    }

    internal fun effectOn(account: Long): Long = when {
        toAccountId == account -> amount
        accountId != account -> 0L
        type == TransactionType.INCOME -> amount
        else -> -amount
    }
}

data class LedgerEntry(
    val id: Long,
    val details: TransactionDetails,
    val createdAt: Instant = details.transactionAt,
    val updatedAt: Instant = createdAt,
    val parentTransactionId: Long? = null,
    val debtRecordId: String? = null,
    val debtRole: DebtEntryRole? = null,
    val assetId: String? = null,
    val isAssetTransfer: Boolean = false,
    val nonCashAssetProfit: Boolean = false,
    val excludedFromCategoryBudgets: Boolean = false,
) {
    val countsAsDebtMovement: Boolean get() = debtRole != null && debtRole != DebtEntryRole.WRITE_OFF_EXPENSE
    val ledgerType: TransactionType get() = if (isAssetTransfer) TransactionType.TRANSFER else details.type

    internal fun effectOn(account: Long): Long =
        if (debtRole == DebtEntryRole.WRITE_OFF_EXPENSE || nonCashAssetProfit) 0 else details.effectOn(account)
}

data class TemplateDetails(
    val name: String,
    val type: TransactionType,
    val amount: Long?,
    val accountId: Long,
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val note: String? = null,
    val adminFee: Long = 0,
) {
    init {
        require(name.isNotBlank())
        require(amount == null || amount > 0)
        require(adminFee >= 0 && (type == TransactionType.TRANSFER || adminFee == 0L))
        require(amount == null || adminFee <= Long.MAX_VALUE - amount)
        requireTransactionRoute(type, accountId, toAccountId, categoryId)
    }
}

data class TransactionTemplate(val id: Long, val details: TemplateDetails, val sortOrder: Long)

internal fun requireTransactionRoute(type: TransactionType, accountId: Long, toAccountId: Long?, categoryId: Long?) {
    if (type == TransactionType.TRANSFER) {
        require(toAccountId != null && toAccountId != accountId && categoryId == null)
    } else {
        require(toAccountId == null && categoryId != null)
    }
}

internal fun addIdr(left: Long, right: Long): Long {
    val result = left + right
    check(((left xor result) and (right xor result)) >= 0) { "Rupiah total exceeds Long range" }
    return result
}

internal fun subtractIdr(left: Long, right: Long): Long {
    val result = left - right
    check(((left xor right) and (left xor result)) >= 0) { "Rupiah total exceeds Long range" }
    return result
}
