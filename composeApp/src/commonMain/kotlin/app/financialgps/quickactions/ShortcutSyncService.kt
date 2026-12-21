package app.financialgps.quickactions

import app.financialgps.data.FinanceStore
import app.financialgps.data.storageDispatcher
import app.financialgps.domain.AccentTheme
import app.financialgps.domain.AppSettings
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.MaskedIdr
import app.financialgps.domain.ThemePreference
import app.financialgps.domain.TransactionTemplate
import app.financialgps.domain.TransactionType
import app.financialgps.domain.formatIdr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal data class WidgetTemplateItem(
    val id: String,
    val name: String,
    val type: TransactionType,
    val amount: Long?,
    val iconKey: String,
    val colorHex: String,
) {
    fun amountLabel(masked: Boolean): String = when {
        amount == null -> ""
        masked -> MaskedIdr
        else -> amount.formatIdr()
    }
}

internal data class WidgetSnapshot(
    val themeMode: ThemePreference = ThemePreference.SYSTEM,
    val privacyMaskEnabled: Boolean = false,
    val pinnedTemplates: List<WidgetTemplateItem> = emptyList(),
    val accentTheme: AccentTheme = AccentTheme.CLASSIC_PERIWINKLE,
    val widgetsEnabled: Boolean = true,
)

internal interface ShortcutSyncService {
    suspend fun pushSnapshot(snapshot: WidgetSnapshot)

    companion object {
        val None = object : ShortcutSyncService {
            override suspend fun pushSnapshot(snapshot: WidgetSnapshot) = Unit
        }
    }
}

internal fun shortcutSnapshot(settings: AppSettings, templates: List<TransactionTemplate>): WidgetSnapshot {
    val items = if (!settings.onboardingCompleted) emptyList() else templates
        .sortedWith(compareBy(TransactionTemplate::sortOrder, TransactionTemplate::id))
        .take(3)
        .map { template ->
            val details = template.details
            val (icon, color) = when (details.type) {
                TransactionType.EXPENSE -> "arrow-up-right" to "#D20F39"
                TransactionType.INCOME -> "arrow-down-left" to "#40A02B"
                TransactionType.TRANSFER -> "arrows-left-right" to "#1E66F5"
            }
            val name = if (settings.defaultPrivacyMask) details.type.name.lowercase().replaceFirstChar(Char::uppercase)
                else details.name
            WidgetTemplateItem(template.id.toString(), name, details.type, details.amount, icon, color)
        }
    return WidgetSnapshot(settings.themeMode, settings.defaultPrivacyMask, items, settings.accentTheme)
}

internal suspend fun ShortcutSyncService.observe(store: FinanceStore) {
    if (this === ShortcutSyncService.None) return
    val settings = store.settings
        .map { AppSettings(themeMode = it.themeMode, accentTheme = it.accentTheme,
            defaultPrivacyMask = it.defaultPrivacyMask, onboardingCompleted = it.onboardingCompleted) }
        .distinctUntilChanged()
    suspend fun push(snapshot: WidgetSnapshot) {
        try {
            pushSnapshot(snapshot)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A launcher can be unavailable independently of the app and its SQLite data.
        }
    }
    suspend fun observeTemplates(scanAvailability: Flow<Boolean> = flowOf(true)) {
        combine(settings, store.templateRevision, scanAvailability, store.featureFlags.observe(FeatureFlag.TEMPLATES)) { current, _, _, templates ->
            shortcutSnapshot(current, if (templates) withContext(storageDispatcher) { store.listTemplates() } else emptyList())
        }.collect(::push)
    }
    if (!store.featureFlags.supports(FeatureFlag.WIDGETS)) observeTemplates()
    else store.featureFlags.observe(FeatureFlag.WIDGETS).collectLatest { enabled ->
        if (enabled) observeTemplates(store.featureFlags.observe(FeatureFlag.OCR))
        else push(WidgetSnapshot(privacyMaskEnabled = true, widgetsEnabled = false))
    }
}
