package app.financialgps.automation

import app.financialgps.domain.Account
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AccountMatcher
import app.financialgps.domain.Category
import app.financialgps.domain.DebtDirection
import app.financialgps.domain.SavingsAsset
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import app.financialgps.sync.constantTimeEqual
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

internal data class StagingDraft(
    val id: String,
    val source: AutomationSource,
    val sourceApp: String?,
    val raw: String,
    val hash: String,
    val type: DraftType,
    val amount: Long,
    val eventAt: Instant,
    val createdAt: Instant,
    val adminFee: Long = 0,
    val from: Long? = null,
    val to: Long? = null,
    val pocket: String? = null,
    val category: Long? = null,
    val excludeFromBudget: Boolean = false,
    val direction: DebtDirection? = null,
    val person: String? = null,
    val lent: Long = 0,
    val merchant: String? = null,
    val note: String? = null,
    val confidence: Double = 0.0,
    val tier: ClassifierTier = ClassifierTier.DETERMINISTIC_RULE,
    val due: LocalDate? = null,
    val budget: String? = null,
    val recurring: String? = null,
    val occurrence: String? = null,
    val status: StagingStatus = StagingStatus.PENDING,
    val reviewReason: String? = null,
) {
    val wallet get() = if (type == DraftType.INCOME || type == DraftType.DEBT && direction == DebtDirection.BORROW) to else from
    val ledgerType get() = TransactionType.entries.firstOrNull { it.name == type.name }

    fun ledgerDetails(): TransactionDetails? {
        val transactionType = ledgerType ?: return null
        val walletId = wallet ?: return null
        if (amount <= 0 || adminFee < 0 || adminFee > Long.MAX_VALUE - amount) return null
        if (transactionType == TransactionType.TRANSFER && (to == null || to == walletId)) return null
        if (transactionType != TransactionType.TRANSFER && category == null) return null
        return TransactionDetails(transactionType, amount, walletId,
            toAccountId = to.takeIf { transactionType == TransactionType.TRANSFER },
            categoryId = category.takeUnless { transactionType == TransactionType.TRANSFER },
            note = note, transactionAt = eventAt, adminFee = adminFee.takeIf { transactionType == TransactionType.TRANSFER } ?: 0,
            rawMerchant = merchant, title = merchant, excludeFromBudget = excludeFromBudget, addedBudgetId = budget)
    }

    fun isComplete(directory: AutomationDirectory): Boolean {
        if (amount <= 0 || directory.wallet(wallet) == null) return false
        return when (type) {
            DraftType.DEBT -> direction != null && !person.isNullOrBlank()
            DraftType.SAVINGS_TOPUP -> directory.pockets.any { it.id == pocket } &&
                directory.wallet(from)?.let { it.details.group != AccountGroup.CREDIT_CARD && it.balance >= amount } == true
            DraftType.TRANSFER -> ledgerDetails() != null && directory.wallet(to) != null
            else -> ledgerDetails() != null && directory.categories.any { it.id == category && it.type.name == type.name } &&
                lent <= amount && (lent == 0L || !person.isNullOrBlank())
        }
    }
}

internal data class AutomationDirectory(
    val wallets: List<AutomationWallet>,
    val categories: List<Category>,
    val pockets: List<SavingsAsset>,
) {
    val activeWallets get() = wallets.filterNot { it.account.isArchived }
    fun wallet(id: Long?) = activeWallets.firstOrNull { it.account.id == id }?.account

    fun resolveWallet(id: String?, name: String?, number: String?): Long? {
        val active = activeWallets
        return active.singleOrNull { id != null && it.key == id }?.account?.id
            ?: active.singleOrNull { name != null && it.account.details.name.equals(name.trim(), true) }?.account?.id
            ?: number?.let { AccountMatcher.match(it, name, active.map(AutomationWallet::account))?.id }
    }
}

internal data class AutomationWallet(val account: Account, val key: String)

internal data class AutomationSettings(
    val enabled: Boolean,
    val trusted: Boolean,
    val maxAmount: Long,
    val retentionDays: Long,
    val localKey: String?,
    val voiceEngine: String,
    val silenceMillis: Long,
    val voiceAutoConfirm: Boolean,
    val captureNotifications: Boolean = true,
) {
    fun permits(amount: Long) = enabled && trusted && amount > 0 && (maxAmount == 0L || amount <= maxAmount)

    fun accepts(candidate: String?): Boolean {
        val key = localKey ?: return false
        if (candidate == null || candidate.length != key.length || !candidate.startsWith("bb_")) return false
        return constantTimeEqual(key, candidate)
    }
}
