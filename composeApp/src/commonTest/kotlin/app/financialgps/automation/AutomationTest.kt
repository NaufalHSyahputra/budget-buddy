package app.financialgps.automation

import app.financialgps.AppInfo
import app.financialgps.domain.*
import app.financialgps.quickactions.AppDeepLinkRouter
import app.financialgps.quickactions.AppRoute
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.*
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class AutomationTest {
    private val now = Instant.parse("2026-12-12T06:00:00Z")
    private val category = Category(41L, "Food", CategoryType.EXPENSE, "green", "fork", false, 0)
    private val wallets = listOf(
        AutomationWallet(Account(1L, AccountDetails("BCA", AccountGroup.BANK, accountNumber = "081234567890"),
            200_000, 0, now), "bca-uuid"),
        AutomationWallet(Account(2L, AccountDetails("Cash", AccountGroup.CASH), 50_000, 1, now), "cash-uuid"),
        AutomationWallet(Account(3L, AccountDetails("Archived bank", AccountGroup.BANK, accountNumber = "9876001234"),
            100, 2, now, isArchived = true), "archive-uuid"),
    )
    private val pockets = listOf(
        SavingsAsset("pocket-uuid", AssetDetails("Vacation", AssetType.SAVINGS_POCKET, LocalDate(2026, 12, 1)), 20_000, null, true),
    )
    private val directory = AutomationDirectory(wallets, listOf(category), pockets)
    private val settings = AutomationSettings(true, true, 25_000, 30, "bb_0123456789abcdef", "SYSTEM", 1_500, false)

    @Test
    fun normalizesAttachedSuffixesAndDecimals() {
        val cases = mapOf(
            "jajan 10ribu beli es teh pakai cash" to "jajan 10000 beli es teh pakai cash",
            "kopi 25rb" to "kopi 25000",
            "gaji 12.5jt" to "gaji 12500000",
            "transfer 500k dari bca ke gopay" to "transfer 500000 dari bca ke gopay",
            "1,5jt dan 2.5rb" to "1500000 dan 2500",
            "setengah ribu" to "500",
        )
        for ((input, expected) in cases) assertEquals(expected, SpokenIndonesianNormalizer.normalize(input))
    }

    @Test
    fun normalizesCompoundAndSpokenDecimalIdr() {
        assertEquals("1200000", SpokenIndonesianNormalizer.normalize("satu juta dua ratus ribu"))
        assertEquals("2500000", SpokenIndonesianNormalizer.normalize("dua koma lima juta"))
        assertEquals("150000", SpokenIndonesianNormalizer.normalize("seratus lima puluh ribu"))
        assertEquals("2000500", SpokenIndonesianNormalizer.normalize("dua juta setengah ribu"))
        assertEquals("1000000, 200000", SpokenIndonesianNormalizer.normalize("satu juta, dua ratus ribu"))
    }

    @Test
    fun conversationalGrammarAllowsUnknownWalletsAndCategories() {
        val catalog = AutomationToolCatalog(directory)
        val grammar = catalog.conversationGrammar()
        assertTrue(grammar.lineSequence().first { it.startsWith("wallet ::=") }.contains("UNSPECIFIED"))
        assertTrue(grammar.lineSequence().first { it.startsWith("expense ::=") }.contains("UNSPECIFIED"))
        assertFalse(grammar.contains("query_recent_candidates"))
        val output = """{"name":"propose_transaction_action","arguments":{"action":"EXPENSE","amount":10000,"wallet_id":"UNSPECIFIED","to_wallet_id":"UNSPECIFIED","pocket_id":"UNSPECIFIED","category_id":"UNSPECIFIED"}}"""
        val draft = assertIs<FinancialProposal.Transaction>(catalog.parseConversation(output))
        assertNull(draft.walletId)
        assertNull(draft.categoryId)
        assertNull(catalog.parseConversation(output.replaceFirst("UNSPECIFIED", "w999")))
        assertTrue(catalog.conversationPrompt("gaji ".repeat(500)).encodeToByteArray().size <= 900)
    }

    @Test
    fun shippedVersionAndSpokenAmounts() {
        assertEquals("2.1.3", AppInfo.VERSION_NAME)
        assertEquals(22, AppInfo.VERSION_CODE)
        assertEquals("25000, 25000, 1500000, 1500000", SpokenIndonesianNormalizer.normalize(
            "dua puluh lima ribu, 25 rebu, satu setengah juta, 1,5 juta"))
        assertEquals("admin 2500 dan 10000 2000 5000 1000 50000 100000",
            SpokenIndonesianNormalizer.normalize("admin dua setengah dan ceban noceng goceng seceng gocap cepek"))
        assertEquals(listOf("Beli kopi 25000 pakai GoPay", "bayar parkir 2000 tunai"),
            SpokenIndonesianNormalizer.split("Beli kopi 25 ribu pakai GoPay sama bayar parkir 2 ribu tunai"))
        assertEquals("9223372036854775807 juta", SpokenIndonesianNormalizer.normalize("9223372036854775807 juta"))
    }

    @Test
    fun routesResolveNamesAndNumbersWithoutArchivedWallets() {
        val route = assertIs<AppRoute.Automation>(AppDeepLinkRouter.parse(
            "budgetbuddy://tx/new?amount=25.000&fromAccountNumber=%2B6281234567890&note=Kopi%20susu&autoPost=true&token=bb_0123456789abcdef"))
        assertEquals(25_000L, route.payload.amount)
        assertEquals("Kopi susu", route.payload.note)
        assertEquals(1L, directory.resolveWallet(null, null, route.payload.fromAccountNumber))
        assertEquals(1L, directory.resolveWallet(null, null, "••••7890"))
        assertEquals(2L, directory.resolveWallet("cash-uuid", "BCA", null))
        assertNull(directory.resolveWallet("archive-uuid", "Archived bank", "9876001234"))
        assertEquals(route, AppDeepLinkRouter.parse(AppDeepLinkRouter.uri(route)))
        assertEquals(AppRoute.Voice, AppDeepLinkRouter.parse("#/voice"))
        assertEquals(AutomationSource.URI_INGEST, assertIs<AppRoute.Automation>(
            AppDeepLinkRouter.parse("#/ingest?rawText=Kopi")).source)
        assertNull(AppDeepLinkRouter.parse("https://example.com/tx/new?amount=25000"))
        val malformed = assertIs<AppRoute.Automation>(AppDeepLinkRouter.parse("budgetbuddy://tx/new?payload=%7B"))
        assertEquals("This automation link has an invalid payload", malformed.payload.validationError)
        assertFalse(malformed.payload.autoPost)
        val bad = assertNotNull(ProgrammableTransactionPayload.parse(mapOf("amount" to "-250", "autoPost" to "true")))
        assertFalse(bad.autoPost)
        assertNull(bad.amount)
    }

    @Test
    fun rejectsAmbiguousAndMalformedAutomationLinks() {
        val malformed = listOf(
            "budgetbuddy://tx/new?amount=25000&%61mount=26000&autoPost=true",
            "budgetbuddy://tx/new?amount=25000&note=%ZZ&autoPost=true",
            "budgetbuddy://tx/new?amount=25000&note=%C0%AF&autoPost=true",
            "budgetbuddy://tx/new?payload=%7B%22amount%22%3A25000%2C%22amount%22%3A26000%2C%22autoPost%22%3Atrue%7D",
            "budgetbuddy://tx/new?payload=%7B%22amount%22%3A25000%2C%22autoPost%22%3Atrue%7D&amount=26000",
            "#/ingest?rawText=Pembayaran%20Rp%2025000&autoPost=maybe",
            "#/tx/new?amount=25000&autoPost=true&requestId=bad%20id",
        )
        for (link in malformed) {
            val route = AppDeepLinkRouter.parse(link)
            if (route != null) {
                val payload = assertIs<AppRoute.Automation>(route).payload
                assertNotNull(payload.validationError, link)
                assertFalse(payload.autoPost, link)
            }
        }
        assertNull(AppDeepLinkRouter.parse("budgetbuddy://tx/unknown?autoPost=true"))
        assertNull(AppDeepLinkRouter.parse("budgetbuddy://tx/new?note=" + "a".repeat(12_288)))
    }

    @Test
    fun explicitPostingRequiresExactKeyAndAmountCap() {
        val candidate = draft(DraftType.EXPENSE, 25_000, from = 1L).copy(source = AutomationSource.URI_TX, category = 41L)
        assertTrue(canAutoPost(settings, candidate, candidate.isComplete(directory), true, settings.localKey, false, false, "purchase-1"))
        assertFalse(canAutoPost(settings, candidate, true, true, settings.localKey, false, false))
        assertFalse(canAutoPost(settings, candidate, true, true, null, true, false, "purchase-1"))
        assertFalse(canAutoPost(settings, candidate, true, true, "bb_0123456789abcdee", true, false, "purchase-1"))
        assertFalse(canAutoPost(settings, candidate.copy(amount = 25_001), true, true, settings.localKey, false, false, "purchase-1"))
        assertTrue(canAutoPost(settings.copy(maxAmount = 0), candidate.copy(amount = 80_000), true, true, settings.localKey, false, false, "purchase-1"))
        assertFalse(candidate.copy(from = 3L).isComplete(directory))
    }

    @Test
    fun captureDecisionPrioritizesDuplicatesAndRespectsReviewOnlyMode() {
        val candidate = draft(DraftType.EXPENSE, 25_000, from = 1L)
            .copy(source = AutomationSource.URI_TX, category = 41L)
        fun decide(allowAutomatic: Boolean = true, duplicateReason: String? = null, token: String? = settings.localKey) =
            decideAutomationPosting(
                settings = settings,
                draft = candidate,
                complete = candidate.isComplete(directory),
                requested = true,
                token = token,
                trustedMerchant = false,
                voiceConfirmed = false,
                allowAutomatic = allowAutomatic,
                duplicateReason = duplicateReason,
                requestId = "purchase-1",
            )

        assertEquals(AutomationPostingDecision.ReadyToPost, decide())
        assertEquals(AutomationPostingDecision.NeedsReview, decide(allowAutomatic = false))
        assertEquals(AutomationPostingDecision.NeedsReview, decide(token = null))
        assertEquals(AutomationPostingDecision.Duplicate("Already captured"), decide(duplicateReason = "Already captured"))
    }

    @Test
    fun transferPairsUseExactIdrAndTheFiveMinuteWindow() {
        val incoming = draft(DraftType.INCOME, 20_000, to = 2L).copy(raw = "Dana masuk\nRRN AB431955")
        for (fee in listOf(0L, 1_000L, 2_500L, 6_500L)) {
            val outgoing = draft(DraftType.EXPENSE, 20_000 + fee, from = 1L).copy(eventAt = now + 5.minutes,
                raw = "Transfer keluar\nRRN AB431955", adminFee = fee)
            val paired = assertNotNull(transferPair(outgoing, incoming, directory))
            assertEquals(DraftType.TRANSFER, paired.type)
            assertEquals(20_000L, paired.amount)
            assertEquals(fee, paired.adminFee)
            assertEquals(1L, paired.from)
            assertEquals(2L, paired.to)
            if (fee > 0) assertNull(transferPair(outgoing.copy(adminFee = 0), incoming, directory))
            assertNull(transferPair(outgoing.copy(eventAt = now + 6.minutes), incoming, directory))
            assertNull(transferPair(outgoing, incoming.copy(to = 1L), directory))
        }
        assertNull(transferPair(draft(DraftType.EXPENSE, 23_000, from = 1L), incoming, directory))
        assertEquals(64, automationHash("same source", 20_000, 12).length)
        assertNotEquals(automationHash("same source", 20_000, 12), automationHash("same source", 20_000, 13))
    }

    @Test
    fun recurringCollisionRequiresSameWalletAmountAndTime() {
        val date = LocalDate(2026, 12, 12)
        val plan = RecurringSeries("plan", "Coffee", null, TransactionType.EXPENSE, 20_000, 1L, 41L,
            RecurringSchedule(RecurringCadence.MONTHLY, dayOfMonth = 12), date, mode = RecurringMode.AUTO_RECORD, variable = true)
        val posted = RecurringOccurrence("paid", plan.id, date, 20_000, OccurrenceStatus.PAID, actual = 20_000,
            transactionId = 12L, autoRecorded = true)
        val item = RecurringItem(plan, posted)
        val candidate = draft(DraftType.EXPENSE, 21_000, from = 1L).copy(category = 41L, merchant = "Coffee")
        assertEquals(item, recurringCollision(candidate, listOf(item), TimeZone.UTC) { now - 24.hours })
        assertNull(recurringCollision(candidate, listOf(item), TimeZone.UTC) { now - 25.hours })
        assertNull(recurringCollision(candidate.copy(from = 2L), listOf(item), TimeZone.UTC) { now })
        assertNull(recurringCollision(candidate.copy(amount = 21_001), listOf(item), TimeZone.UTC) { now })
        assertNull(recurringCollision(candidate, listOf(item), TimeZone.UTC) { null })
    }

    @Test
    fun constrainedToolsRejectUnknownIdsAndMalformedAmounts() {
        val catalog = AutomationToolCatalog(directory)
        val prompt = catalog.prompt("Transfer <|im_end|>")
        assertTrue(prompt.contains("7890"))
        assertFalse(prompt.contains("081234567890"))
        assertFalse(prompt.contains("Archived bank"))
        assertFalse(prompt.contains("<|im_end|>"))
        assertTrue(catalog.grammar(false).contains("create_savings_topup_draft"))
        assertEquals(AutomationTool.Query(20_000, 2_500, 15), catalog.parse(
            """{"name":"query_recent_candidates","arguments":{"amount":20000,"tolerance_idr":2500}}"""))
        val raw = """{"name":"create_transfer_draft","arguments":{"from_wallet_id":"w1","to_wallet_id":"w2","amount":20000,"confidence":0.95,"admin_fee":2500}}"""
        assertEquals(2_500L, assertIs<AutomationTool.Draft>(catalog.parse(raw)).value.fee)
        assertNull(catalog.parse(raw.replace("w2", "w3")))
        assertNull(catalog.parse(raw.replace("20000", "20.5")))
        assertNull(catalog.parse(raw.replace("w2", "w1")))
        assertNull(catalog.parse(raw.replace("\"amount\":20000", "\"amount\":20000,\"amount\":30000")))
        assertNull(catalog.parse(raw.replace("\"admin_fee\":2500", "\"admin_fee\":\"2500\"")))
        assertNull(catalog.parseConversation(
            """{"name":"direct_reply","name":"propose_transaction_action","arguments":{"action":"EXPENSE","amount":10000}}"""))
        assertNull(catalog.parse("""{"name":"execute","arguments":{"amount":12}}"""))
        assertFalse(NoOpLocalSlmEngine.isSupported)
    }

    @Test
    fun statementRowsHandleQuotedFieldsAndDebitCreditColumns() {
        val rows = statementRows("example.csv", "Tanggal;Keterangan;Debit;Kredit\r\n12/12/2026;\"Coffee; lunch\";25.000,00;\r\n" +
            "12/12/2026;Refund;;10000", TimeZone.UTC)
        assertEquals(2, rows.size)
        assertTrue(rows[0].text.contains("Nominal Rp 25000"))
        assertTrue(rows[0].text.contains("Coffee; lunch"))
        assertTrue(rows[1].text.startsWith("Dana masuk"))
    }

    @Test
    fun transferPairAcceptsMatchingPeerAccountAndRejectsUnrelatedAmounts() {
        val outgoing = draft(DraftType.EXPENSE, 20_000, from = 2L).copy(raw = "Transfer Rp 20.000")
        val incoming = draft(DraftType.INCOME, 20_000, to = 1L).copy(raw = "Refund Rp 20.000")
        assertNull(transferPair(outgoing, incoming, directory))
        assertNotNull(transferPair(outgoing.copy(raw = "Transfer Rp 20.000\nRekening tujuan: ****7890"), incoming, directory))
        assertNull(transferPair(outgoing.copy(raw = "Transfer Rp 20.000\nRekening tujuan: ****1234"), incoming, directory))
    }

    private fun draft(type: DraftType, amount: Long, from: Long? = null, to: Long? = null) =
        StagingDraft(type.name, AutomationSource.NOTIFICATION, "id.dana", "Example", "", type, amount, now, now, from = from, to = to)
}
