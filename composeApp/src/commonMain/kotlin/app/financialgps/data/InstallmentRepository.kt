package app.financialgps.data

import app.financialgps.data.sql.FinanceQueries
import app.financialgps.domain.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import okio.ByteString.Companion.encodeUtf8
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
internal class InstallmentRepository(private val store: FinanceStore, private val clock: Clock) {
    fun create(
        details: TransactionDetails, draft: InstallmentDraft, zone: TimeZone,
        allowRuleCategory: Boolean = true, title: String? = null, originId: Long? = null,
    ): String = store.write {
        val now = clock.now()
        require(details.type == TransactionType.EXPENSE) { "Installments require an expense" }
        requireCredit(details.accountId)
        val existing = originId?.let { id ->
            require(installmentOrigin(id.toString()).executeAsOneOrNull() == null) { "This purchase already has an installment plan" }
            requireNotNull(transaction(id).executeAsOneOrNull()).toDomain().also {
                require(it.details.type == TransactionType.EXPENSE && it.details.accountId == details.accountId &&
                    it.parentTransactionId == null && it.debtRole == null && it.details.recurringId == null &&
                    assetLink(id).executeAsOneOrNull() == null && debtsFromTransaction(id.toString()).executeAsList().isEmpty()) {
                    "Choose an original credit purchase"
                }
            }
        }
        val purchase = (existing?.details ?: store.categorization.applyToNewTransaction(this, details, zone, allowRuleCategory))
            .copy(excludeFromBudget = false)
        checkedAddedBudget(purchase, zone)
        require(category(requireNotNull(purchase.categoryId)).executeAsOneOrNull()?.let { it.type == "EXPENSE" && it.is_system == 0L } == true) {
            "Choose an expense category"
        }
        require(draft.monthlyAmount >= installmentPrincipalPerMonth(purchase.amount, draft.tenor)) {
            "The monthly amount must cover the principal"
        }
        require(draft.firstDue >= purchase.transactionAt.toLocalDateTime(zone).date) { "The first payment cannot precede the purchase" }

        val origin = with(store) {
            if (existing == null) insertLedger(purchase, now).also {
                store.categorization.recordTransactionConfirmation(this@write, purchase, now)
            } else existing.id.also { updateLedger(it, purchase, now) }
        }
        val series = RecurringSeries(
            id = Uuid.random().toString(),
            title = title?.trim()?.takeIf(String::isNotEmpty) ?: purchase.title?.takeIf(String::isNotBlank)
                ?: purchase.note?.takeIf(String::isNotBlank) ?: "Installment purchase",
            matchedRawName = null,
            type = TransactionType.EXPENSE,
            amount = draft.monthlyAmount,
            walletId = purchase.accountId,
            categoryId = purchase.categoryId,
            schedule = RecurringSchedule(RecurringCadence.MONTHLY,
                dayOfMonth = draft.nominalDay),
            nextNominal = draft.firstDue,
            notes = purchase.note,
            installment = InstallmentProgress(purchase.amount, draft.tenor, originTransactionId = origin),
        )
        with(store.recurring) { persist(series, now) }
        series.id
    }

    fun edit(id: String, title: String, monthly: Long) = store.write {
        val plan = installment(id)
        val terms = checkNotNull(plan.installment)
        require(plan.status != RecurringStatus.COMPLETED && title.isNotBlank() && monthly >= terms.principalPerMonth) {
            "Enter a title and a monthly amount that covers the principal"
        }
        with(store.recurring) { persist(plan.copy(title = title.trim(), amount = monthly), clock.now()) }
    }

    fun pay(id: String, sourceId: Long, early: Boolean, zone: TimeZone, expectedPaid: Int? = null): Long? = store.write {
        val plan = installment(id)
        val progress = checkNotNull(plan.installment)
        require(plan.status == RecurringStatus.ACTIVE) { "This plan is not active" }
        require(expectedPaid == null || expectedPaid == progress.paid) { "The plan changed. Review the next payment." }
        val source = with(store) { requireActiveAccount(sourceId) }
        require(source.details.group.isCashAccount) { "Choose a cash, bank, or e-wallet account" }
        requireCredit(plan.walletId)
        val now = clock.now()
        val payment = progress.nextPayment(plan.amount, early)
        val detail = when {
            payment.principal > 0 -> TransactionDetails(TransactionType.TRANSFER, payment.principal, source.id,
                toAccountId = plan.walletId, note = plan.title, transactionAt = now, adminFee = payment.fee,
                title = plan.title, excludeFromBudget = true, recurringId = id)
            payment.fee > 0 -> TransactionDetails(TransactionType.EXPENSE, payment.fee, source.id,
                categoryId = ADMIN_FEE_CATEGORY, note = plan.title, transactionAt = now, title = plan.title,
                excludeFromBudget = true, recurringId = id)
            else -> null
        }
        val paid = if (early) progress.tenor else progress.paid + 1
        val paymentId = detail?.let {
            with(store) {
                val record = recordLedgerTransaction(it, now, zone).first()
                setLedgerIdentity(paymentIdentity(id, progress.paid + 1), record)
                setInstallmentPayment(progress.paid + 1L, paid.toLong(), plan.nextNominal.dateEpoch(), record)
                record
            }
        }
        with(store.recurring) {
            persist(plan.copy(
                installment = progress.copy(paid = paid),
                status = if (paid == progress.tenor) RecurringStatus.COMPLETED else RecurringStatus.ACTIVE,
                lastPaid = now.toLocalDateTime(zone).date,
                nextNominal = plan.schedule.next(plan.nextNominal),
            ), now)
        }
        paymentId
    }

    /** Resolve overlapping payments from offline devices before the ledger balance is rebuilt. */
    fun reconcile(queries: FinanceQueries, now: Instant) = with(queries) {
        for (row in recurringSeries().executeAsList().filter { it.schedule_type == "INSTALLMENT" }) {
            val series = row.asRecurring()
            val plan = checkNotNull(series.installment)
            val payments = installmentPayments(series.id).executeAsList()
            var covered = 0
            var lastDue: kotlinx.datetime.LocalDate? = null
            for (entry in payments) {
                val number = checkNotNull(entry.installment_payment_number).toInt()
                if (number <= covered || number > plan.tenor) {
                    deleteTransaction(entry.id)
                    continue
                }
                covered = (entry.installment_payment_end?.toInt() ?: number).coerceAtMost(plan.tenor)
                lastDue = entry.installment_due_epoch?.dateKey()
            }
            // Zero-principal installments can have no ledger movement. Keep their recorded progress.
            val hasUnpostedZeroPayments = covered < plan.paid && plan.copy(paid = covered).remaining == 0L
            val next = lastDue?.let(series.schedule::next)
            if (next != null && (covered != plan.paid || next != series.nextNominal) && !hasUnpostedZeroPayments) {
                val state = when {
                    covered == plan.tenor -> RecurringStatus.COMPLETED
                    series.status == RecurringStatus.COMPLETED -> RecurringStatus.ACTIVE
                    else -> series.status
                }
                with(store.recurring) {
                    persist(series.copy(installment = plan.copy(paid = covered), status = state,
                        nextNominal = next), now)
                }
            }
        }
    }

    private fun FinanceQueries.requireCredit(id: Long) = with(store) {
        requireActiveAccount(id).also {
            require(it.details.group == AccountGroup.CREDIT_CARD) { "Choose a Credit or PayLater account" }
        }
    }

    private fun FinanceQueries.installment(id: String): RecurringSeries =
        requireNotNull(recurringSeriesById(id).executeAsOneOrNull()?.asRecurring()?.takeIf { it.installment != null })
}

private fun paymentIdentity(planId: String, number: Int): String {
    val hash = "installment:$planId:$number".encodeUtf8().sha256().hex()
    return "${hash.take(8)}-${hash.substring(8, 12)}-8${hash.substring(13, 16)}-8${hash.substring(17, 20)}-${hash.substring(20, 32)}"
}
