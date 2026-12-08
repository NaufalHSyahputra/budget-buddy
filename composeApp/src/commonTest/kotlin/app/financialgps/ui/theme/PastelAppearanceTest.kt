package app.financialgps.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import app.financialgps.ui.components.resolvePastelIconBubble
import androidx.compose.ui.graphics.lerp
import app.financialgps.AppInfo
import app.financialgps.domain.AccountGroup
import app.financialgps.domain.AccentTheme
import app.financialgps.domain.MascotMood
import app.financialgps.domain.MascotMoodResolver
import app.financialgps.domain.SpendingTag
import app.financialgps.domain.WalletCardStyle
import app.financialgps.domain.clearedCreditBalance
import app.financialgps.domain.reachedSavingsTarget
import app.financialgps.ui.components.interpolateIdr
import app.financialgps.ui.wallets.palette
import app.financialgps.ui.wallets.resolvedCardStyle
import app.financialgps.ui.wallets.WalletDraft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PastelAppearanceTest {
    @Test
    fun releaseAndAllAccentPalettesResolveWithReadableInk() {
        assertEquals("1.8.0", AppInfo.VERSION_NAME)
        assertEquals(15, AppInfo.VERSION_CODE)
        assertEquals(AccentTheme.CLASSIC_PERIWINKLE, AccentTheme.fromKey(null))
        for (dark in listOf(false, true)) {
            val palettes = AccentTheme.entries.map { theme ->
                assertEquals(theme, AccentTheme.fromKey(theme.key))
                resolveAccentColors(theme, dark).also { palette ->
                    assertEquals(dark, palette.isDark)
                    assertTrue(contrastRatio(palette.primary, palette.onPrimary) >= 4.5f, theme.name)
                    assertTrue(contrastRatio(palette.brandAccent, palette.surfaceContainerLow) >= 4.5f, theme.name)
                    assertTrue(contrastRatio(palette.onSurfaceVariant, palette.surfaceContainerHigh) >= 4.5f, theme.name)
                    assertTrue(contrastRatio(palette.primaryContainer, palette.onPrimaryContainer) >= 4.5f, theme.name)
                    val semanticPairs = listOf(
                        palette.errorContainer to palette.onErrorContainer,
                        palette.successContainer to palette.onSuccessContainer,
                        palette.transferContainer to palette.onTransferContainer,
                        palette.warningContainer to palette.onWarningContainer,
                    )
                    for ((container, ink) in semanticPairs) {
                        for (surface in listOf(container, palette.surface, palette.surfaceContainer, palette.surfaceContainerLow)) {
                            assertTrue(contrastRatio(ink, surface) >= 4.5f, "$theme dark=$dark $ink on $surface")
                        }
                    }
                    for (step in 0..100) {
                        val hero = lerp(palette.heroGradientStart, palette.heroGradientEnd, step / 100f)
                        assertTrue(contrastRatio(hero, palette.onHero) >= 4.5f, theme.name)
                    }
                }
            }
            assertEquals(5, palettes.map { it.primary }.toSet().size)
        }
    }

    @Test
    fun walletPaletteCatalogAndOrnamentsKeepReadableInkInBothThemes() {
        assertEquals(16, WalletCardStyle.entries.size)
        assertEquals(listOf(4, 4, 4, 4), WalletCardStyle.entries.groupingBy { it.family }.eachCount().values.toList())
        val hex = Regex("#[0-9A-F]{6}")
        for (style in WalletCardStyle.entries) {
            assertEquals(style, WalletCardStyle.fromKey(style.key))
            assertTrue(listOf(style.startHex, style.endHex, style.onCardHex).all(hex::matches))
            val ink = style.onCardHex.hexColor()
            assertTrue(ink == Color.White || ink == Color(0xFF11111B))
            assertTrue(contrastRatio(ink, style.startHex.hexColor()) >= 4.5f, "$style start")
            assertTrue(contrastRatio(ink, style.endHex.hexColor()) >= 4.5f, "$style end")
            val draft = WalletDraft(name = "Wallet", cardStyle = style)
            val saved = draft.toWallet(emptyList()).details
            for (dark in listOf(false, true)) {
                val colors = saved.resolvedCardStyle.palette(dark)
                assertEquals(draft.resolvedCardStyle.palette(dark), colors)
                assertEquals(ink, colors.onCard)
                val hairline = if (dark) Color.White.copy(alpha = .14f) else Color(0xFF11111B).copy(alpha = .08f)
                assertEquals(hairline, colors.hairline)
                assertEquals(colors.onCard.copy(alpha = .14f), colors.ornament)
                assertEquals(colors.onCard.copy(alpha = .22f), colors.actionBorder)
                assertEquals(colors.onCard.copy(alpha = .78f), colors.balanceLabel)
                for (step in 0..100) {
                    var backdrop = lerp(colors.start, colors.end, step / 100f)
                    repeat(3) {
                        assertTrue(contrastRatio(colors.onCard, backdrop) >= 4.5f, "$style dark=$dark step=$step")
                        assertEquals(colors.onCard, colors.iconTint)
                        assertEquals(colors.onCard.copy(alpha = .14f), colors.iconBadgeBackground)
                        assertTrue(contrastRatio(colors.iconTint, colors.iconBadgeBackground.compositeOver(backdrop)) >= 4.5f,
                            "$style badge dark=$dark step=$step")
                        assertTrue(contrastRatio(colors.balanceLabel.compositeOver(backdrop), backdrop) >= 4.5f,
                            "$style label dark=$dark step=$step")
                        backdrop = colors.ornament.compositeOver(backdrop)
                    }
                }
            }
        }
    }

    @Test
    fun savedWalletKeysResolveAfterPresetRenames() {
        val saved = mapOf(
            "blu_tosca" to WalletCardStyle.BLU_TOSCA,
            "bca_sapphire" to WalletCardStyle.BCA_SAPPHIRE,
            "gopay_mint" to WalletCardStyle.GOPAY_MATCHA,
            "shopeepay_coral" to WalletCardStyle.SAKURA_BLUSH,
            "ovo_plum" to WalletCardStyle.OVO_ROYAL_PLUM,
            "jago_sunburst" to WalletCardStyle.JAGO_SUNBURST,
            "cash_warm_sand" to WalletCardStyle.CASH_WARM_SAND,
            "rose_quartz" to WalletCardStyle.ROSE_QUARTZ,
        )
        for ((key, style) in saved) {
            assertEquals(style, WalletCardStyle.fromKey(key))
            assertEquals(key, style.key)
        }
    }

    @Test
    fun pastelBubblesRetainDistinctHuesAndReadableOpaqueIconsInBothModes() {
        for (dark in listOf(false, true)) {
            for (theme in AccentTheme.entries) {
                val colors = resolveAccentColors(theme, dark)
                val presets = PresetColor.entries.map { it.resolve(dark).foreground }
                val bubbles = presets.map { resolvePastelIconBubble(it, colors) }
                assertEquals(presets.toSet().size, bubbles.map { it.background }.toSet().size)
                assertTrue(bubbles.map { it.foreground }.toSet().size >= 10)
                for ((base, bubble) in presets.zip(bubbles)) {
                    assertEquals(1f, bubble.foreground.alpha)
                    assertEquals(base.copy(alpha = if (dark) .22f else .16f), bubble.background)
                    for (surface in listOf(colors.surface, colors.surfaceContainer, colors.surfaceContainerLow,
                        colors.surfaceContainerHigh, colors.primaryContainer)) {
                        val fill = bubble.background.compositeOver(surface)
                        assertTrue(contrastRatio(bubble.foreground, fill) >= 4.5f, "$theme $base on $surface")
                    }
                }
            }
        }
    }

    @Test
    fun mascotReactsToPaceAndOnlyCrossedMilestonesCelebrate() {
        assertEquals(MascotMood.HAPPY_RELAXED, MascotMoodResolver.resolve(10, 40, 40, true))
        assertEquals(MascotMood.CAREFUL_SAVING, MascotMoodResolver.resolve(41, 40, 40, true))
        assertEquals(MascotMood.CAREFUL_SAVING, MascotMoodResolver.resolve(0, 9, 40, true))
        assertEquals(MascotMood.CAREFUL_SAVING, MascotMoodResolver.resolve(0, 10, 40, false))
        assertEquals(MascotMood.CELEBRATING, MascotMoodResolver.resolve(41, 40, 40, false, celebrating = true))
        assertEquals(MascotMood.COZY_RESTING, MascotMoodResolver.resolve(0, 0, 0, true, empty = true))
        assertTrue(reachedSavingsTarget(50, 100, 100))
        assertFalse(reachedSavingsTarget(100, 120, 100))
        assertTrue(clearedCreditBalance(-10, 0))
        assertFalse(clearedCreditBalance(-10, -1))
        assertFalse(clearedCreditBalance(0, 0))
    }

    @Test
    fun balanceTweenKeepsFullLongRangeAndTagKeysRoundTrip() {
        assertEquals(Long.MIN_VALUE, interpolateIdr(Long.MIN_VALUE, Long.MAX_VALUE, 0))
        assertEquals(Long.MAX_VALUE, interpolateIdr(Long.MIN_VALUE, Long.MAX_VALUE, 1000))
        assertEquals(-1L, interpolateIdr(Long.MIN_VALUE, Long.MAX_VALUE, 500))
        assertEquals(0L, interpolateIdr(Long.MAX_VALUE, Long.MIN_VALUE, 500))
        assertEquals(9_007_199_254_740_993, interpolateIdr(9_007_199_254_740_992, 9_007_199_254_740_994, 500))
        SpendingTag.entries.forEach { assertEquals(it, SpendingTag.fromKey(it.key)) }
        assertNull(SpendingTag.fromKey(null))
    }
}
