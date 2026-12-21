package app.financialgps.automation

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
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
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.financialgps.data.FinanceStore
import app.financialgps.data.monitoredFinancialApps
import app.financialgps.domain.FeatureFlag
import app.financialgps.sync.AndroidSyncSecrets
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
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

private val notificationCaptureSession = NotificationCaptureSession()

private fun Context.hasCaptureListenerAccess(): Boolean =
    getSystemService(NotificationManager::class.java)
        ?.isNotificationListenerAccessGranted(ComponentName(this, FinancialNotificationListener::class.java)) == true

class FinancialNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onListenerConnected() {
        super.onListenerConnected()
        notificationCaptureSession.connected()
    }

    override fun onNotificationPosted(notification: StatusBarNotification) {
        val pkg = notification.packageName
        if (pkg == packageName) return
        scope.launch {
            var event: Any? = null
            try {
                val store = withContext(Dispatchers.IO) {
                    if (!hasCaptureListenerAccess()) return@withContext null
                    AndroidFinanceStore.open(applicationContext).takeIf {
                        it.featureFlags.isEnabled(FeatureFlag.NOTIFICATIONS) && it.automation.isMonitoring(pkg)
                    }
                } ?: return@launch
                // A group summary can arrive after its child and overwrite the child's status.
                // Keep the existing ingestion path for summaries that carry transaction details.
                if (notification.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0) {
                    event = notificationCaptureSession.beginEvent()
                }
                val draft = withContext(Dispatchers.IO) {
                    if (!hasCaptureListenerAccess() || !store.featureFlags.isEnabled(FeatureFlag.NOTIFICATIONS) ||
                        !store.automation.isMonitoring(pkg)) return@withContext null
                    val extras = notification.notification.extras
                    val text = listOfNotNull(
                        extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
                        (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString(),
                    ).distinct().joinToString("\n").take(1_000)
                    if (text.isBlank()) return@withContext null
                    store.automation.ingestWithAi(
                        AutomationSource.NOTIFICATION,
                        ProgrammableTransactionPayload(rawText = text, source = pkg,
                            transactionDate = kotlin.time.Instant.fromEpochMilliseconds(notification.postTime).toString(),
                            notificationKey = notification.key),
                        androidNativeModels(applicationContext).slm, kotlinx.datetime.TimeZone.currentSystemDefault(),
                        onIssue = { Log.w("BudgetBuddyCapture", it.name) },
                        canCapture = {
                            hasCaptureListenerAccess() && store.featureFlags.isEnabled(FeatureFlag.NOTIFICATIONS) &&
                                notificationCaptureSession.status.value.listener == NotificationListenerState.CONNECTED
                        },
                    )
                }
                event?.let {
                    val outcome = if (draft?.status == StagingStatus.PENDING) NotificationEventOutcome.DRAFT_STAGED
                        else NotificationEventOutcome.NO_NEW_DRAFT
                    notificationCaptureSession.completeEvent(it, outcome)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                event?.let { notificationCaptureSession.completeEvent(it, NotificationEventOutcome.FAILED) }
                Log.w("BudgetBuddyCapture", "INGESTION_FAILED")
            }
        }
    }

    override fun onListenerDisconnected() {
        scope.coroutineContext.cancelChildren()
        notificationCaptureSession.disconnected()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        scope.cancel()
        notificationCaptureSession.disconnected()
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
                val wait = request ?: CompletableDeferred<Boolean>().also {
                    request = it
                    try {
                        permission.launch(Manifest.permission.RECORD_AUDIO)
                    } catch (error: Exception) {
                        request = null
                        throw error
                    }
                }
                wait.await()
            }
        }
    }
    var refresh by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        context.lifecycle.addObserver(observer)
        onDispose { context.lifecycle.removeObserver(observer) }
    }
    val capture = remember(context, refresh) { lazy {
        val power = context.getSystemService(PowerManager::class.java)
        val controls = NotificationCaptureControls(
            hasAccess = context::hasCaptureListenerAccess,
            status = notificationCaptureSession.status,
            batteryRestricted = power?.isIgnoringBatteryOptimizations(context.packageName) == false || power?.isPowerSaveMode == true,
            installedLaunchableApps = { withContext(Dispatchers.IO) { context.packageManager
                .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .mapNotNull { info ->
                    val appId = info.activityInfo.packageName
                    if (appId == context.packageName) null
                    else InstalledAppInfo(appId, info.loadLabel(context.packageManager).toString(),
                        appId in monitoredFinancialApps)
                }
                .distinctBy(InstalledAppInfo::packageName)
                .sortedBy { it.label.lowercase() } } },
            openAccessSettings = {
                val listener = ComponentName(context, FinancialNotificationListener::class.java)
                val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener.flattenToString())
                listOf(detail, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)).any { intent ->
                    try {
                        context.startActivity(intent)
                        true
                    } catch (_: android.content.ActivityNotFoundException) {
                        false
                    } catch (_: SecurityException) {
                        false
                    }
                }
            },
            openBatterySettings = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${context.packageName}")))
                }.onFailure { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            },
        )
        controls
    } }
    val models = remember(context) { androidNativeModels(context.applicationContext) }
    val whisper = remember(speech, models) { androidWhisperSpeech(speech.requestPermission, models.whisper) }
    return AutomationPlatform(systemSpeech = speech, localSlm = models.slm, notificationControls = { capture.value },
        whisper = whisper, modelControls = { models.controls }, extractPdf = { readAndroidPdf(context, it) })
}

private class AndroidSystemSpeech(val context: Context, val requestPermission: suspend () -> Boolean) : SpeechToTextEngine {
    override val label = "System speech"
    override val usesSystemService = true
    override val available get() = onDeviceAvailable() || SpeechRecognizer.isRecognitionAvailable(context)

    private fun onDeviceAvailable() = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    override suspend fun listen(silenceMillis: Long, vocabulary: String): SpeechSession {
        check(available) { "Speech recognition is unavailable" }
        if (!requestPermission()) throw MicrophonePermissionDenied()
        val events = Channel<SpeechEvent>(Channel.BUFFERED, BufferOverflow.DROP_OLDEST)
        var current: SpeechRecognizer? = null
        var receivedSpeech = false
        var finished = false
        val fallbackErrors = setOf(
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_CLIENT,
        )
        fun finish(event: SpeechEvent) {
            if (finished) return
            finished = true
            events.trySend(event)
            events.close()
        }
        fun fail(error: Int) {
            finish(SpeechEvent.Failed(when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Try again."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Allow microphone access to use voice entry."
                else -> "Speech recognition is unavailable. Try again or type the transaction."
            }))
        }

        fun start(onDevice: Boolean) {
            val recognizer = if (onDevice && Build.VERSION.SDK_INT >= 31) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else SpeechRecognizer.createSpeechRecognizer(context)
            current = recognizer
            fun deliver(results: Bundle?, partial: Boolean) {
                if (current !== recognizer || finished) return
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isNotBlank()) receivedSpeech = true
                if (partial) events.trySend(SpeechEvent.Partial(text)) else finish(SpeechEvent.Final(text))
            }
            try {
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) {
                        if (current === recognizer && !finished) events.trySend(SpeechEvent.Level((rmsdB + 2) / 15))
                    }
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                    override fun onResults(results: Bundle?) = deliver(results, false)
                    override fun onPartialResults(partialResults: Bundle?) = deliver(partialResults, true)
                    override fun onError(error: Int) {
                        if (current !== recognizer || finished) return
                        if (onDevice && !receivedSpeech && error in fallbackErrors) {
                            current = null
                            recognizer.destroy()
                            runCatching { start(false) }.onFailure { fail(error) }
                        } else fail(error)
                    }
                })
                recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
                    if (onDevice) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMillis)
                })
            } catch (error: Exception) {
                current = null
                recognizer.destroy()
                throw error
            }
        }

        try {
            if (onDeviceAvailable()) runCatching { start(true) }.getOrElse { start(false) }
            else start(false)
        } catch (error: Exception) {
            events.cancel()
            throw error
        }
        return object : SpeechSession {
            override val events = events.receiveAsFlow()
            override fun stop() { current?.stopListening() }
            override fun close() {
                finished = true
                val recognizer = current
                current = null
                recognizer?.destroy()
                events.cancel()
            }
        }
    }
}
