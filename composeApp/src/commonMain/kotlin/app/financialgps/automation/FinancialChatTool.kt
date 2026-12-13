package app.financialgps.automation

internal enum class FinancialTopic {
    SAFE_TO_SPEND, WHAT_IF_PURCHASE, SPENDING_DIAGNOSIS, BUDGET_STATUS,
    WALLET_BALANCES, NET_WORTH, DEBTS_AND_BILLS, UPCOMING_RECURRING,
}

internal enum class FinancialPeriod { TODAY, THIS_WEEK, THIS_MONTH, THIS_CYCLE }
internal enum class TransactionAction { EXPENSE, INCOME, TRANSFER, DEBT, SAVINGS_TOPUP, SPLIT_EXPENSE, DEBT_REPAYMENT }
internal enum class PlanningKind { CATEGORY_BUDGET, EVENT_BUDGET, CATEGORY_RULE, MERCHANT_AUTO_POST }
internal enum class PlanningCycle { MONTHLY, WEEKLY, PAYDAY, ONE_TIME }

internal sealed interface FinancialChatTool {
    data class Insight(
        val topic: FinancialTopic,
        val period: FinancialPeriod = FinancialPeriod.THIS_CYCLE,
        val categoryHint: String? = null,
        val hypotheticalAmount: Long? = null,
    ) : FinancialChatTool

    data class Reply(val message: String, val needsClarification: Boolean) : FinancialChatTool
}

internal sealed interface FinancialProposal : FinancialChatTool {
    data class Transaction(
        val action: TransactionAction,
        val amount: Long,
        val walletId: Long? = null,
        val toWalletId: Long? = null,
        val pocketId: String? = null,
        val categoryId: Long? = null,
        val adminFee: Long = 0,
        val merchant: String? = null,
        val counterparty: String? = null,
        val lentAmount: Long = 0,
        val direction: app.financialgps.domain.DebtDirection? = null,
        val note: String? = null,
    ) : FinancialProposal

    data class Plan(
        val kind: PlanningKind,
        val titleOrKeyword: String,
        val amountLimit: Long = 0,
        val categoryId: Long? = null,
        val cycle: PlanningCycle = PlanningCycle.PAYDAY,
    ) : FinancialProposal
}
