package app.financialgps.automation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.financialgps.data.FinanceStore
import app.financialgps.data.monitoredFinancialApps
import app.financialgps.sync.AndroidSyncSecrets
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

internal object AndroidFinanceStore {
    @Volatile private var store: FinanceStore? = null

    fun open(context: Context): FinanceStore = store ?: synchronized(this) {
        store ?: FinanceStore(
            context.getDatabasePath("financial-gps.db").absolutePath,
            automationKeys = AndroidSyncSecrets(context.applicationContext, "automation"),
        ).also { store = it }
    }
}

class FinancialNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(notification: StatusBarNotification) {
        val pkg = notification.packageName
        if (pkg !in monitoredFinancialApps) return
        scope.launch {
            try {
                val automation = AndroidFinanceStore.open(applicationContext).automation
                if (!automation.isMonitoring(pkg)) return@launch
                val extras = notification.notification.extras
                val text = listOfNotNull(
                    extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString(),
                    (extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)
                        ?: extras.getCharSequence(android.app.Notification.EXTRA_TEXT))?.toString(),
                ).distinct().joinToString("\n").take(1_000)
                if (text.isBlank()) return@launch
                automation.ingestWithAi(AutomationSource.NOTIFICATION,
                    ProgrammableTransactionPayload(rawText = text, source = pkg,
                        transactionDate = kotlin.time.Instant.fromEpochMilliseconds(notification.postTime).toString()),
                    androidNativeModels(applicationContext).slm, kotlinx.datetime.TimeZone.currentSystemDefault())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // An inaccessible database must not interrupt the system notification listener.
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

@Composable
internal fun rememberAndroidAutomation(context: ComponentActivity): AutomationPlatform {
    var request by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        request?.complete(granted)
        request = null
    }
    val speech = remember(context, permission) {
        AndroidSystemSpeech(context) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) true
            else {
                val wait = CompletableDeferred<Boolean>()
                request = wait
                permission.launch(Manifest.permission.RECORD_AUDIO)
                try { wait.await() } finally { if (request === wait) request = null }
            }
        }
    }
    var refresh by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        context.lifecycle.addObserver(observer)
        onDispose { context.lifecycle.removeObserver(observer) }
    }
    val capture = remember(context, refresh) {
        val power = context.getSystemService(PowerManager::class.java)
        NotificationCaptureControls(
            hasAccess = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context),
            batteryRestricted = power?.isIgnoringBatteryOptimizations(context.packageName) == false || power?.isPowerSaveMode == true,
            installedApps = context.packageManager.getInstalledApplications(0).mapNotNullTo(mutableSetOf()) {
                it.packageName.takeIf(monitoredFinancialApps::containsKey)
            },
            openAccessSettings = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
            openBatterySettings = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${context.packageName}")))
                }.onFailure { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            },
        )
    }
    val models = remember(context) { androidNativeModels(context.applicationContext) }
    return AutomationPlatform(systemSpeech = speech, localSlm = models.slm, notificationCapture = capture,
        whisper = models.whisper?.let { whisper -> remember(speech, whisper) { androidWhisperSpeech(speech.requestPermission, whisper) } },
        models = models.controls, extractPdf = { readAndroidPdf(context, it) })
}

private class AndroidSystemSpeech(val context: Context, val requestPermission: suspend () -> Boolean) : SpeechToTextEngine {
    override val label = "System speech"
    override val usesSystemService = true

    override suspend fun listen(silenceMillis: Long, vocabulary: String): SpeechSession {
        check(requestPermission()) { "Microphone permission is required" }
        val availableOnDevice = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        val recognizer = if (availableOnDevice && Build.VERSION.SDK_INT >= 31) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else SpeechRecognizer.createSpeechRecognizer(context)
        val events = Channel<SpeechEvent>(Channel.BUFFERED)
        fun deliver(text: String?, partial: Boolean) {
            events.trySend(if (partial) SpeechEvent.Partial(text.orEmpty()) else SpeechEvent.Final(text.orEmpty()))
        }
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) { events.trySend(SpeechEvent.Level((rmsdB + 2) / 15)) }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
            override fun onResults(results: Bundle?) = deliver(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull(), false)
            override fun onPartialResults(partialResults: Bundle?) =
                deliver(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull(), true)
            override fun onError(error: Int) {
                events.trySend(SpeechEvent.Failed(when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Try again."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Allow microphone access to use voice entry."
                    else -> "Speech recognition is unavailable. Try again or type the transaction."
                }))
            }
        }
        try {
            recognizer.setRecognitionListener(listener)
            recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMillis)
            })
        } catch (error: Exception) {
            recognizer.destroy()
            throw error
        }
        return object : SpeechSession {
            override val events = events.receiveAsFlow()
            override fun stop() = recognizer.stopListening()
            override fun close() {
                recognizer.destroy()
                events.cancel()
            }
        }
    }
}
