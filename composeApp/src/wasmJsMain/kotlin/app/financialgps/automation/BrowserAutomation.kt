package app.financialgps.automation

import app.financialgps.quickactions.AppDeepLinkRouter
import app.financialgps.quickactions.AppLaunchInbox
import app.financialgps.quickactions.AppRoute
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.io.encoding.Base64
import kotlin.js.JsAny

internal fun browserAutomation(inbox: AppLaunchInbox): AutomationPlatform = AutomationPlatform(
    systemSpeech = BrowserSpeech.takeIf { browserSpeechAvailable() },
    importStatement = { pickBrowserDocument({ name, bytes -> inbox.document(name, Base64.decode(bytes)) }, inbox::unavailable) },
    extractPdf = ::extractBrowserPdf,
)

internal fun handleBrowserAutomation(inbox: AppLaunchInbox): () -> Unit {
    val detach = installBrowserRoutes { address ->
        AppDeepLinkRouter.parse(address)?.let { route ->
            if (route is AppRoute.Automation || route == AppRoute.Voice) {
                inbox.route(route)
                true
            } else false
        } ?: false
    }
    return { runJsCallback(detach) }
}

private object BrowserSpeech : SpeechToTextEngine {
    override val label = "Browser speech"
    override val usesSystemService = true

    override suspend fun listen(silenceMillis: Long, vocabulary: String): SpeechSession {
        val events = Channel<SpeechEvent>(Channel.BUFFERED, BufferOverflow.DROP_OLDEST)
        val session = beginBrowserSpeech(silenceMillis.toInt(),
            { text -> events.trySend(SpeechEvent.Partial(text)); events.trySend(SpeechEvent.Level(0.65f)) },
            { text -> events.trySend(SpeechEvent.Final(text)); events.close() },
            { message -> events.trySend(SpeechEvent.Failed(message)); events.close() },
        )
        return object : SpeechSession {
            override val events = events.receiveAsFlow()
            override fun stop() = finishBrowserSpeech(session, false)
            override fun close() {
                finishBrowserSpeech(session, true)
                events.cancel()
            }
        }
    }
}

private suspend fun extractBrowserPdf(bytes: ByteArray): String = suspendCancellableCoroutine { continuation ->
    val cancel = readBrowserPdf(Base64.encode(bytes), { text ->
        if (continuation.isActive) continuation.resume(text)
    }, { error ->
        if (continuation.isActive) continuation.resumeWithException(IllegalArgumentException(error))
    })
    continuation.invokeOnCancellation { runJsCallback(cancel) }
}

@JsFun("() => Boolean(window.SpeechRecognition || window.webkitSpeechRecognition)")
private external fun browserSpeechAvailable(): Boolean

@JsFun("""
(silenceMillis, partial, final, failed) => {
    const Engine = window.SpeechRecognition || window.webkitSpeechRecognition;
    const entry = new Engine();
    entry.lang = "id-ID";
    entry.interimResults = true;
    entry.continuous = false;
    let timer, transcript = "", done = false;
    const arm = () => {
        clearTimeout(timer);
        timer = setTimeout(() => entry.stop(), silenceMillis);
    };
    entry.onspeechstart = arm;
    entry.onresult = (event) => {
        if (done) return;
        transcript = Array.from(event.results).map(result => result[0].transcript).join(" ");
        partial(transcript);
        arm();
    };
    entry.onend = () => {
        clearTimeout(timer);
        if (!done) { done = true; final(transcript); }
    };
    entry.onerror = (event) => {
        clearTimeout(timer);
        if (!done) {
            done = true;
            failed(event.error === "not-allowed" ? "Allow microphone access to use voice entry." : "Speech recognition could not finish. Try again.");
        }
    };
    entry.start();
    return close => {
        clearTimeout(timer);
        if (close) { done = true; entry.abort(); }
        else if (!done) entry.stop();
    };
}
""")
private external fun beginBrowserSpeech(
    silenceMillis: Int, partial: (String) -> Unit, final: (String) -> Unit, failed: (String) -> Unit,
): JsAny

@JsFun("(session, close) => session(close)")
private external fun finishBrowserSpeech(session: JsAny, close: Boolean)

@JsFun("""
(dispatch) => {
    const automation = new Set(["tx/new", "template/run", "ingest"]);
    const cleanRoute = value => value.replace(/^\/+|\/+$/g, "");
    const route = () => {
        const hash = window.location.hash;
        const query = window.location.search;
        if (hash.startsWith("#/") && (dispatch(hash) || automation.has(cleanRoute(hash.slice(2).split("?")[0])))) {
            const url = new URL(location.href);
            url.hash = "";
            history.replaceState(history.state, "", url);
        } else if (query && (dispatch(query) || new URLSearchParams(query).getAll("route").some(value => automation.has(cleanRoute(value))))) {
            const url = new URL(location.href);
            url.search = "";
            history.replaceState(history.state, "", url);
        }
    };
    route();
    window.addEventListener("hashchange", route);
    return () => window.removeEventListener("hashchange", route);
}
""")
private external fun installBrowserRoutes(dispatch: (String) -> Boolean): JsAny

@JsFun("(callback) => callback()")
private external fun runJsCallback(callback: JsAny)

@JsFun("(ready, failed) => window.fgpsReceipts.pickDocument(ready, failed)")
private external fun pickBrowserDocument(ready: (String, String) -> Unit, failed: () -> Unit)

@JsFun("(bytes, ready, failed) => window.fgpsReceipts.readPdf(bytes, ready, failed)")
private external fun readBrowserPdf(bytes: String, ready: (String) -> Unit, failed: (String) -> Unit): JsAny
