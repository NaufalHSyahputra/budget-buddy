package app.financialgps.quickactions

import app.financialgps.domain.TransactionType
import app.financialgps.domain.FeatureFlag
import app.financialgps.automation.AutomationSource
import app.financialgps.automation.ProgrammableTransactionPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json

internal enum class QuickEntryType(val transactionType: TransactionType?) {
    EXPENSE(TransactionType.EXPENSE),
    INCOME(TransactionType.INCOME),
    TRANSFER(TransactionType.TRANSFER),
    DEBT(null),
}

internal sealed interface AppRoute {
    data class New(val type: QuickEntryType) : AppRoute
    data class Template(val id: Long) : AppRoute
    data object Scan : AppRoute
    data object Templates : AppRoute
    data object Investments : AppRoute
    data object Voice : AppRoute
    data class Automation(val source: AutomationSource, val payload: ProgrammableTransactionPayload) : AppRoute
}

internal object AppDeepLinkRouter {
    private const val schemePrefix = "budgetbuddy://"

    fun parse(uriOrQuery: String): AppRoute? {
        if (uriOrQuery.length > 12_288) return null
        val input = if (uriOrQuery.startsWith("#/")) schemePrefix + uriOrQuery.drop(2)
            else uriOrQuery.substringBefore('#')
        if (input.isEmpty()) return null
        val parameters = query(input.substringAfter('?', ""))
        val uri = input.substringBefore('?')
        val fromScheme = uri.startsWith(schemePrefix, ignoreCase = true)
        if (!fromScheme && uri.isNotEmpty()) return null
        val route = if (fromScheme) uri.drop(schemePrefix.length).trim('/') else parameters?.get("route").orEmpty().trim('/')
        if (route == "voice") return AppRoute.Voice
        val source = when (route) {
            "tx/new" -> AutomationSource.URI_TX
            "template/run" -> AutomationSource.URI_TEMPLATE
            "ingest" -> AutomationSource.URI_INGEST
            else -> null
        }
        if (source != null) {
            val payload = if (parameters == null) ProgrammableTransactionPayload(
                validationError = "This automation link has an invalid query",
            ) else ProgrammableTransactionPayload.parse(parameters) ?: return null
            if (source == AutomationSource.URI_INGEST && payload.rawText.isNullOrBlank() && payload.validationError == null) return null
            return AppRoute.Automation(source, payload)
        }
        val action = if (fromScheme || route.isNotEmpty()) {
            when (route) {
                "transaction/new" -> "new"
                "transaction/scan" -> "scan"
                "templates" -> "templates"
                "investments" -> "investments"
                "transaction/template" -> "template"
                else -> if (route.startsWith("transaction/template/")) "template" else return null
            }
        } else parameters?.get("action")
        if (parameters == null) return null
        return when (action) {
            "new" -> {
                val type = parameters["type"] ?: "expense"
                QuickEntryType.entries.firstOrNull { it.name.equals(type, ignoreCase = true) }?.let(AppRoute::New)
            }
            "template" -> {
                val id = route.substringAfter("transaction/template/", "").ifEmpty {
                    if (fromScheme) "" else parameters["id"].orEmpty()
                }
                id.takeIf { it.isNotEmpty() && it.all { char -> char in '0'..'9' } }
                    ?.toLongOrNull()?.takeIf { it > 0 }?.let(AppRoute::Template)
            }
            "scan" -> AppRoute.Scan
            "templates" -> AppRoute.Templates
            "investments" -> AppRoute.Investments
            else -> null
        }
    }

    fun uri(route: AppRoute): String = schemePrefix + when (route) {
        is AppRoute.New -> "transaction/new?type=${route.type.name.lowercase()}"
        is AppRoute.Template -> "transaction/template/${route.id}"
        AppRoute.Scan -> "transaction/scan"
        AppRoute.Templates -> "templates"
        AppRoute.Investments -> "investments"
        AppRoute.Voice -> "voice"
        is AppRoute.Automation -> {
            val path = when (route.source) {
                AutomationSource.URI_TX -> "tx/new"
                AutomationSource.URI_TEMPLATE -> "template/run"
                AutomationSource.URI_INGEST -> "ingest"
                else -> error("This source has no URI route")
            }
            val payload = Json.encodeToString(ProgrammableTransactionPayload.serializer(), route.payload)
            val encoded = payload.encodeToByteArray().joinToString("") { byte ->
                "%" + byte.toUByte().toString(16).padStart(2, '0')
            }
            "$path?payload=$encoded"
        }
    }

    private fun query(raw: String): Map<String, String>? {
        if (raw.isEmpty()) return emptyMap()
        val fields = mutableMapOf<String, String>()
        for (part in raw.split('&')) {
            val key = decode(part.substringBefore('='))?.takeIf(String::isNotEmpty) ?: return null
            val value = decode(part.substringAfter('=', "")) ?: return null
            if (fields.put(key, value) != null) return null
        }
        return fields
    }

    private fun decode(value: String): String? = runCatching {
        val bytes = ArrayList<Byte>(value.length)
        var index = 0
        while (index < value.length) {
            when (val char = value[index]) {
                '%' -> {
                    require(index + 2 < value.length)
                    val high = value[index + 1].takeIf { it.code <= 127 }?.digitToIntOrNull(16) ?: error("Invalid URL encoding")
                    val low = value[index + 2].takeIf { it.code <= 127 }?.digitToIntOrNull(16) ?: error("Invalid URL encoding")
                    bytes.add((high * 16 + low).toByte())
                    index += 3
                }
                '+' -> {
                    bytes.add(' '.code.toByte())
                    index++
                }
                else -> {
                    require(char.code <= 127)
                    bytes.add(char.code.toByte())
                    index++
                }
            }
        }
        bytes.toByteArray().decodeToString(throwOnInvalidSequence = true).also { value ->
            require(value.none { it == '\u0000' })
        }
    }.getOrNull()
}

internal sealed interface AppLaunchEvent {
    class Route(val destination: AppRoute, val onTaken: (() -> Unit)?, val fromWidget: Boolean = false) : AppLaunchEvent {
        fun available(receiptSupported: Boolean, enabled: (FeatureFlag) -> Boolean): Boolean =
            (!fromWidget || enabled(FeatureFlag.WIDGETS)) && when (destination) {
                AppRoute.Scan -> receiptSupported
                is AppRoute.Template, AppRoute.Templates -> enabled(FeatureFlag.TEMPLATES)
                AppRoute.Investments -> enabled(FeatureFlag.INVESTMENTS)
                is AppRoute.New -> destination.type != QuickEntryType.DEBT || enabled(FeatureFlag.DEBT)
                AppRoute.Voice -> enabled(FeatureFlag.VOICE)
                is AppRoute.Automation -> enabled(FeatureFlag.URI_AUTOMATION)
            }
    }
    class Document(val name: String, val bytes: ByteArray, val shared: Boolean) : AppLaunchEvent
    class Receipt(val bytes: ByteArray, val shared: Boolean = false) : AppLaunchEvent
    class ImageUnavailable : AppLaunchEvent
}

internal class AppLaunchDelivery(val event: AppLaunchEvent, val waitForFreeSheet: Boolean)

/** Queues setup-time launches in order. An explicit warm launch takes precedence over that queue. */
internal class AppLaunchInbox {
    private val current = MutableStateFlow<List<AppLaunchDelivery>>(emptyList())
    private val ready = MutableStateFlow(false)
    val pending = current.asStateFlow()

    fun setReady(value: Boolean) { ready.value = value }
    fun route(route: AppRoute, onTaken: (() -> Unit)? = null) = offer(AppLaunchEvent.Route(route, onTaken))
    fun widgetRoute(route: AppRoute) = offer(AppLaunchEvent.Route(route, onTaken = null, fromWidget = true))
    fun receipt(bytes: ByteArray) = receipt(bytes, shared = false)
    fun receipt(bytes: ByteArray, shared: Boolean) = offer(AppLaunchEvent.Receipt(bytes, shared))
    fun document(name: String, bytes: ByteArray, shared: Boolean = false) = offer(AppLaunchEvent.Document(name, bytes, shared))
    fun unavailable() = offer(AppLaunchEvent.ImageUnavailable())

    private fun offer(event: AppLaunchEvent) {
        val deferred = !ready.value || event is AppLaunchEvent.Route && event.destination is AppRoute.Automation
        val delivery = AppLaunchDelivery(event, waitForFreeSheet = deferred)
        if (deferred) {
            current.update { it + delivery }
        } else {
            val replaced = current.getAndUpdate { listOf(delivery) + it.filter(AppLaunchDelivery::waitForFreeSheet) }
            replaced.filterNot(AppLaunchDelivery::waitForFreeSheet).forEach(::purge)
        }
    }

    fun take(delivery: AppLaunchDelivery, onboardingCompleted: Boolean): Boolean {
        if (!onboardingCompleted) return false
        while (true) {
            val all = current.value
            if (all.firstOrNull() !== delivery) return false
            if (current.compareAndSet(all, all.drop(1))) {
                (delivery.event as? AppLaunchEvent.Route)?.onTaken?.invoke()
                return true
            }
        }
    }

    fun clear() {
        current.getAndUpdate { emptyList() }.forEach(::purge)
    }

    private fun purge(delivery: AppLaunchDelivery) {
        (delivery.event as? AppLaunchEvent.Receipt)?.bytes?.fill(0)
        (delivery.event as? AppLaunchEvent.Document)?.bytes?.fill(0)
    }
}
