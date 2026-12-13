package app.financialgps.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.financialgps.MainActivity
import app.financialgps.R
import app.financialgps.data.FinanceStore
import app.financialgps.data.withDatabaseLock
import app.financialgps.domain.ReminderTrigger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Instant

private const val AlarmAction = "app.financialgps.REMINDER_ALARM"
private const val DailyChannel = "daily_reminders"
private const val BillChannel = "bill_reminders"
private const val MaturityChannel = "deposit_maturity"
private const val RecurringChannel = "recurring_transactions"

@Composable
internal actual fun rememberReminderPlatform(): ReminderPlatform {
    val activity = LocalActivity.current as? MainActivity ?: return ReminderPlatform.None
    val prefs = remember(activity) { activity.getSharedPreferences("notification-ui", Context.MODE_PRIVATE) }
    fun checkPermission(): PermissionState = when {
        NotificationManagerCompat.from(activity).areNotificationsEnabled() -> PermissionState.AVAILABLE
        Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("asked", false) -> PermissionState.PROMPT
        else -> PermissionState.DENIED
    }
    fun canScheduleExactly() = Build.VERSION.SDK_INT < 31 ||
        activity.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    val status = remember { MutableStateFlow(checkPermission()) }
    val exact = remember { MutableStateFlow(canScheduleExactly()) }
    val resume = remember { MutableStateFlow(0L) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        status.value = checkPermission()
    }
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status.value = checkPermission()
                exact.value = canScheduleExactly()
                resume.value++
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }
    return remember(activity, request) {
        object : ReminderPlatform {
            override val permission = status
            override val destination = activity.reminderDestination
            override val supportsBriefing = true
            override val canOpenSettings = true
            override val exactScheduleAllowed = exact
            override fun consumeDestination() { destination.value = null }
            override fun notifyRecurring(trigger: ReminderTrigger) = AndroidReminderAlarm.notify(activity, trigger)

            override fun requestPermission() {
                if (Build.VERSION.SDK_INT >= 33 && status.value == PermissionState.PROMPT && !prefs.getBoolean("asked", false)) {
                    prefs.edit().putBoolean("asked", true).apply()
                    request.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            override fun requestExactSchedule() {
                if (Build.VERSION.SDK_INT >= 31 && !canScheduleExactly()) {
                    runCatching {
                        activity.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.fromParts("package", activity.packageName, null)))
                    }
                }
            }

            override fun openSettings() {
                activity.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))
            }

            override suspend fun run(store: FinanceStore) {
                AndroidReminderAlarm.liveStore = store
                try {
                    combine(store.revision, store.settings, resume) { _, settings, _ -> settings }.collectLatest { settings ->
                        if (settings.onboardingCompleted && settings.dailyReminder.enabled && status.value == PermissionState.PROMPT) requestPermission()
                        withContext(Dispatchers.IO) { AndroidReminderAlarm.refresh(activity.applicationContext, store) }
                    }
                } finally {
                    if (AndroidReminderAlarm.liveStore === store) AndroidReminderAlarm.liveStore = null
                }
            }
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val file = context.getDatabasePath("financial-gps.db")
                if (!file.exists()) return@launch
                withDatabaseLock {
                    val store = AndroidReminderAlarm.liveStore ?: FinanceStore(file.absolutePath)
                    val timestamp = intent.getLongExtra("scheduledAt", -1L)
                    if (intent.action == AlarmAction && timestamp >= 0L) {
                        AndroidReminderAlarm.deliver(context, store, Instant.fromEpochMilliseconds(timestamp))
                    }
                    AndroidReminderAlarm.recordDue(context, store)
                    AndroidReminderAlarm.refresh(context, store)
                }
            } catch (failure: Exception) {
                Log.w("BudgetBuddyReminders", "Could not refresh reminder alarms", failure)
            } finally {
                pending.finish()
            }
        }
    }
}

private object AndroidReminderAlarm {
    @Volatile var liveStore: FinanceStore? = null

    fun recordDue(context: Context, store: FinanceStore) {
        val now = Clock.System.now()
        store.recurring.refresh(TimeZone.currentSystemDefault(), scan = false).posted.forEach {
            notify(context, it.notification(now, store.settings.value.defaultPrivacyMask))
        }
    }

    fun refresh(context: Context, store: FinanceStore) = withDatabaseLock {
        registerChannels(context)
        val now = Clock.System.now()
        val next = scheduledReminders(store, now, TimeZone.currentSystemDefault(), supportsBriefing = true)
            .filter { it.at > now }.minOfOrNull(ReminderTrigger::at)
        val manager = context.getSystemService(AlarmManager::class.java)
        val pending = alarm(context, next)
        if (next == null) manager.cancel(pending)
        else try {
            if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilliseconds(), pending)
            } else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilliseconds(), pending)
        } catch (_: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilliseconds(), pending)
        }
    }

    fun deliver(context: Context, store: FinanceStore, scheduled: Instant) {
        val now = Clock.System.now()
        val zone = TimeZone.currentSystemDefault()
        if (now < scheduled || (now - scheduled).inWholeHours >= 3) return
        scheduledReminders(store, Instant.fromEpochMilliseconds(scheduled.toEpochMilliseconds() - 1), zone, supportsBriefing = true)
            .filter { it.at == scheduled && !it.runRecurring }.forEach { trigger ->
                val date = trigger.briefingDate
                if (date == null || (canNotify(context) && store.intelligenceLocal.claimBriefing(date))) notify(context, trigger)
            }
    }

    private fun alarm(context: Context, instant: Instant?): PendingIntent =
        PendingIntent.getBroadcast(context, 11, Intent(context, ReminderReceiver::class.java).setAction(AlarmAction)
            .putExtra("scheduledAt", instant?.toEpochMilliseconds() ?: -1L), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun registerChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val notifications = context.getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannels(listOf(
            NotificationChannel(DailyChannel, context.getString(R.string.daily_reminders_channel), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(BillChannel, context.getString(R.string.bill_alerts_channel), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(MaturityChannel, context.getString(R.string.deposit_maturity_channel), NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(RecurringChannel, context.getString(R.string.recurring_channel), NotificationManager.IMPORTANCE_DEFAULT),
        ))
    }

    private fun canNotify(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED) && context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    fun notify(context: Context, trigger: ReminderTrigger) {
        if (!canNotify(context)) return
        val notifications = context.getSystemService(NotificationManager::class.java)
        registerChannels(context)
        val channel = when {
            trigger.recurringId != null -> RecurringChannel
            trigger.assetId != null -> MaturityChannel
            trigger.accountId != null -> BillChannel
            else -> DailyChannel
        }
        val intent = Intent(context, MainActivity::class.java).setAction("app.financialgps.OPEN_REMINDER")
            .setData(Uri.parse("budgetbuddy://reminder/${trigger.recurringId ?: trigger.assetId ?: trigger.accountId ?: if (trigger.briefingDate != null) "briefing" else "expense"}"))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("account", trigger.accountId ?: 0L)
            .putExtra("asset", trigger.assetId)
            .putExtra("recurring", trigger.recurringId)
            .putExtra("briefing", trigger.briefingDate != null)
        val click = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, channel).setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(trigger.title).setContentText(trigger.body).setAutoCancel(true).setContentIntent(click)
            .setStyle(NotificationCompat.BigTextStyle().bigText(trigger.body)).build()
        notifications.notify(trigger.recurringId ?: trigger.assetId ?: trigger.accountId?.toString() ?: if (trigger.briefingDate != null) "briefing" else DailyChannel, 1, notification)
    }
}
