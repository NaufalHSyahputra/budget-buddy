package app.financialgps.data

import app.financialgps.automation.*
import app.financialgps.data.sql.App_settings
import app.financialgps.data.sql.FinanceQueries
import app.financialgps.data.sql.Staging_transactions
import app.financialgps.domain.AccountMatcher
import app.financialgps.domain.AssetType
import app.financialgps.domain.CategorizationInput
import app.financialgps.domain.DebtDirection
import app.financialgps.domain.OccurrenceStatus
import app.financialgps.domain.RecurringItem
import app.financialgps.domain.SmartCategorizationEngine
import app.financialgps.domain.TransactionDetails
import app.financialgps.domain.TransactionType
import app.financialgps.receipts.ParsedReceipt
import app.financialgps.sync.SyncSecretStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.TimeSource
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal data class AutomationInboxState(
    val drafts: List<StagingDraft>,
    val directory: AutomationDirectory,
    val settings: AutomationSettings,
    val trustedMerchants: Map<String, Boolean>,
    val monitoredApps: Map<String, MonitoredApp>,
)

internal data class MonitoredApp(val walletId: Long?, val name: String)

internal enum class IngestionIssue { MODEL_NO_RESULT, MODEL_FAILED, AUTO_POST_FAILED }

internal class InMemoryAutomationKeys : SyncSecretStorage {
    private var value: String? = null
    override suspend fun load() = value
    override suspend fun save(value: String?) { this.value = value }
}

@OptIn(ExperimentalUuidApi::class)
internal class AutomationIngestionEngine(
    private val store: FinanceStore,
    private val clock: Clock,
    private val keyStorage: SyncSecretStorage,
) {
    private val keyLock = Mutex()
    private val credential = MutableStateFlow<Pair<String, String>?>(null)

    fun observe() = combine(store.revision, credential) { _, _ -> withContext(storageDispatcher) { snapshot() } }
    private fun FinanceQueries.automationSettings() = settings().executeAsOne().toAutomationSettings(
        credential.value?.takeIf { it.first == automationDatabaseIdentity().executeAsOne() }?.second,
    )
    fun snapshot() = store.read {
        AutomationInboxState(
            pendingStagingTransactions().executeAsList().map(Staging_transactions::toDraft),
            directory(), automationSettings(),
            merchantMemories().executeAsList().associate { it.normalized_merchant to (it.auto_post_enabled == 1L) },
            monitoredApps().executeAsList().associate { it.package_name to MonitoredApp(it.wallet_id, it.app_name) },
        )
    }

    suspend fun prune() {
        store.write {
            val settings = automationSettings()
            pruneStagingTransactions(clock.now().toEpochMilliseconds() - settings.retentionDays * RECURRING_WINDOW_MS)
        }
    }

    suspend fun key(regenerate: Boolean = false): String = keyLock.withLock {
        val database = store.syncIdentity().database
        val cached = credential.value?.takeIf { it.first == database }?.second
        if (!regenerate && cached != null) return@withLock cached
        val saved = if (regenerate) null else keyStorage.load()
            ?.takeIf { it.substringBefore(':') == database }?.substringAfter(':')
        val key = saved?.takeIf { it.startsWith("bb_") } ?: newKey().also { keyStorage.save("$database:$it") }
        credential.value = database to key
        key
    }

    suspend fun loadKey() {
        try {
            key()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Secure storage failure leaves link posting disabled while manual review stays available.
        }
    }

    fun updateSettings(edit: (AutomationSettings) -> AutomationSettings) = store.write {
        val next = edit(automationSettings())
        require(next.maxAmount >= 0 && next.retentionDays in 1..3650 && next.silenceMillis in 1000..3000)
        updateAutomationSettings(next.enabled.flag(), next.trusted.flag(), next.maxAmount, next.retentionDays,
            next.voiceEngine, next.silenceMillis, next.voiceAutoConfirm.flag(), next.captureNotifications.flag())
    }

    fun setMerchantTrust(merchant: String, enabled: Boolean) = store.write {
        trustMerchant(enabled.flag(), clock.now().toEpochMilliseconds(), merchant)
    }

    fun setMonitoredApp(packageName: String, enabled: Boolean, wallet: Long? = null, appName: String = "") = store.write {
        require(packageName.length in 1..255 && packageName.all { it.isLetterOrDigit() || it == '_' || it == '.' })
        if (enabled) {
            require(wallet == null || directory().wallet(wallet) != null)
            monitorApp(packageName, wallet, appName.trim().take(120).ifBlank {
                monitoredApp(packageName).executeAsOneOrNull()?.app_name.orEmpty()
            })
        } else unmonitorApp(packageName)
    }

    fun isMonitoring(packageName: String) = store.read {
        automationSettings().let { it.enabled && it.captureNotifications } && readSettings().onboardingCompleted &&
            monitoredApp(packageName).executeAsOneOrNull() != null
    }

    suspend fun voice(text: String, zone: TimeZone, model: LocalSlmEngine): List<StagingDraft> {
        val parts = SpokenIndonesianNormalizer.split(text.take(1000))
        return parts.mapNotNull {
            ingestWithAi(AutomationSource.VOICE, ProgrammableTransactionPayload(rawText = it, source = "voice_stt"),
                model, zone, voiceAutoPost = parts.size == 1)
        }
    }

    suspend fun ingestWithAi(
        source: AutomationSource, payload: ProgrammableTransactionPayload, model: LocalSlmEngine, zone: TimeZone,
        voiceAutoPost: Boolean = false,
        onIssue: (IngestionIssue) -> Unit = {},
        canCapture: () -> Boolean = { true },
    ): StagingDraft? {
        if (!canCapture()) return null
        if (payload.autoPost && (source.isStructured || source == AutomationSource.URI_INGEST)) loadKey()
        val text = payload.rawText?.redactAutomationKeys()?.trim()?.take(1000)
        if (source.isStructured || payload.validationError != null || !model.isSupported || text.isNullOrEmpty()) {
            return ingest(source, payload, allowVoiceAutoPost = voiceAutoPost, zone = zone, onIssue = onIssue, canCapture = canCapture)
        }
        val directory = store.read {
            val settings = automationSettings()
            if (!settings.enabled || !readSettings().onboardingCompleted ||
                source == AutomationSource.NOTIFICATION && (!settings.captureNotifications || monitoredApp(payload.source.orEmpty()).executeAsOneOrNull() == null)) null
            else directory()
        } ?: return null
        val now = clock.now()
        val blank = StagingDraft("", source, payload.source, text, "", DraftType.EXPENSE, 0, now, now)
        val deterministic = rawAutomationDraft(blank, directory, null, zone) ?: return null
        if (deterministic.isComplete(directory)) {
            return ingest(source, payload, allowVoiceAutoPost = voiceAutoPost, zone = zone, onIssue = onIssue, canCapture = canCapture)
        }
        val catalog = AutomationToolCatalog(directory)
        val prompt = catalog.prompt(text)
        val output = try {
            withTimeoutOrNull(10_000) {
                val start = TimeSource.Monotonic.markNow()
                val first = model.complete(prompt, catalog.grammar(queryFirst = true), 10_000)?.let(catalog::parse)
                when (first) {
                    AutomationTool.Ignore -> first
                    is AutomationTool.Query -> {
                        val matches = recentCandidateSummary(first, now)
                        val remaining = 10_000 - start.elapsedNow().inWholeMilliseconds
                        if (remaining <= 0) null else model.complete("$prompt\nRecent matching records: $matches\nChoose a draft or ignore.",
                            catalog.grammar(queryFirst = false), remaining)?.let(catalog::parse)
                    }
                    else -> null
                }
            }.also { if (it == null) onIssue(IngestionIssue.MODEL_NO_RESULT) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            onIssue(IngestionIssue.MODEL_FAILED)
            null
        }
        return if (output == AutomationTool.Ignore && deterministic.amount <= 0) null else ingest(
            source, payload, allowVoiceAutoPost = voiceAutoPost, zone = zone, suggested = (output as? AutomationTool.Draft)?.value, onIssue = onIssue, canCapture = canCapture,
        )
    }

    private fun recentCandidateSummary(query: AutomationTool.Query, now: Instant): String = store.read {
        val end = now.toEpochMilliseconds()
        val start = end - query.minutes * 60_000
        fun close(value: Long) = kotlin.math.abs(value - query.amount) <= query.tolerance
        val posted = automationLedgerAround(start, end).executeAsList().count { close(it.amount) }
        val staged = stagingTransactionsAround(start, end).executeAsList().count { close(it.amount) }
        val recurring = recurringSeries().executeAsList().count { it.status == "ACTIVE" && close(it.amount_idr) }
        "$posted posted, $staged staged, $recurring active recurring schedules"
    }

    fun ingest(
        source: AutomationSource,
        payload: ProgrammableTransactionPayload,
        allowVoiceAutoPost: Boolean = false,
        zone: TimeZone = TimeZone.currentSystemDefault(),
        suggested: ToolDraft? = null,
        receipt: ParsedReceipt? = null,
        onIssue: (IngestionIssue) -> Unit = {},
        canCapture: () -> Boolean = { true },
    ): StagingDraft? {
        val request = CaptureRequest(source, payload, zone, allowVoiceAutoPost, suggested, receipt)
        var autoPostAttempted = false
        return try {
            store.write {
                if (!canCapture()) return@write null
                capture(request, allowAutomatic = true) { autoPostAttempted = true }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (!autoPostAttempted) throw failure
            onIssue(IngestionIssue.AUTO_POST_FAILED)
            store.write { if (canCapture()) capture(request, allowAutomatic = false) else null }
        }
    }

    private data class CaptureRequest(
        val source: AutomationSource,
        val payload: ProgrammableTransactionPayload,
        val zone: TimeZone,
        val allowVoiceAutoPost: Boolean = false,
        val suggested: ToolDraft? = null,
        val receipt: ParsedReceipt? = null,
        val statement: StatementCapture? = null,
    )

    private data class CapturePlan(
        val draft: StagingDraft,
        val decision: AutomationPostingDecision,
        val mergedDraftId: String?,
        val fingerprint: String?,
        val draftsRequiringReview: List<String>,
    )

    private fun FinanceQueries.capture(
        request: CaptureRequest,
        allowAutomatic: Boolean,
        onAutoPost: () -> Unit = {},
    ): StagingDraft? {
        val settings = automationSettings()
        if (!settings.enabled || !readSettings().onboardingCompleted) return null
        val monitored = if (request.source == AutomationSource.NOTIFICATION) {
            if (!settings.captureNotifications) return null
            monitoredApp(request.payload.source.orEmpty()).executeAsOneOrNull() ?: return null
        } else null
        val now = clock.now()
        pruneStagingTransactions(now.toEpochMilliseconds() - settings.retentionDays * RECURRING_WINDOW_MS)

        val plan = planCapture(request, settings, monitored?.wallet_id, now, allowAutomatic) ?: return null
        val draft = plan.draft
        insert(draft)
        plan.fingerprint?.let { rememberCaptureFingerprint(it) }
        draft.reviewReason?.let { reason -> plan.draftsRequiringReview.forEach { markStagingForReview(reason, it) } }
        plan.mergedDraftId?.let { dismiss(it, "Merged into transfer") }
        return when (val decision = plan.decision) {
            is AutomationPostingDecision.Duplicate -> {
                dismiss(draft.id, decision.reason)
                draft.copy(status = StagingStatus.DISMISSED)
            }
            AutomationPostingDecision.NeedsReview -> draft
            AutomationPostingDecision.ReadyToPost -> {
                onAutoPost()
                post(draft, now, request.zone, StagingStatus.AUTO_POSTED)
                draft.copy(status = StagingStatus.AUTO_POSTED)
            }
        }
    }

    /** Reads current ledger evidence while the caller holds the write transaction. */
    private fun FinanceQueries.planCapture(
        request: CaptureRequest,
        settings: AutomationSettings,
        monitoredWallet: Long?,
        now: Instant,
        allowAutomatic: Boolean,
    ): CapturePlan? {
        val (source, payload, zone, allowVoiceAutoPost, suggested, receipt, statement) = request
        val nowMs = now.toEpochMilliseconds()
        val directory = directory()
        val raw = payload.rawText?.redactAutomationKeys()?.trim()?.take(1000)
            ?: Json.encodeToString(ProgrammableTransactionPayload.serializer(), payload.withoutCredentials()).redactAutomationKeys()
        if (raw.isBlank()) return null
        val structured = source.isStructured
        val uri = structured || source == AutomationSource.URI_INGEST
        val parsedDate = parseTransactionDate(payload.transactionDate, zone)
        val validation = payload.validationError ?: if (uri) {
            validateStructuredLink(payload, parsedDate, directory)
        } else null
        val requestFingerprint = payload.requestId?.takeIf { uri && validAutomationRequestId(it) }
            ?.let { "uri-request\u0000$it".encodeUtf8().sha256().hex() }
        if (requestFingerprint != null && captureFingerprintSeen(requestFingerprint).executeAsOne()) return null
        val fingerprint = statement?.key ?: if (uri && payload.autoPost && validation == null && settings.accepts(payload.token)) {
            requestFingerprint
        } else if (source == AutomationSource.NOTIFICATION && parsedDate != null) {
            val key = payload.notificationKey
            Json.encodeToString(listOf(source.name, payload.source.orEmpty(), parsedDate.toEpochMilliseconds().toString(),
                if (key == null) "text" else "key", key ?: raw)).encodeUtf8().sha256().hex()
        } else null
        if (fingerprint != null && fingerprint != requestFingerprint && captureFingerprintSeen(fingerprint).executeAsOne()) return null
        val initial = StagingDraft(Uuid.random().toString(), source, payload.source?.redactAutomationKeys()?.take(128),
            raw, "", DraftType.EXPENSE, 0, parsedDate ?: now, now)
        val resolved = if (receipt != null) initial.copy(
            type = DraftType.valueOf(receipt.type.name), amount = receipt.amount ?: 0,
            adminFee = receipt.adminFee.takeIf { receipt.type == TransactionType.TRANSFER } ?: 0,
            from = receipt.accountId.takeUnless { receipt.type == TransactionType.INCOME },
            to = if (receipt.type == TransactionType.INCOME) receipt.accountId else receipt.toAccountId,
            category = (receipt.rememberedCategoryId ?: receipt.categoryId)?.takeIf { id ->
                directory.categories.any { it.id == id && it.type.name == receipt.type.name }
            },
            merchant = receipt.title ?: receipt.merchantName, note = receipt.note, eventAt = receipt.at,
            confidence = if (receipt.warning == null) 0.85 else 0.0,
        ) else if (statement != null) initial.copy(
            type = statement.type, amount = statement.amount, merchant = statement.description,
            from = statement.wallet.takeIf { statement.type == DraftType.EXPENSE },
            to = statement.wallet.takeIf { statement.type == DraftType.INCOME }, confidence = 0.85,
        ) else if (structured || validation != null) fromPayload(initial, payload, directory)
            else rawAutomationDraft(initial, directory, monitoredWallet, zone)
                ?.let { if (suggested != null && !it.isComplete(directory)) suggested.applyTo(it) else it }
        resolved ?: return null

        val seed = if (fingerprint == null) listOf(source.name, initial.sourceApp.orEmpty(),
            raw.lowercase().replace(Regex("\\s+"), " ")).joinToString("\u001f") else null
        val bucket = nowMs / TRANSFER_WINDOW_MS
        val repeated = seed != null && (bucket - 1..bucket).any {
            replayedStagingTransaction(automationHash(seed, resolved.amount, it), nowMs - REPLAY_WINDOW_MS).executeAsOne()
        }
        if (repeated && (uri || source == AutomationSource.NOTIFICATION)) return null
        val hash = fingerprint ?: automationHash(checkNotNull(seed), resolved.amount, bucket)
        val uncertainVoice = if (source == AutomationSource.VOICE) {
            val numbers = financialNumbers(raw)
            val amounts = numbers.filter { it > 0 }.toSet()
            val hasTransferFee = resolved.type == DraftType.TRANSFER && resolved.adminFee > 0 &&
                amounts == setOf(resolved.amount, resolved.adminFee)
            SpokenIndonesianNormalizer.hasUnresolvedAmount(raw) || numbers.any { it < 0 } ||
                (amounts.size > 1 && !hasTransferFee)
        } else false

        val (categorized, trustedMerchant) = categorize(
            if (uncertainVoice) resolved.copy(hash = hash, amount = 0, adminFee = 0)
            else resolved.copy(hash = hash), directory, zone,
        )
        val ruleDraft = if (source == AutomationSource.NOTIFICATION) {
            val alertNote = resolved.note
            categorized.copy(note = categorized.note?.takeUnless { it == alertNote }
                ?.let { text -> if (alertNote == null) text else text.removePrefix("$alertNote · ") })
        } else categorized
        val recurring = recurringMatch(ruleDraft, zone)
        val reason = validation ?: ruleDraft.reviewReason ?: when {
            uncertainVoice -> "Check the spoken amount"
            source == AutomationSource.NOTIFICATION && ruleDraft.tier == ClassifierTier.LOCAL_SLM -> "Check the suggested wallet and transaction type"
            repeated -> "Similar capture needs review"
            statement != null || !payload.autoPost || !uri -> null
            !ruleDraft.isComplete(directory) -> "Review the wallet, category, and amount"
            !settings.accepts(payload.token) -> "This link needs a valid automation key"
            requestFingerprint == null -> "This link needs a request ID to post automatically"
            !settings.permits(ruleDraft.amount) -> "This transaction exceeds your automatic posting settings"
            !structured && !trustedMerchant -> "Review this transaction before posting"
            else -> null
        }
        val candidate = ruleDraft.copy(recurring = recurring?.series?.id, occurrence = recurring?.occurrence?.id,
            reviewReason = reason, confidence = if (reason == null) ruleDraft.confidence else 0.0)
        val at = candidate.eventAt.toEpochMilliseconds()
        val nearby = stagingTransactionsAround(at - TRANSFER_WINDOW_MS, at + TRANSFER_WINDOW_MS)
            .executeAsList().map(Staging_transactions::toDraft)
        val evidence = candidate.notificationEvidence(payload.notificationKey)
        val possibleDuplicates = similarCrossSourceCaptures(evidence, nearby)
        val recurringAlreadyPaid = recurring?.occurrence?.status == OccurrenceStatus.PAID
        val hasPossibleDuplicate = duplicateEvidence(evidence, nearby, recurring).isNotEmpty()
        val pairable = reason == null || reason == notificationTransferReview
        val pairs = if (!structured && statement == null && pairable && recurring == null && !hasPossibleDuplicate) nearby.asSequence()
            .filter { it.status == StagingStatus.PENDING && (it.reviewReason == null || it.reviewReason == notificationTransferReview) &&
                it.occurrence == null && !it.source.isStructured }
            .mapNotNull { previous -> transferPair(candidate, previous, directory)?.let { previous to it } }
            .toList() else emptyList()
        val pair = pairs.singleOrNull()
        val (reviewReason, draftsRequiringReview) = when {
            hasPossibleDuplicate -> possibleDuplicateReason to possibleDuplicates
            pairs.size > 1 -> "Multiple possible transfer matches" to pairs.map { it.first }
            else -> null to emptyList()
        }

        val final = if (reviewReason == null) (pair?.second?.copy(reviewReason = null) ?: candidate).notificationEvidence(payload.notificationKey)
            else evidence.copy(reviewReason = reason ?: reviewReason, confidence = 0.0)
        val duplicateReason = when {
            recurringAlreadyPaid && !candidate.isPaymentCapture -> "Already recorded by recurring schedule"
            else -> null
        }
        val decision = decideAutomationPosting(
            settings = settings,
            draft = final,
            complete = final.isComplete(directory),
            requested = payload.autoPost,
            token = payload.token,
            trustedMerchant = trustedMerchant && pair == null,
            voiceConfirmed = allowVoiceAutoPost,
            allowAutomatic = allowAutomatic && receipt == null && statement == null,
            duplicateReason = duplicateReason,
            requestId = payload.requestId,
        )
        return CapturePlan(final, decision, pair?.first?.id, fingerprint, draftsRequiringReview.map { it.id })
    }

    fun importStatement(wallet: Long, rows: List<StatementRow>, zone: TimeZone): StatementImportSummary = store.write {
        val account = automationWallets().executeAsList().singleOrNull { it.id == wallet }
        require(account != null && !account.sync_id.isNullOrBlank()) { "Choose an active wallet" }
        require(automationSettings().enabled && readSettings().onboardingCompleted) { "Enable automation to import statements" }
        val occurrences = mutableMapOf<List<String>, Int>()
        var imported = 0
        var skipped = 0
        var ambiguous = 0
        for (row in rows) {
            val signed = row.signedAmount
            val date = row.date
            if (signed == null || signed == 0L || signed == Long.MIN_VALUE || date == null) {
                ambiguous++
                continue
            }
            val identity = listOf(account.sync_id, date.toLocalDateTime(zone).date.toString(), signed.toString(),
                row.description.trim().lowercase().replace(Regex("\\s+"), " "))
            val index = occurrences.getOrElse(identity) { 0 } + 1
            occurrences[identity] = index
            val key = (identity + index.toString()).joinToString("\u001f").encodeUtf8().sha256().hex()
            val type = if (signed > 0) DraftType.INCOME else DraftType.EXPENSE
            val request = CaptureRequest(AutomationSource.OCR_SHARE,
                ProgrammableTransactionPayload(rawText = row.text, transactionDate = date.toString(), source = "statement"),
                zone, statement = StatementCapture(key, wallet, type, kotlin.math.abs(signed), row.description))
            val result = capture(request, allowAutomatic = false)
            if (result == null || result.status == StagingStatus.DISMISSED) skipped++ else imported++
        }
        StatementImportSummary(imported, skipped, ambiguous)
    }

    fun edit(draft: StagingDraft) = store.write {
        if (stagingTransaction(draft.id).executeAsOneOrNull() == null) return@write
        update(draft)
    }

    fun dismiss(id: String) = store.write { dismiss(id, null) }

    fun confirm(id: String, zone: TimeZone = TimeZone.currentSystemDefault()): Boolean = store.write {
        val draft = stagingTransaction(id).executeAsOneOrNull()?.toDraft() ?: return@write false
        if (draft.isUnclassifiedRefund()) return@write false
        require(draft.isComplete(directory())) { "Complete this draft before confirming" }
        val recurring = recurringMatch(draft, zone)
        if (duplicateEvidence(draft, recurring = recurring).isNotEmpty()) {
            markStagingForReview(possibleDuplicateReason, draft.id)
            return@write false
        }
        if (draft.source == AutomationSource.NOTIFICATION && draft.reviewReason != null) return@write false
        confirm(draft, clock.now(), zone, recurring)
    }

    fun reviewDuplicates(id: String, zone: TimeZone): Set<String> = store.read {
        val draft = stagingTransaction(id).executeAsOneOrNull()?.toDraft() ?: return@read emptySet()
        duplicateEvidence(draft, recurring = if (draft.isPaymentCapture) recurringMatch(draft, zone) else null)
    }

    fun confirmEdited(id: String, details: TransactionDetails, person: String?, lent: Long, zone: TimeZone,
        reviewedDuplicates: Set<String> = emptySet(),
    ): Boolean = store.write {
        val old = stagingTransaction(id).executeAsOneOrNull()?.toDraft() ?: return@write false
        if (old.isUnclassifiedRefund()) return@write false
        val draft = old.copy(type = DraftType.valueOf(details.type.name), amount = details.amount, adminFee = details.adminFee,
            from = details.accountId.takeUnless { details.type == TransactionType.INCOME },
            to = if (details.type == TransactionType.INCOME) details.accountId else details.toAccountId,
            category = details.categoryId, merchant = details.title, note = details.note,
            person = person, lent = lent, eventAt = details.transactionAt, budget = details.addedBudgetId,
            excludeFromBudget = details.excludeFromBudget || old.excludeFromBudget)
        require(draft.isComplete(directory())) { "Complete this draft before confirming" }
        update(draft)
        val recurring = recurringMatch(draft, zone)
        if (!reviewedDuplicates.containsAll(duplicateEvidence(draft, recurring = recurring))) {
            markStagingForReview(possibleDuplicateReason, draft.id)
            return@write false
        }
        confirm(draft, clock.now(), zone, recurring)
    }

    fun approveAll(zone: TimeZone = TimeZone.currentSystemDefault()): Int = store.write {
        val drafts = pendingStagingTransactions().executeAsList().map(Staging_transactions::toDraft)
        val now = clock.now()
        val directory = directory()
        drafts.count { draft -> !draft.isPaymentCapture && draft.reviewReason == null &&
            draft.confidence >= 0.85 && draft.isComplete(directory) && confirm(draft, now, zone) }
    }

    private fun FinanceQueries.confirm(draft: StagingDraft, now: Instant, zone: TimeZone,
        match: RecurringItem? = recurringMatch(draft, zone),
    ): Boolean {
        if (match?.occurrence?.status == OccurrenceStatus.PAID) {
            if (draft.isPaymentCapture) {
                post(draft.copy(occurrence = null), now, zone, StagingStatus.CONFIRMED)
                return true
            }
            dismiss(draft.id, "Already recorded by recurring schedule")
            return false
        }
        post(draft.copy(occurrence = match?.occurrence?.id), now, zone, StagingStatus.CONFIRMED)
        return true
    }

    private fun FinanceQueries.post(draft: StagingDraft, now: Instant, zone: TimeZone, status: StagingStatus) {
        val userConfirmed = status == StagingStatus.CONFIRMED
        require(userConfirmed || draft.source != AutomationSource.NOTIFICATION)
        val transaction = when (draft.type) {
            DraftType.DEBT -> with(store) {
                createDebt(checkNotNull(draft.direction), checkNotNull(draft.person), draft.amount, checkNotNull(draft.wallet),
                    draft.eventAt, draft.due, draft.note)
            }
            DraftType.SAVINGS_TOPUP -> {
                val id = store.assetRepository.topUpFromAutomation(this, checkNotNull(draft.pocket), checkNotNull(draft.from),
                    draft.amount, draft.eventAt)
                automationTransactionIdentity(id).executeAsOne()
            }
            else -> with(store) {
                val details = checkNotNull(draft.ledgerDetails())
                if (draft.lent > 0) {
                    require(details.type == TransactionType.EXPENSE && draft.lent <= details.amount)
                    val personal = details.amount - draft.lent
                    val originalId = if (personal > 0) recordLedgerTransaction(details.copy(amount = personal), now, zone,
                        matchRecurring = false, learn = false).first() else null
                    val debt = createDebt(DebtDirection.LEND, checkNotNull(draft.person), draft.lent, details.accountId,
                        draft.eventAt, draft.due, draft.note, originalId, details.categoryId)
                    if (userConfirmed) categorization.recordTransactionConfirmation(this@post, details, now, isManualOverride = true)
                    if (originalId == null) debt else automationTransactionIdentity(originalId).executeAsOne()
                } else {
                    val posted = recordLedgerTransaction(details, now, zone, matchRecurring = false, learn = false).first()
                    if (userConfirmed) categorization.recordTransactionConfirmation(this@post, details, now, isManualOverride = true)
                    draft.occurrence?.let { recurring.linkAutomation(this@post, it, posted, draft.amount, now, zone) }
                    automationTransactionIdentity(posted).executeAsOne()
                }
            }
        }
        val merchant = merchantKey(draft.merchant)
        if (userConfirmed && merchant != null && draft.category != null) {
            intelligenceAliasMatches(merchant).executeAsList().singleOrNull()?.let {
                setIntelligenceMerchantCategory(draft.category, it.id)
            }
            if (merchantMemoryExists(merchant).executeAsOne()) {
                confirmMerchantMemory(draft.category, draft.wallet, now.toEpochMilliseconds(), merchant)
            } else {
                insertMerchantMemory(merchant, merchant.encodeUtf8().sha256().hex(), draft.category, draft.wallet,
                    now.toEpochMilliseconds())
            }
        }
        resolveStagingTransaction(status.name, transaction, null, draft.id)
    }

    private fun FinanceQueries.validateStructuredLink(
        payload: ProgrammableTransactionPayload, parsedDate: Instant?, directory: AutomationDirectory,
    ): String? {
        val type = DraftType.entries.firstOrNull { it.name.equals(payload.type, true) }
        if (payload.type != null && type == null) return "Choose a valid transaction type"
        if ((type == DraftType.DEBT || payload.debtDirection != null) && payload.debtDirection.debtDirection() == null) {
            return "Choose whether you borrowed or lent money"
        }
        if (payload.amount?.let { it <= 0L } == true || payload.adminFee?.let { it < 0L } == true ||
            payload.lentAmount?.let { it < 0L } == true) return "Check the amount in this link"
        if (payload.requestId != null && !validAutomationRequestId(payload.requestId)) return "Check the request ID in this link"
        if (payload.transactionDate != null && parsedDate == null) return "Check the date in this link"
        fun matchesWallet(id: String?, name: String?, number: String?): Boolean {
            val byId = id?.let { directory.resolveWallet(it, null, null) }
            val byName = name?.let { directory.resolveWallet(null, it, null) }
            val byNumber = number?.let {
                AccountMatcher.match(it, name, directory.activeWallets.map(AutomationWallet::account))?.id
            }
            return (id == null || byId != null) && (name == null || byName != null) &&
                (number == null || byNumber != null) && listOfNotNull(byId, byName, byNumber).distinct().size <= 1
        }
        if (!matchesWallet(payload.fromWalletId, payload.fromWallet, payload.fromAccountNumber) ||
            !matchesWallet(payload.toWalletId, payload.toWallet, payload.toAccountNumber)) {
            return "Check the wallet details in this link"
        }
        if ((payload.categoryId != null || payload.category != null) && directory.categories.none {
                (payload.categoryId == null || automationCategoryIdentity(it.id).executeAsOneOrNull()?.sync_id == payload.categoryId) &&
                    (payload.category == null || it.name.equals(payload.category.trim(), true)) &&
                    (type == null || it.type.name == type.name)
            }) return "Choose a valid category"
        return null
    }

    private fun FinanceQueries.fromPayload(
        initial: StagingDraft, payload: ProgrammableTransactionPayload, directory: AutomationDirectory,
    ): StagingDraft {
        val template = if (initial.source == AutomationSource.URI_TEMPLATE) {
            val templates = templates().executeAsList()
            templates.singleOrNull { payload.templateId != null && it.sync_id == payload.templateId }
                ?: templates.singleOrNull { payload.templateName != null && it.name.equals(payload.templateName.trim(), true) }
        } else null
        val type = DraftType.entries.firstOrNull { it.name.equals(payload.type, true) }
            ?: template?.type?.let(DraftType::valueOf) ?: DraftType.EXPENSE
        val direction = if (type == DraftType.DEBT) payload.debtDirection.debtDirection() ?: DebtDirection.LEND else null
        val from = directory.resolveWallet(payload.fromWalletId, payload.fromWallet, payload.fromAccountNumber)
            ?: template?.account_id
        val to = directory.resolveWallet(payload.toWalletId, payload.toWallet, payload.toAccountNumber)
            ?: template?.to_account_id
        val validCategories = categories().executeAsList().filter { it.type == type.name && it.is_system == 0L }
        val category = validCategories.singleOrNull { payload.categoryId != null && it.sync_id == payload.categoryId }?.id
            ?: validCategories.singleOrNull { payload.category != null && it.name.equals(payload.category.trim(), true) }?.id
            ?: template?.category_id
        val pocket = directory.pockets.singleOrNull { it.id == payload.savingsPocketId }?.id
            ?: directory.pockets.singleOrNull { payload.savingsPocket != null && it.details.name.equals(payload.savingsPocket.trim(), true) }?.id
        val incoming = type == DraftType.INCOME || direction == DebtDirection.BORROW
        val amount = if (initial.source == AutomationSource.URI_TEMPLATE && template == null) 0L else payload.amount ?: template?.amount ?: 0L
        return initial.copy(type = type, amount = amount.coerceAtLeast(0),
            adminFee = if (type == DraftType.TRANSFER) (payload.adminFee ?: template?.admin_fee ?: 0).coerceAtLeast(0) else 0,
            from = from.takeUnless { incoming }, to = if (incoming) to ?: from else to.takeIf { type == DraftType.TRANSFER },
            pocket = pocket, category = category, direction = direction, person = payload.counterparty?.redactAutomationKeys()?.trim()?.take(160),
            lent = payload.lentAmount?.takeIf { type == DraftType.EXPENSE && it > 0 } ?: 0,
            note = payload.note?.redactAutomationKeys() ?: template?.note,
            merchant = template?.name, due = payload.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            confidence = if (initial.source == AutomationSource.URI_TEMPLATE && template == null) 0.0 else 1.0,
            tier = ClassifierTier.URI_STRUCTURED)
    }

    private fun FinanceQueries.categorize(
        draft: StagingDraft, directory: AutomationDirectory, zone: TimeZone,
    ): Pair<StagingDraft, Boolean> {
        val type = draft.ledgerType ?: return draft to false
        if (draft.amount <= 0 || type == TransactionType.TRANSFER) return draft to false
        val normalized = merchantKey(draft.merchant)
        val aliases = normalized?.let { intelligenceAliasMatches(it).executeAsList() }.orEmpty()
        if (aliases.size > 1) return draft.copy(confidence = 0.0, reviewReason = "Merchant alias matches multiple merchants") to false
        val alias = aliases.singleOrNull()
        val memory = normalized?.takeIf { alias == null }?.let { merchantMemory(it).executeAsOneOrNull() }
            ?.takeIf { entry -> directory.categories.any { it.id == entry.category_id && it.type.name == type.name } }
        val aliasCategory = alias?.category_id?.takeIf { id ->
            directory.categories.any { it.id == id && it.type.name == type.name && !it.isSystem }
        }
        val category = draft.category ?: aliasCategory ?: memory?.category_id
        val wallet = draft.wallet ?: directory.wallet(memory?.default_wallet_id)?.id
        // The placeholder lets the complete rule pipeline evaluate a draft that still needs a wallet or category.
        val original = TransactionDetails(type, draft.amount, wallet ?: Long.MIN_VALUE,
            categoryId = draft.category ?: Long.MIN_VALUE, note = draft.note, transactionAt = draft.eventAt,
            title = draft.merchant, rawMerchant = draft.merchant, excludeFromBudget = draft.excludeFromBudget)
        val rule = store.categorization.applyToNewTransaction(this, original, zone, true)
        val changed = rule != original
        val learned = if (category == null && rule.categoryId == Long.MIN_VALUE) {
            SmartCategorizationEngine.evaluate(
                CategorizationInput(type, draft.merchant, draft.note, wallet, draft.amount, draft.merchant),
                directory.categories, learnedRules = categorizationRules().learnedRules,
            ).primarySuggestion?.categoryId
        } else null
        val matchedCategory = rule.categoryId?.takeUnless { it == Long.MIN_VALUE } ?: category ?: learned
        val everyday = if (matchedCategory == null && draft.merchant == null && type == TransactionType.EXPENSE) {
            everydayExpenseCategory(draft.raw, directory)
        } else null
        val resolvedCategory = matchedCategory ?: everyday
        val trusted = !changed && draft.tier != ClassifierTier.LOCAL_SLM && draft.confidence > 0.0 && memory?.auto_post_enabled == 1L &&
            resolvedCategory == memory.category_id && wallet == memory.default_wallet_id && wallet != null
        val confidence = if (memory != null && draft.tier != ClassifierTier.LOCAL_SLM && draft.confidence > 0.0 && !changed)
            maxOf(0.95, draft.confidence) else draft.confidence
        return draft.copy(
            from = wallet.takeIf { type == TransactionType.EXPENSE },
            to = wallet.takeIf { type == TransactionType.INCOME },
            category = resolvedCategory, merchant = rule.title, note = rule.note, excludeFromBudget = rule.excludeFromBudget,
            budget = rule.addedBudgetId, confidence = if (everyday != null) 0.80 else confidence,
            tier = when {
                changed -> ClassifierTier.V1_8_1_SMART_RULE
                memory != null -> ClassifierTier.MERCHANT_MEMORY
                else -> draft.tier
            },
        ) to trusted
    }

    private fun FinanceQueries.recurringMatch(draft: StagingDraft, zone: TimeZone): RecurringItem? {
        if (draft.ledgerType == null || draft.amount <= 0 || draft.wallet == null || draft.lent > 0) return null
        val plans = recurringSeries().executeAsList().associate { it.id to it.asRecurring() }
        val items = recurringOccurrences().executeAsList().mapNotNull { occurrence ->
            plans[occurrence.series_id]?.let { RecurringItem(it, occurrence.asOccurrence()) }
        }
        val at = draft.eventAt.toEpochMilliseconds()
        val ledger = automationLedgerAround(at - RECURRING_WINDOW_MS, at + RECURRING_WINDOW_MS).executeAsList()
            .associate { it.id to Instant.fromEpochMilliseconds(it.transaction_at) }
        return recurringCollision(draft, items, zone, ledger::get)
    }

    private fun FinanceQueries.duplicateEvidence(draft: StagingDraft, nearby: List<StagingDraft>? = null,
        recurring: RecurringItem? = null,
    ): Set<String> {
        if (!draft.isPaymentCapture || draft.amount <= 0 || draft.wallet == null) return emptySet()
        val at = draft.eventAt.toEpochMilliseconds()
        val start = at - TRANSFER_WINDOW_MS
        val end = at + TRANSFER_WINDOW_MS
        val captures = nearby ?: stagingTransactionsAround(start, end).executeAsList().map(Staging_transactions::toDraft)
        val references = draft.transactionReferences()
        return buildSet {
            if (recurring?.occurrence?.status == OccurrenceStatus.PAID) add("occurrence:${recurring.occurrence.id}")
            for (match in similarCrossSourceCaptures(draft, captures)) add("draft:${match.id}")
            val merchant = merchantKey(draft.merchant)
            if (merchant != null || draft.type == DraftType.TRANSFER) {
                val conflicting = if (references.isEmpty()) emptySet() else stagingTransactionsAround(start, end).executeAsList()
                    .mapNotNull { row ->
                        val prior = row.toDraft().transactionReferences()
                        row.posted_tx_id?.takeIf { prior.isNotEmpty() && prior.none(references::contains) }
                    }.toSet()
                for (row in automationLedgerAround(start, end).executeAsList()) if (
                    row.amount == draft.amount && row.type == draft.type.name && row.account_id == draft.wallet &&
                    row.to_account_id == draft.to.takeIf { draft.type == DraftType.TRANSFER } &&
                    row.admin_fee == (draft.adminFee.takeIf { draft.type == DraftType.TRANSFER } ?: 0L) &&
                    (draft.type == DraftType.TRANSFER || merchant in listOfNotNull(merchantKey(row.title), merchantKey(row.raw_merchant))) &&
                    (conflicting.isEmpty() || automationTransactionIdentity(row.id).executeAsOneOrNull() !in conflicting)
                ) add("ledger:${row.id}")
            }
        }
    }

    private fun FinanceQueries.insert(draft: StagingDraft) = with(draft) {
        insertStagingTransaction(id, source.name, sourceApp, raw, hash, type.name, amount, adminFee, from, to, pocket,
            category, excludeFromBudget.flag(), direction?.name, person, lent, merchant, note, confidence, tier.name,
            eventAt.toEpochMilliseconds(), createdAt.toEpochMilliseconds(), due?.toString(), budget, recurring, occurrence, reviewReason)
    }

    private fun FinanceQueries.update(draft: StagingDraft) = with(draft) {
        val directory = directory()
        require(from == null || directory.wallet(from) != null)
        require(to == null || directory.wallet(to) != null)
        require(category == null || directory.categories.any { it.id == category && it.type.name == type.name })
        require(pocket == null || directory.pockets.any { it.id == pocket })
        updateStagingDraft(type.name, amount, adminFee, from, to, pocket, category, merchant?.trim()?.take(160),
            note?.trim()?.take(200), direction?.name, person?.trim()?.take(160), lent, due?.toString(),
            eventAt.toEpochMilliseconds(), excludeFromBudget.flag(), budget, id)
    }

    private fun FinanceQueries.dismiss(id: String, reason: String?) =
        resolveStagingTransaction(StagingStatus.DISMISSED.name, null, reason, id)

    private fun FinanceQueries.directory() = AutomationDirectory(
        automationWallets().executeAsList().map { AutomationWallet(it.toDomain(), it.sync_id.orEmpty()) },
        categories().executeAsList().map { it.toDomain() }.filterNot { it.isSystem },
        readAssetBook().holdings.filter { it.active && it.details.type == AssetType.SAVINGS_POCKET },
    )

    private fun newKey(): String = Uuid.random().toString().replace("-", "").let { "bb_" + it.take(8) + it.takeLast(8) }
}

private val AutomationSource.isStructured get() = this == AutomationSource.URI_TX || this == AutomationSource.URI_TEMPLATE

private const val possibleDuplicateReason = "Possible duplicate payment. Compare before saving."

private val StagingDraft.isPaymentCapture get() = source == AutomationSource.NOTIFICATION ||
    source == AutomationSource.OCR_SHARE && sourceApp != "statement"

private val savedNotificationKey = Regex("""(?m)^notification-key-sha256 ([a-f0-9]{64})$""")

private fun StagingDraft.notificationEvidence(notificationKey: String?): StagingDraft {
    if (source != AutomationSource.NOTIFICATION) return this
    val keyHash = notificationKey?.encodeUtf8()?.sha256()?.hex()
    val references = transactionReferences().take(5)
    return copy(raw = buildString {
        if (keyHash != null) appendLine("notification-key-sha256 $keyHash")
        for (reference in references) appendLine("reference-sha256 $reference")
    }.trimEnd())
}

private fun similarCrossSourceCaptures(candidate: StagingDraft, others: List<StagingDraft>): List<StagingDraft> {
    if (!candidate.isPaymentCapture || candidate.amount <= 0 || candidate.wallet == null) return emptyList()
    val merchant = merchantKey(candidate.merchant)
    val references = candidate.transactionReferences()
    val notificationKey = savedNotificationKey.find(candidate.raw)?.groupValues?.get(1)
    return others.filter {
        if (it.id == candidate.id || !it.isPaymentCapture || candidate.amount != it.amount || candidate.adminFee != it.adminFee ||
            candidate.type != it.type) return@filter false
        val previousReferences = it.transactionReferences()
        val sharedReference = references.any { reference -> reference in previousReferences }
        if (references.isNotEmpty() && previousReferences.isNotEmpty() && !sharedReference) return@filter false
        val newSource = it.source != candidate.source || it.sourceApp != candidate.sourceApp
        val sameNotificationKey = notificationKey != null && it.sourceApp == candidate.sourceApp &&
            notificationKey == savedNotificationKey.find(it.raw)?.groupValues?.get(1)
        sharedReference || sameNotificationKey || (newSource && candidate.wallet == it.wallet && candidate.to == it.to &&
            merchant != null && merchant == merchantKey(it.merchant))
    }
}

private fun App_settings.toAutomationSettings(localKey: String?) = AutomationSettings(
    automation_enabled == 1L, automation_auto_post_trusted == 1L, automation_auto_post_max_amount_idr,
    automation_staging_retention_days, localKey, voice_stt_engine, voice_auto_stop_silence_ms,
    voice_auto_confirm_single == 1L, automation_capture_notifications == 1L,
)

private fun Staging_transactions.toDraft() = StagingDraft(
    id, AutomationSource.valueOf(source), source_app, raw_payload, dedup_hash, DraftType.valueOf(proposed_type), amount,
    Instant.fromEpochMilliseconds(event_at), Instant.fromEpochMilliseconds(created_at), admin_fee, from_wallet_id,
    to_wallet_id, to_savings_pocket_id, category_id, exclude_from_budget == 1L, debt_direction.debtDirection(),
    counterparty_name, lent_amount, merchant_name, note, confidence, ClassifierTier.valueOf(classifier_tier),
    due_date?.let(LocalDate::parse), added_budget_id, matched_recurring_id, matched_occurrence_id, StagingStatus.valueOf(status), dismiss_reason.takeIf { status == "PENDING" },
)

private fun parseTransactionDate(value: String?, zone: TimeZone): Instant? = value?.let {
    runCatching { Instant.parse(it) }.getOrNull()
        ?: runCatching { LocalDateTime.parse(it).toInstant(zone) }.getOrNull()
        ?: runCatching { LocalDate.parse(it).atStartOfDayIn(zone) }.getOrNull()
}

private fun Boolean.flag() = if (this) 1L else 0L

internal val monitoredFinancialApps = linkedMapOf(
    "id.co.bankbca.mbca" to "BCA Mobile", "id.bmri.livin" to "Livin’ by Mandiri",
    "com.jago.digitalBanking" to "Bank Jago", "com.bcadigital.blu" to "blu",
    "id.co.seabank.id" to "SeaBank", "com.gojek.app" to "Gojek",
    "ovo.id" to "OVO", "id.dana" to "DANA", "com.shopee.id" to "Shopee",
)
