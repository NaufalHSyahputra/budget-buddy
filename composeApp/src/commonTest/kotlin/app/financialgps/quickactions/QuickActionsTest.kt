package app.financialgps.quickactions

import app.financialgps.domain.AppSettings
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.TemplateDetails
import app.financialgps.domain.ThemePreference
import app.financialgps.domain.TransactionTemplate
import app.financialgps.domain.TransactionType
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuickActionsTest {
    @Test
    fun taggedWidgetLaunchesRecheckFeatureAvailabilityWhenDelivered() {
        val inbox = AppLaunchInbox()
        inbox.widgetRoute(AppRoute.New(QuickEntryType.EXPENSE))
        val delivery = inbox.pending.value.single()
        val expense = assertIs<AppLaunchEvent.Route>(delivery.event)
        assertFalse(expense.available(receiptSupported = true) { false })
        assertTrue(expense.available(receiptSupported = false) { it == FeatureFlag.WIDGETS })
        assertFalse(inbox.take(delivery, onboardingCompleted = false))
        assertTrue(inbox.take(delivery, onboardingCompleted = true))
        assertFalse(inbox.take(delivery, onboardingCompleted = true))

        inbox.widgetRoute(AppRoute.Scan)
        val scan = assertIs<AppLaunchEvent.Route>(inbox.pending.value.single().event)
        assertFalse(scan.available(receiptSupported = false) { it == FeatureFlag.WIDGETS })
        assertTrue(scan.available(receiptSupported = true) { it == FeatureFlag.WIDGETS })
        val normal = AppLaunchEvent.Route(AppRoute.New(QuickEntryType.INCOME), onTaken = null)
        assertTrue(normal.available(receiptSupported = false) { false })
    }

    @Test
    fun resolvesSupportedUriAndQueryRoutes() {
        QuickEntryType.entries.forEach { type ->
            val path = type.name.lowercase()
            val target = AppRoute.New(type)
            assertEquals(target, AppDeepLinkRouter.parse("budgetbuddy://transaction/new?type=$path"))
            assertEquals(target, AppDeepLinkRouter.parse("?action=new&type=$path"))
            assertEquals("budgetbuddy://transaction/new?type=$path", AppDeepLinkRouter.uri(target))
            assertEquals(target, AppDeepLinkRouter.parse(AppDeepLinkRouter.uri(target)))
        }
        assertEquals(AppRoute.Template(123), AppDeepLinkRouter.parse("budgetbuddy://transaction/template/123"))
        assertEquals(AppRoute.Template(123), AppDeepLinkRouter.parse("?action=template&id=123"))
        assertEquals(AppRoute.Template(123), AppDeepLinkRouter.parse("?route=transaction%2Ftemplate&id=123"))
        assertEquals(AppRoute.Scan, AppDeepLinkRouter.parse("budgetbuddy://transaction/scan"))
        assertEquals(AppRoute.Scan, AppDeepLinkRouter.parse("?action=scan"))
        assertEquals(AppRoute.Templates, AppDeepLinkRouter.parse("budgetbuddy://templates"))
        assertEquals("budgetbuddy://templates", AppDeepLinkRouter.uri(AppRoute.Templates))
        assertEquals("budgetbuddy://transaction/template/123", AppDeepLinkRouter.uri(AppRoute.Template(123)))
        assertEquals("budgetbuddy://transaction/scan", AppDeepLinkRouter.uri(AppRoute.Scan))
        assertNull(AppDeepLinkRouter.parse("financialgps://transaction/new?type=expense"))
        assertNull(AppDeepLinkRouter.parse("?action=template&id=0"))
        assertNull(AppDeepLinkRouter.parse("?action=template&id=9223372036854775808"))
        assertNull(AppDeepLinkRouter.parse("budgetbuddy://transaction/template/12/3"))
        assertNull(AppDeepLinkRouter.parse("budgetbuddy://unknown?type=expense"))
        assertNull(AppDeepLinkRouter.parse("?action=new&type=unknown"))
    }

    @Test
    fun holdsLaunchUntilOnboardingAndDispatchesItOnlyOnce() {
        val inbox = AppLaunchInbox()
        var dispatched = 0
        inbox.route(AppRoute.Template(1)) { dispatched++ }
        val event = assertNotNull(inbox.pending.value.firstOrNull())
        assertFalse(inbox.take(event, onboardingCompleted = false))
        assertEquals(event, inbox.pending.value.first())
        assertEquals(0, dispatched)
        assertTrue(inbox.take(event, onboardingCompleted = true))
        assertFalse(inbox.take(event, onboardingCompleted = true))
        assertEquals(1, dispatched)
        assertTrue(inbox.pending.value.isEmpty())
    }

    @Test
    fun aNewLaunchReplacesThePendingImageAndReleasesItsBytes() {
        val inbox = AppLaunchInbox()
        inbox.setReady(true)
        val first = byteArrayOf(1, 2, 3)
        val second = byteArrayOf(4, 5)
        inbox.receipt(first)
        inbox.receipt(second)
        assertContentEquals(ByteArray(3), first)
        inbox.clear()
        assertContentEquals(ByteArray(2), second)
        assertTrue(inbox.pending.value.isEmpty())
    }

    @Test
    fun releasesBothTheShortcutAndReceiptAfterSetupCompletes() {
        val inbox = AppLaunchInbox()
        val route = AppRoute.New(QuickEntryType.INCOME)
        val receipt = byteArrayOf(5, 7)
        inbox.route(route)
        inbox.receipt(receipt)
        val (shortcut, image) = inbox.pending.value
        assertFalse(inbox.take(shortcut, onboardingCompleted = false))
        assertFalse(inbox.take(image, onboardingCompleted = false))

        inbox.setReady(true)
        assertEquals(route, (inbox.pending.value.first().event as AppLaunchEvent.Route).destination)
        assertTrue(inbox.take(shortcut, onboardingCompleted = true))
        assertContentEquals(receipt, (inbox.pending.value.single().event as AppLaunchEvent.Receipt).bytes)
        assertTrue(inbox.take(image, onboardingCompleted = true))
        assertTrue(inbox.pending.value.isEmpty())
    }

    @Test
    fun preservesMultipleQueuedReceiptImagesInOrderAcrossOnboarding() {
        val inbox = AppLaunchInbox()
        val first = byteArrayOf(1)
        val second = byteArrayOf(2)
        inbox.receipt(first)
        inbox.receipt(second)
        assertEquals(2, inbox.pending.value.size)
        assertFalse(inbox.take(inbox.pending.value[0], false))
        inbox.setReady(true)
        assertTrue(inbox.take(inbox.pending.value[0], true))
        assertContentEquals(byteArrayOf(1), first)
        assertContentEquals(second, (inbox.pending.value.single().event as AppLaunchEvent.Receipt).bytes)
        inbox.clear()
        assertContentEquals(byteArrayOf(0), second)
    }

    @Test
    fun buildsAnOrderedThreeTemplateSnapshotAndFormatsPrivacySafeLabels() {
        val settings = AppSettings(themeMode = ThemePreference.DARK, defaultPrivacyMask = true, onboardingCompleted = true)
        val templates = listOf(template(4, 9), template(1, 5), template(2, 1), template(3, 3))
        val snapshot = shortcutSnapshot(settings, templates)
        assertEquals(ThemePreference.DARK, snapshot.themeMode)
        assertTrue(snapshot.privacyMaskEnabled)
        assertEquals(listOf("2", "3", "1"), snapshot.pinnedTemplates.map(WidgetTemplateItem::id))
        assertEquals("Rp ••••••", snapshot.pinnedTemplates[0].amountLabel(true))
        assertEquals("Rp 9.007.199.254.740.993", snapshot.pinnedTemplates[0].amountLabel(false))
        assertEquals("", snapshot.pinnedTemplates[0].copy(amount = null).amountLabel(true))
        assertTrue(shortcutSnapshot(settings.copy(onboardingCompleted = false), templates).pinnedTemplates.isEmpty())
    }

    private fun template(id: Long, order: Long) = TransactionTemplate(
        id, TemplateDetails("Template $id", TransactionType.TRANSFER, 9_007_199_254_740_993, 1, 2, adminFee = 2500), order,
    )
}
