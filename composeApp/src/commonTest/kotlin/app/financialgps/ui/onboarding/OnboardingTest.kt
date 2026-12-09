package app.financialgps.ui.onboarding

import app.financialgps.AppInfo
import app.financialgps.data.FinanceSchema
import app.financialgps.domain.AccountGroup
import app.financialgps.ui.components.CategoryIcon
import app.financialgps.ui.theme.PresetColor
import app.financialgps.ui.wallets.WalletIcon
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class OnboardingTest {
    @Test
    fun releaseMetadataMatchesVersion172() {
        assertEquals("1.8.1", AppInfo.VERSION_NAME)
        assertEquals(16, AppInfo.VERSION_CODE)
    }

    @Test
    fun startsWithCashAndAssignsEachShortcutItsInstitutionIconAndColor() {
        val cash = initialSetupWallets(emptyList()).single()
        assertEquals("Cash", cash.details.name)
        assertEquals(AccountGroup.CASH, cash.details.group)
        assertEquals(0L, cash.openingWallet().openingBalance)
        assertEquals(emptyList(), initialSetupWallets(listOf(cash.details.copy(name = "cash"))))
        val expected = mapOf(
            "Cash" to ("money" to "emerald"),
            "BCA" to ("bank" to "sapphire"),
            "Mandiri" to ("bank" to "amber"),
            "BNI" to ("bank" to "peach"),
            "BRI" to ("bank" to "bri-teal"),
            "SeaBank" to ("bank" to "seabank-coral"),
            "Jago" to ("bank" to "mauve"),
            "blu" to ("bank" to "sky"),
            "GoPay" to ("wallet" to "teal"),
            "OVO" to ("wallet" to "mauve"),
            "DANA" to ("wallet" to "sapphire"),
            "ShopeePay" to ("wallet" to "peach"),
        )
        assertEquals(expected, walletShortcuts.associate { it.details.run { name to (iconKey to colorKey) } })
    }

    @Test
    fun customWalletsRandomlyUseAvailableColorsAndRejectDuplicateNames() {
        val standard = PresetColor.standard
        val cash = initialSetupWallets(emptyList()).single().details
        val used = standard.dropLast(1).map { cash.copy(name = it.name, colorKey = it.key) }
        val custom = assertNotNull(customSetupWallet(" Savings ", used, Random(1)))
        assertEquals("Savings", custom.details.name)
        assertEquals(WalletIcon.WALLET.key, custom.details.iconKey)
        assertEquals(standard.last().key, custom.details.colorKey)
        val fullPalette = used + custom.details
        val random = Random(42)
        assertEquals(standard.map { it.key }.toSet(), List(200) {
            assertNotNull(customSetupWallet("Travel", fullPalette, random)).details.colorKey
        }.toSet())
        assertNull(customSetupWallet(" savings ", fullPalette))
        assertNull(customSetupWallet(" ", fullPalette))
    }

    @Test
    fun startingBalanceKeepsExactIdrAndRejectsFractionsAndOverflow() {
        val cash = initialSetupWallets(emptyList()).single()
        assertEquals(0L, cash.openingWallet().openingBalance)
        assertEquals(9_007_199_254_740_993L, cash.copy(
            balance = assertNotNull(startingBalanceInput("Rp 9.007.199.254.740.993")),
        ).openingWallet().openingBalance)
        assertEquals(-1_234L, cash.copy(balance = assertNotNull(startingBalanceInput("-1.234"))).openingWallet().openingBalance)
        assertEquals(0L, cash.copy(balance = assertNotNull(startingBalanceInput("-"))).openingWallet().openingBalance)
        assertNull(startingBalanceInput("50.50"))
        assertNull(startingBalanceInput("50,00"))
        assertNull(startingBalanceInput("9223372036854775808"))
        assertNull(startingBalanceInput("-9223372036854775808"))
    }

    @Test
    fun everyStarterCategoryHasItsOwnNameAndCanonicalIcon() {
        val expected = mapOf(
            "Food & Drinks" to "fork-knife",
            "Groceries" to "shopping-cart",
            "Transport" to "train",
            "Fuel" to "gas-pump",
            "Bills & Utilities" to "lightning",
            "Shopping" to "shopping-bag",
            "Health" to "first-aid-kit",
            "Entertainment" to "film-strip",
            "Transfer & Bank Fees" to "arrows-left-right",
            "Others" to "dots-three-circle",
            "Salary" to "briefcase",
            "Freelance & Bonus" to "coins",
            "Other Income" to "plus-circle",
        )
        val defaults = FinanceSchema.defaultCategories.filter { it.id == null }
        assertEquals(expected.size, defaults.size)
        assertEquals(expected, defaults.associate { it.name to it.icon })
        assertEquals(3, defaults.count { it.type == "INCOME" })
        assertEquals(10, defaults.count { it.type == "EXPENSE" })
        defaults.forEach { assertEquals(it.icon, CategoryIcon.fromKey(it.icon).key) }
    }
}
