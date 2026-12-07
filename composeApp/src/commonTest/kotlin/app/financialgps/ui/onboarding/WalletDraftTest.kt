package app.financialgps.ui.onboarding

import app.financialgps.ui.wallets.WalletDraft
import app.financialgps.ui.wallets.WalletType
import app.financialgps.ui.wallets.resolvedCardStyle

import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AccountDetails
import app.financialgps.data.OpeningWallet
import app.financialgps.domain.CreditAccountType
import app.financialgps.domain.WalletCardStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WalletDraftTest {
    @Test
    fun normalizesWalletNamesAndRejectsDuplicates() {
        val draft = WalletDraft(name = "  BCA  ")
        assertEquals("BCA", draft.toWallet(emptyList()).details.name)
        assertFailsWith<IllegalArgumentException> { draft.toWallet(listOf("bca")) }
        assertFailsWith<IllegalArgumentException> { WalletDraft().toWallet(emptyList()) }
    }

    @Test
    fun creditCardOpeningDebtIsNegativeAndTheCardIsAlwaysExcluded() {
        val wallet = WalletDraft(
            name = "Card", group = AccountGroup.CREDIT_CARD, openingAmount = "1200000",
            creditLimit = "10000000", statementDay = "20", dueDay = "5",
        ).toWallet(emptyList())

        assertEquals(-1_200_000L, wallet.openingBalance)
        assertEquals(10_000_000L, wallet.details.creditLimit)
        assertEquals(20, wallet.details.statementDay)
        assertEquals(5, wallet.details.dueDay)
        assertTrue(wallet.details.isExcluded)
        assertEquals(wallet, WalletDraft.from(wallet).toWallet(emptyList()))
    }

    @Test
    fun walletDraftSavesThePreviewStyleAndItsRepresentativeHex() {
        for (style in WalletCardStyle.entries) {
            val draft = WalletDraft(name = "Blu", cardStyle = style)
            val wallet = draft.toWallet(emptyList())
            assertEquals(draft.resolvedCardStyle, wallet.details.resolvedCardStyle)
            assertEquals(style, wallet.details.cardStyle)
            assertEquals(style.representativeHex, wallet.details.colorKey)
            assertEquals(wallet, WalletDraft.from(wallet).toWallet(emptyList()))
        }
        val auto = WalletDraft(name = "  BCA Main  ")
        val saved = auto.toWallet(emptyList()).details
        assertEquals(WalletCardStyle.BCA_SAPPHIRE, saved.cardStyle)
        assertEquals(WalletCardStyle.BCA_SAPPHIRE.representativeHex, saved.colorKey)
    }

    @Test
    fun bankAndWalletKeywordsSuggestStylesForNewDrafts() {
        val examples = mapOf(
            WalletCardStyle.BLU_TOSCA to listOf("Blu", "Blu by BCA", "bluSaving"),
            WalletCardStyle.BCA_SAPPHIRE to listOf("BCA", "myBCA", "Jenius"),
            WalletCardStyle.BRI_CERULEAN to listOf("BRI", "BRImo", "BNI", "DANA"),
            WalletCardStyle.MANDIRI_NAVY to listOf("Mandiri", "Livin'"),
            WalletCardStyle.SAKURA_BLUSH to listOf("ShopeePay", "SPayLater"),
            WalletCardStyle.GOPAY_MATCHA to listOf("GoPay", "Go Pay", "Grab"),
            WalletCardStyle.JAGO_SUNBURST to listOf("Jago"),
            WalletCardStyle.OVO_ROYAL_PLUM to listOf("OVO"),
            WalletCardStyle.BERRY_MAROON to listOf("CIMB", "Kredivo", "Pay Later"),
            WalletCardStyle.EMERALD_FOREST to listOf("BSI", "Bank Syariah"),
            WalletCardStyle.MIDNIGHT_OBSIDIAN to listOf("Credit Card", "Kartu Kredit", "My CC"),
            WalletCardStyle.CASH_WARM_SAND to listOf("Cash", "Uang Tunai"),
        )
        for ((style, names) in examples) for (name in names) {
            assertEquals(style, WalletDraft(name = name.uppercase()).resolvedCardStyle, name)
        }
        assertEquals(WalletCardStyle.ROSE_QUARTZ, WalletDraft(name = "Shared account").resolvedCardStyle)
        val styled = WalletDraft(name = "BCA", cardStyle = WalletCardStyle.PISTACHIO_CREAM)
        assertEquals(WalletCardStyle.PISTACHIO_CREAM, styled.copy(name = "Mandiri").resolvedCardStyle)
    }

    @Test
    fun editingLegacyWalletFreezesItsResolvedStyleBeforeRenaming() {
        val legacy = OpeningWallet(AccountDetails("Blu", AccountGroup.BANK))
        val edited = WalletDraft.from(legacy).copy(name = "Mandiri").toWallet(emptyList()).details
        assertEquals(WalletCardStyle.BLU_TOSCA, edited.cardStyle)
        assertEquals(WalletCardStyle.BLU_TOSCA.representativeHex, edited.colorKey)
    }

    @Test
    fun payLaterKeepsCreditAccountingAndExplicitTypeAcrossEdits() {
        val draft = WalletDraft(name = "SPayLater", group = AccountGroup.CREDIT_CARD, openingAmount = "150000", dueDay = "15")
        assertEquals(WalletType.PAY_LATER, draft.type)
        val payLater = draft.toWallet(emptyList())
        assertEquals(CreditAccountType.PAY_LATER, payLater.details.creditType)
        assertEquals(-150_000L, payLater.openingBalance)
        assertTrue(payLater.details.isExcluded)
        val renamed = WalletDraft.from(payLater).copy(name = "Installments")
        assertEquals(WalletType.PAY_LATER, renamed.type)
        assertEquals(WalletType.CREDIT_CARD, draft.copy(creditType = CreditAccountType.CREDIT_CARD).type)
        val savings = renamed.copy(group = AccountGroup.SAVINGS).toWallet(emptyList())
        assertNull(savings.details.creditType)
        assertNull(savings.details.dueDay)
    }

    @Test
    fun rejectsUnrepresentableBalancesAndInvalidOptionalCreditFields() {
        val draft = WalletDraft(name = "Card", group = AccountGroup.CREDIT_CARD)
        listOf(
            draft.copy(openingAmount = "9223372036854775808"),
            draft.copy(creditLimit = "0"),
            draft.copy(statementDay = "32"),
            draft.copy(dueDay = "0"),
        ).forEach { invalid ->
            assertFailsWith<IllegalArgumentException> { invalid.toWallet(emptyList()) }
        }

        val cash = draft.copy(group = AccountGroup.CASH, openingAmount = "-150", creditLimit = "0").toWallet(emptyList())
        assertEquals(-150L, cash.openingBalance)
        assertNull(cash.details.creditLimit)
        assertEquals(0L, draft.toWallet(emptyList()).openingBalance)
    }
}
