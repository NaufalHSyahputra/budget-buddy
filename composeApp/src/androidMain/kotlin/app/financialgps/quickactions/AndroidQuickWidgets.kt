package app.financialgps.quickactions

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.currentState
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.financialgps.MainActivity
import app.financialgps.R
import app.financialgps.automation.AndroidFinanceStore
import app.financialgps.domain.AccentTheme
import app.financialgps.domain.FeatureFlag
import app.financialgps.domain.MaskedIdr
import app.financialgps.domain.ThemePreference
import app.financialgps.domain.TransactionType
import app.financialgps.ui.theme.AppColors
import app.financialgps.ui.theme.resolveAccentColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val SNAPSHOT_KEY = "snapshot"
private val snapshotKey = stringPreferencesKey(SNAPSHOT_KEY)

@Composable
internal actual fun rememberShortcutSyncService(): ShortcutSyncService {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        object : ShortcutSyncService {
            override suspend fun pushSnapshot(snapshot: WidgetSnapshot) {
                val templates = JSONArray()
                for (item in snapshot.pinnedTemplates) {
                    templates.put(JSONObject().put("id", item.id).put("name", item.name)
                        .put("type", item.type.name).put("amountLabel", item.amountLabel(snapshot.privacyMaskEnabled)))
                }
                val data = JSONObject().put("theme", snapshot.themeMode.key).put("accent", snapshot.accentTheme.key)
                    .put("enabled", snapshot.widgetsEnabled)
                    .put("templates", templates).toString()
                withContext(Dispatchers.IO) {
                    check(context.getSharedPreferences("quick-launcher", Context.MODE_PRIVATE).edit()
                        .putString(SNAPSHOT_KEY, data).commit())
                }
                val manager = GlanceAppWidgetManager(context)
                for (widget in listOf(SmallQuickActionWidget(), MediumQuickActionWidget())) {
                    for (id in manager.getGlanceIds(widget.javaClass)) {
                        updateAppWidgetState(context, id) { state -> state[snapshotKey] = data }
                    }
                    widget.updateAll(context)
                }
            }
        }
    }
}

private data class TemplateLabel(val id: Long, val name: String, val type: TransactionType, val amount: String)
private data class LauncherView(
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val accent: AccentTheme = AccentTheme.CLASSIC_PERIWINKLE,
    val templates: List<TemplateLabel> = emptyList(),
    val enabled: Boolean = true,
)

private fun readWidget(value: String?): LauncherView {
    if (value == null) return LauncherView()
    return runCatching {
        val json = JSONObject(value)
        val items = json.getJSONArray("templates")
        val labels = (0 until minOf(items.length(), 3)).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id").toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            TemplateLabel(id, item.getString("name"), TransactionType.valueOf(item.getString("type")), item.optString("amountLabel"))
        }
        LauncherView(ThemePreference.fromKey(json.optString("theme")), AccentTheme.fromKey(json.optString("accent")),
            labels, json.optBoolean("enabled", true))
    }.getOrDefault(LauncherView())
}

private class SmallQuickActionWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideQuickWidget(context, medium = false)
    }
}

private class MediumQuickActionWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideQuickWidget(context, medium = true)
    }
}

private suspend fun GlanceAppWidget.provideQuickWidget(context: Context, medium: Boolean) {
    val fallback = context.getSharedPreferences("quick-launcher", Context.MODE_PRIVATE).getString(SNAPSHOT_KEY, null)
    val policy = withContext(Dispatchers.IO) {
        runCatching {
            val store = AndroidFinanceStore.open(context.applicationContext)
            val flags = store.featureFlags.flagsState.value
            WidgetPolicy(flags.getValue(FeatureFlag.WIDGETS), flags.getValue(FeatureFlag.OCR),
                store.settings.value.defaultPrivacyMask)
        }.getOrDefault(WidgetPolicy(enabled = false, scan = false, mask = true))
    }
    provideContent {
        val preferences = currentState<Preferences>()
        val cached = readWidget(preferences[snapshotKey] ?: fallback)
        val templates = if (policy.mask) cached.templates.map {
            it.copy(name = it.type.name.lowercase().replaceFirstChar(Char::uppercase),
                amount = it.amount.takeIf(String::isEmpty) ?: MaskedIdr)
        } else cached.templates
        WidgetContent(context, cached.copy(enabled = policy.enabled, templates = templates), medium, policy.scan)
    }
}

private data class WidgetPolicy(val enabled: Boolean, val scan: Boolean, val mask: Boolean)

class SmallQuickActionReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SmallQuickActionWidget()
}

class MediumQuickActionReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MediumQuickActionWidget()
}

private enum class Tile(val label: String, val drawable: Int, val route: AppRoute, val ink: (AppColors) -> Color) {
    EXPENSE("Expense", R.drawable.ph_arrow_up_right, AppRoute.New(QuickEntryType.EXPENSE), AppColors::onErrorContainer),
    INCOME("Income", R.drawable.ph_arrow_down_left, AppRoute.New(QuickEntryType.INCOME), AppColors::onSuccessContainer),
    TRANSFER("Transfer", R.drawable.ph_arrows_left_right, AppRoute.New(QuickEntryType.TRANSFER), AppColors::onTransferContainer),
    SCAN("Scan", R.drawable.ph_scan, AppRoute.Scan, AppColors::primary),
}

private class WidgetPalette(private val theme: ThemePreference, accent: AccentTheme) {
    private val light = resolveAccentColors(accent, false)
    private val dark = resolveAccentColors(accent, true)

    fun color(role: (AppColors) -> Color): ColorProvider = when (theme) {
        ThemePreference.SYSTEM -> DayNightColorProvider(role(light), role(dark))
        ThemePreference.LIGHT -> ColorProvider(role(light))
        ThemePreference.DARK -> ColorProvider(role(dark))
    }
}

@Composable
private fun WidgetContent(context: Context, model: LauncherView, medium: Boolean, showScan: Boolean) {
    val palette = remember(model.theme, model.accent) { WidgetPalette(model.theme, model.accent) }
    val surface = palette.color(AppColors::surface)
    val card = palette.color(AppColors::surfaceContainer)
    val text = palette.color(AppColors::onSurface)
    Column(GlanceModifier.fillMaxSize().background(surface).cornerRadius(16.dp).padding(8.dp)) {
        if (!model.enabled) {
            Text("Widgets are off", style = TextStyle(color = text, fontSize = 12.sp))
            return@Column
        }
        if (medium) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(R.drawable.budgetbuddy_widget_icon), null, GlanceModifier.size(20.dp))
                Spacer(GlanceModifier.width(4.dp))
                Text(context.getString(R.string.app_name), GlanceModifier.defaultWeight(), TextStyle(color = text, fontWeight = FontWeight.Bold, fontSize = 12.sp), maxLines = 1)
                if (showScan) ActionTile(context, Tile.SCAN, palette.color(Tile.SCAN.ink), card,
                    GlanceModifier.width(60.dp).height(25.dp))
            }
            Spacer(GlanceModifier.height(4.dp))
            Row(GlanceModifier.fillMaxWidth()) {
                for (tile in Tile.entries.take(3)) {
                    if (tile != Tile.EXPENSE) Spacer(GlanceModifier.width(4.dp))
                    ActionTile(context, tile, palette.color(tile.ink), card, GlanceModifier.defaultWeight().height(30.dp))
                }
            }
            if (model.templates.isNotEmpty()) {
                Spacer(GlanceModifier.height(4.dp))
                Row(GlanceModifier.fillMaxWidth()) {
                    model.templates.forEachIndexed { index, template ->
                        if (index != 0) Spacer(GlanceModifier.width(4.dp))
                        val tile = Tile.valueOf(template.type.name)
                        Column(
                            GlanceModifier.defaultWeight().background(card).cornerRadius(10.dp).clickable(actionStartActivity(
                                launchIntent(context, AppRoute.Template(template.id)),
                            )).padding(horizontal = 5.dp, vertical = 3.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(ImageProvider(tile.drawable), null, GlanceModifier.size(10.dp), colorFilter = ColorFilter.tint(palette.color(tile.ink)))
                                Spacer(GlanceModifier.width(2.dp))
                                Text(template.name, GlanceModifier.defaultWeight(), style = TextStyle(color = text, fontSize = 10.sp), maxLines = 1)
                            }
                            if (template.amount.isNotEmpty()) Text(template.amount, style = TextStyle(
                                color = text, fontSize = 9.sp, fontFamily = FontFamily.Monospace,
                            ), maxLines = 1)
                        }
                    }
                }
            }
        } else {
            Tile.entries.filter { showScan || it != Tile.SCAN }.chunked(2).forEachIndexed { index, tiles ->
                if (index != 0) Spacer(GlanceModifier.height(8.dp))
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    tiles.forEachIndexed { column, tile ->
                        if (column != 0) Spacer(GlanceModifier.width(8.dp))
                        ActionTile(context, tile, palette.color(tile.ink), card, GlanceModifier.defaultWeight().fillMaxHeight(), stacked = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionTile(context: Context, tile: Tile, color: ColorProvider, background: ColorProvider,
    modifier: GlanceModifier, stacked: Boolean = false,
) {
    Box(modifier.background(background).cornerRadius(14.dp).clickable(actionStartActivity(launchIntent(context, tile.route))),
        contentAlignment = Alignment.Center) {
        if (stacked) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(tile.drawable), null, GlanceModifier.size(17.dp), colorFilter = ColorFilter.tint(color))
                Text(tile.label, style = TextStyle(color = color, fontWeight = FontWeight.Bold, fontSize = 10.sp), maxLines = 1)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(tile.drawable), null, GlanceModifier.size(12.dp), colorFilter = ColorFilter.tint(color))
                Spacer(GlanceModifier.width(3.dp))
                Text(tile.label, style = TextStyle(color = color, fontWeight = FontWeight.Bold, fontSize = 10.sp), maxLines = 1)
            }
        }
    }
}

internal const val WIDGET_ROUTE_EXTRA = "app.financialgps.extra.WIDGET_ROUTE"

private fun launchIntent(context: Context, route: AppRoute) =
    Intent(Intent.ACTION_VIEW, Uri.parse(AppDeepLinkRouter.uri(route)), context, MainActivity::class.java)
        .putExtra(WIDGET_ROUTE_EXTRA, true)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

