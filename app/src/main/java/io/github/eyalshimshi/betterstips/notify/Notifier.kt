package io.github.eyalshimshi.betterstips.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import coil.request.ImageRequest
import coil.request.SuccessResult
import io.github.eyalshimshi.betterstips.AppContainer
import io.github.eyalshimshi.betterstips.MainActivity
import io.github.eyalshimshi.betterstips.R
import io.github.eyalshimshi.betterstips.StipsApp
import io.github.eyalshimshi.betterstips.data.AppSettings
import io.github.eyalshimshi.betterstips.data.ChatDraft
import io.github.eyalshimshi.betterstips.data.api.ApiException
import io.github.eyalshimshi.betterstips.data.api.RateGuard
import io.github.eyalshimshi.betterstips.data.model.Author
import io.github.eyalshimshi.betterstips.data.model.Conversation
import io.github.eyalshimshi.betterstips.data.model.NotificationTarget
import io.github.eyalshimshi.betterstips.data.model.QuestionFocus
import io.github.eyalshimshi.betterstips.data.model.SITE_URL
import io.github.eyalshimshi.betterstips.data.model.StipsNotification
import io.github.eyalshimshi.betterstips.diag.NetLog
import io.github.eyalshimshi.betterstips.ui.lock.DeviceAuth
import io.github.eyalshimshi.betterstips.util.CompatText
import io.github.eyalshimshi.betterstips.util.JumpRules
import io.github.eyalshimshi.betterstips.util.NotificationCategories
import io.github.eyalshimshi.betterstips.util.NotificationKinds
import io.github.eyalshimshi.betterstips.util.NotifyRules
import io.github.eyalshimshi.betterstips.util.ReplyRefs
import io.github.eyalshimshi.betterstips.util.Shortcuts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.security.MessageDigest
import java.util.UUID

/** A check from an alarm has a broadcast's time: about 10 seconds. */
private const val ALARM_BUDGET_MS = 9_000L

/**
 * Phone notifications for Stips updates. Stips has no push service for other apps, so when the user turns this on,
 * Stips+ asks for the unread counts (a tiny request) and fetches lists only when something may be new:
 * - every [AppSettings.checkMinutes] while the phone is awake, from an alarm that doesn't wake it: nothing while the
 *   phone sleeps, and a check as soon as it wakes up (v0.11);
 * - every 15 minutes from a job that Android runs while the phone sleeps too, but holds back (for hours) while it saves
 *   battery, unless the user lets Stips+ run in the background.
 * [NotifyRules] decides what's new.
 */
object Notifier {
    /** One channel per kind of notification (#13), so each can be silenced or given its own sound. */
    private const val CHANNEL_UPDATES = "stips_answers"
    private const val CHANNEL_FLOWERS = "stips_flowers"
    private const val CHANNEL_SYSTEM = "stips_system"
    private const val CHANNEL_MESSAGES = "stips_messages"

    /** v0.2–v0.10's one channel, at default importance (nothing popped up); replaced since v0.11. */
    private const val LEGACY_CHANNEL = "stips_updates"

    /** v0.11–v0.14's channel for everything but messages; split into the three above in v0.15. */
    private const val LEGACY_ACTIVITY_CHANNEL = "stips_activity"

    /**
     * Far above the ids WorkManager gives its own jobs (0, 1, 2…, for the widgets): scheduling a job with a taken id
     * replaces the other job, and WorkManager would have reached v0.2–v0.10's 4201 one day.
     */
    private const val JOB_ID = 2_104_201_000
    private const val LEGACY_JOB_ID = 4201
    private const val JOB_PERIOD_MS = 15 * 60_000L

    const val ACTION_CHECK = "io.github.eyalshimshi.betterstips.action.CHECK_NOTIFICATIONS"
    private const val ALARM_REQUEST = 4202
    private const val TEST_REQUEST = 4203
    private const val MESSAGES_ID = 1

    private const val TAG_UPDATE = "update"
    private const val TAG_QUESTION = "question"
    private const val TAG_CHAT = "chat"
    private const val TAG_CHATS = "chats"
    private const val TAG_TEST = "test"

    private const val PREFS = "notify"
    private const val KEY_KNOWN = "known"
    private const val KEY_RULES = "rulesVersion"
    private const val KEY_LEGACY = "lastNotificationId"
    private const val KEY_CHATS = "chats"
    private const val KEY_MESSAGES = "lastMessagesCount"
    private const val KEY_CHATS_AT = "chatsListedAt"
    private const val KEY_STATUS = "status"
    private const val KEY_RAN_AT = "ranAt"

    /** v0.17 changed what counts as new (Stips+'s own record, not Stips' flag): its first check only takes note. */
    private const val RULES_VERSION = 17

    /** Where a notification's question opens (v0.10): a kind, a count and a time, as [JumpRules] writes them. */
    private const val EXTRA_FOCUS = "io.github.eyalshimshi.betterstips.extra.FOCUS"
    private const val EXTRA_FOCUS_COUNT = "io.github.eyalshimshi.betterstips.extra.FOCUS_COUNT"
    private const val EXTRA_FOCUS_AT = "io.github.eyalshimshi.betterstips.extra.FOCUS_AT"

    /** The bell's notifications a phone notification is about: opening it marks them read (v0.18, #27). */
    private const val EXTRA_IDS = "io.github.eyalshimshi.betterstips.extra.NOTIFICATION_IDS"

    /**
     * This install's own key on its phone notifications' taps (v0.18). MainActivity is open to other apps (it's the
     * launcher's), and any app can start it with any extras, so a notice to show and notifications to mark read are
     * taken from a tap only when it carries the key. Kept in prefs of its own, which nothing clears, so notifications
     * already in the shade keep working.
     */
    private const val EXTRA_KEY = "io.github.eyalshimshi.betterstips.extra.TAP_KEY"
    private const val KEY_PREFS = "notify_tap"
    private const val KEY_TAP = "key"

    @Volatile
    private var cachedTapKey: String? = null

    /** A notice from Stips' team opens over the app with its reason and points, not at its question (v0.18, #27). */
    const val ACTION_TEAM_NOTICE = "io.github.eyalshimshi.betterstips.action.TEAM_NOTICE"
    private const val EXTRA_NOTICE_ID = "io.github.eyalshimshi.betterstips.extra.NOTICE_ID"
    private const val EXTRA_NOTICE_TYPE = "io.github.eyalshimshi.betterstips.extra.NOTICE_TYPE"
    private const val EXTRA_NOTICE_TEXT = "io.github.eyalshimshi.betterstips.extra.NOTICE_TEXT"
    private const val EXTRA_NOTICE_NOTE = "io.github.eyalshimshi.betterstips.extra.NOTICE_NOTE"
    private const val EXTRA_NOTICE_POINTS = "io.github.eyalshimshi.betterstips.extra.NOTICE_POINTS"
    private const val EXTRA_NOTICE_TIME = "io.github.eyalshimshi.betterstips.extra.NOTICE_TIME"
    private const val EXTRA_NOTICE_TARGET = "io.github.eyalshimshi.betterstips.extra.NOTICE_TARGET"

    /** A flower's phone notification in Stips' flower red (v0.18, #27), as `FlowerColors.Petal`. */
    private val FLOWER_COLOR = 0xFFEF5350.toInt()

    /** Reply and Mark as read on a chat's notification (v0.27), handled by [ChatActionReceiver]. */
    const val ACTION_REPLY = "io.github.eyalshimshi.betterstips.action.CHAT_REPLY"
    const val ACTION_MARK_READ = "io.github.eyalshimshi.betterstips.action.CHAT_MARK_READ"
    const val EXTRA_CHAT_USER = "io.github.eyalshimshi.betterstips.extra.CHAT_USER"
    const val EXTRA_CHAT_NAME = "io.github.eyalshimshi.betterstips.extra.CHAT_NAME"
    const val KEY_REPLY_TEXT = "io.github.eyalshimshi.betterstips.extra.REPLY_TEXT"

    /** Stop updates and Mark as read on a question's notification (v0.27, D-218), handled by [UpdateActionReceiver]. */
    const val ACTION_UPDATE_STOP = "io.github.eyalshimshi.betterstips.action.UPDATE_STOP"
    const val ACTION_UPDATE_READ = "io.github.eyalshimshi.betterstips.action.UPDATE_READ"
    private const val EXTRA_UPDATE_TAG = "io.github.eyalshimshi.betterstips.extra.UPDATE_TAG"
    private const val EXTRA_UPDATE_ID = "io.github.eyalshimshi.betterstips.extra.UPDATE_ID"
    private const val EXTRA_UPDATE_QUESTION = "io.github.eyalshimshi.betterstips.extra.UPDATE_QUESTION"

    /** How long "Updates stopped" stays in the shade. */
    private const val STOPPED_SHOWN_MS = 4_000L

    /** The sender's photo on a chat's notification, in px (v0.27): Stips' 200 px copy, drawn as a circle. */
    private const val SENDER_PHOTO_PX = 192
    private const val SENDER_PHOTO_TIMEOUT_MS = 2_500L

    enum class Trigger { Job, Alarm, User }

    /** The app is on screen (MainActivity says): its own counts are fresh, so automatic checks wait. */
    @Volatile
    var appVisible = false

    private val running = Mutex()
    private val _status = MutableStateFlow<NotifyRules.Status?>(null)

    @Volatile
    private var statusLoaded = false

    /** Where a phone notification asked its question to open, or null. */
    fun focusFrom(intent: Intent): QuestionFocus? =
        JumpRules.decode(intent.getStringExtra(EXTRA_FOCUS), intent.getIntExtra(EXTRA_FOCUS_COUNT, -1), intent.getLongExtra(EXTRA_FOCUS_AT, -1L))

    /** The bell's notifications a tapped phone notification was about (v0.18), to mark read; only from Stips+'s own. */
    fun notificationIdsFrom(context: Context, intent: Intent): List<Long> {
        val ids = intent.getLongArrayExtra(EXTRA_IDS) ?: return emptyList()
        return if (fromOwnNotification(context, intent)) ids.toList() else emptyList()
    }

    /**
     * The notice from Stips' team a tapped phone notification shows over the app (v0.18, #27), or null; only from Stips+'s
     * own notifications, so another app can't make one up.
     */
    fun noticeFrom(context: Context, intent: Intent): StipsNotification? {
        if (intent.action != ACTION_TEAM_NOTICE || !fromOwnNotification(context, intent)) return null
        val id = intent.getLongExtra(EXTRA_NOTICE_ID, -1L).takeIf { it > 0 } ?: return null
        return StipsNotification(
            id = id,
            text = intent.getStringExtra(EXTRA_NOTICE_TEXT).orEmpty(),
            type = intent.getStringExtra(EXTRA_NOTICE_TYPE).orEmpty(),
            viewed = true,
            time = intent.getLongExtra(EXTRA_NOTICE_TIME, -1L).takeIf { it > 0 }?.let { Instant.ofEpochMilli(it) },
            target = NotifyRules.decodeTarget(intent.getStringExtra(EXTRA_NOTICE_TARGET)),
            note = intent.getStringExtra(EXTRA_NOTICE_NOTE),
            pointsRemoved = intent.getIntExtra(EXTRA_NOTICE_POINTS, 0),
        )
    }

    /** Updates, flowers and thanks, Stips' messages, and chat messages: all pop up. The old channels go. */
    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        for (old in listOf(LEGACY_CHANNEL, LEGACY_ACTIVITY_CHANNEL)) {
            if (manager.getNotificationChannel(old) != null) manager.deleteNotificationChannel(old)
        }
        val channels = listOf(
            Triple(CHANNEL_UPDATES, R.string.notif_category_updates, R.string.notif_category_updates_summary),
            Triple(CHANNEL_FLOWERS, R.string.notif_category_flowers, R.string.notif_category_flowers_summary),
            Triple(CHANNEL_SYSTEM, R.string.notif_category_system, R.string.notif_category_system_summary),
            Triple(CHANNEL_MESSAGES, R.string.notification_channel_messages, R.string.notification_channel_messages_description),
        )
        for ((id, name, description) in channels) {
            if (manager.getNotificationChannel(id) != null) continue
            val channel = NotificationChannel(id, context.getString(name), NotificationManager.IMPORTANCE_HIGH)
            channel.description = context.getString(description)
            manager.createNotificationChannel(channel)
        }
    }

    /** The channel for a category of Stips notifications (#13). */
    private fun channelOf(category: NotificationCategories.Category): String = when (category) {
        NotificationCategories.Category.Updates -> CHANNEL_UPDATES
        NotificationCategories.Category.FlowersAndThanks -> CHANNEL_FLOWERS
        NotificationCategories.Category.System -> CHANNEL_SYSTEM
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Notifications from Stips+ are off in Android's settings: all of them, or one of its channels. */
    fun blockedInAndroid(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return true
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return listOf(CHANNEL_UPDATES, CHANNEL_FLOWERS, CHANNEL_SYSTEM, CHANNEL_MESSAGES)
            .mapNotNull { manager.getNotificationChannel(it) }
            .any { it.importance == NotificationManager.IMPORTANCE_NONE }
    }

    /** Android lets Stips+ run in the background without saving battery on it, so the checks come on time. */
    fun runsInBackground(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) ?: true

    /** The user restricted Stips+'s background use in Android's settings: no checks run at all. */
    fun backgroundRestricted(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 28 && context.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true

    /** Android's standby group for Stips+ (expert mode): how freely it lets the app work in the background. */
    fun standbyBucket(context: Context): String? {
        if (Build.VERSION.SDK_INT < 28) return null
        val bucket = context.getSystemService(UsageStatsManager::class.java)?.appStandbyBucket ?: return null
        return when (bucket) {
            5 -> "exempted"
            10 -> "active"
            20 -> "working set"
            30 -> "frequent"
            40 -> "rare"
            45 -> "restricted"
            else -> bucket.toString()
        }
    }

    /** Android's own question, "let Stips+ always run in the background?", or the list where that's set. */
    @SuppressLint("BatteryLife")
    fun askToRunInBackground(context: Context) {
        val ask = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName))
        if (start(context, ask)) return
        if (start(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) return
        openAppSettings(context)
    }

    fun openAppSettings(context: Context) {
        start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)))
    }

    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        if (!start(context, intent)) openAppSettings(context)
    }

    /** Android's own settings for message notifications: sound, pop-up, lock screen (v0.12, the DM settings). */
    fun openMessageSettings(context: Context) = openChannelSettings(context, CHANNEL_MESSAGES)

    /** Android's own settings for one kind of Stips notification (#13): sound, pop-up, on or off. */
    fun openCategorySettings(context: Context, category: NotificationCategories.Category) = openChannelSettings(context, channelOf(category))

    private fun openChannelSettings(context: Context, channel: String) {
        ensureChannels(context)
        val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, channel)
        if (!start(context, intent)) openNotificationSettings(context)
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    /**
     * Turns the checks on or off: the 15-minute job, and the alarm while the phone is awake. Safe to call often.
     * Returns false when Android refused the job (it must never crash the app: #1 and #2 were a refused job).
     */
    fun schedule(context: Context, enabled: Boolean, minutes: Int): Boolean {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return !enabled
        return try {
            cancelLegacyJob(context, scheduler)
            if (!enabled) {
                scheduler.cancel(JOB_ID)
                disarm(context)
                // Next time it's turned on, start fresh rather than replaying what arrived meanwhile.
                prefs(context).edit().clear().apply()
                _status.value = null
                return true
            }
            ensureChannels(context)
            arm(context, minutes)
            val component = ComponentName(context, NotificationCheckJob::class.java)
            if (scheduler.getPendingJob(JOB_ID)?.service == component) return true
            val info = JobInfo.Builder(JOB_ID, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(JOB_PERIOD_MS)
                .setPersisted(true)
                .build()
            scheduler.schedule(info) == JobScheduler.RESULT_SUCCESS
        } catch (e: RuntimeException) {
            // SecurityException (a missing permission), IllegalArgumentException or IllegalStateException (job limits).
            NetLog.event("notifications", "job not scheduled: ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    /** The checks as [settings] say: on or off, and how often. */
    fun sync(context: Context, settings: AppSettings): Boolean =
        schedule(context, settings.backgroundNotifications, settings.checkMinutes)

    /** After a check: the next alarm, while the checks are on and someone is signed in (the app restarts it later). */
    fun rearm(context: Context, container: AppContainer) {
        val settings = container.settings.settings.value
        if (settings.backgroundNotifications && container.session.session.value.signedIn) {
            arm(context, settings.checkMinutes)
        } else {
            disarm(context)
        }
    }

    /** v0.2–v0.10's job had id 4201. It goes, but only if it's ours: WorkManager may hold that id by now. */
    private fun cancelLegacyJob(context: Context, scheduler: JobScheduler) {
        val legacy = scheduler.getPendingJob(LEGACY_JOB_ID) ?: return
        if (legacy.service == ComponentName(context, NotificationCheckJob::class.java)) scheduler.cancel(LEGACY_JOB_ID)
    }

    /** The next check while the phone is awake. The alarm doesn't wake the phone: asleep, it waits until it wakes. */
    private fun arm(context: Context, minutes: Int) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val delay = NotifyRules.alarmMs(minutes)
        try {
            if (delay == null) {
                alarms.cancel(alarmIntent(context))
            } else {
                alarms.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + delay, alarmIntent(context))
            }
        } catch (e: RuntimeException) {
            NetLog.event("notifications", "alarm not set: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun disarm(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(alarmIntent(context))
    }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        ALARM_REQUEST,
        Intent(context, NotificationAlarmReceiver::class.java).setAction(ACTION_CHECK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The last check's result, for Settings. */
    fun status(context: Context): StateFlow<NotifyRules.Status?> {
        if (!statusLoaded) {
            statusLoaded = true
            if (_status.value == null) _status.value = NotifyRules.decodeStatus(prefs(context).getString(KEY_STATUS, null))
        }
        return _status.asStateFlow()
    }

    /** When Android last ran a check (the job or the alarm), even one with nothing to do; 0 if never. */
    fun lastRunAt(context: Context): Long = prefs(context).getLong(KEY_RAN_AT, 0L)

    /**
     * One check: from the job, the alarm, or "Check now" ([Trigger.User]). Automatic ones wait while the app is on
     * screen (its own counts are fresh there) and while the request budget is low. Returns what it found, or null when
     * it didn't check.
     */
    suspend fun run(context: Context, container: AppContainer, trigger: Trigger): NotifyRules.Status? {
        val byUser = trigger == Trigger.User
        val name = trigger.name.lowercase()
        if (!byUser) prefs(context).edit().putLong(KEY_RAN_AT, System.currentTimeMillis()).apply()
        val skip = skipReason(context, container, byUser)
        if (skip != null) {
            // Skipping while the app is open is the normal case; logging it would bury the network log.
            if (skip != SKIP_VISIBLE) NetLog.event("notifications", "$name check skipped: $skip")
            return null
        }
        if (!running.tryLock()) return null
        try {
            val status = try {
                val posted = check(context, container)
                val outcome = if (posted > 0) NotifyRules.Outcome.Posted else NotifyRules.Outcome.Nothing
                NotifyRules.Status(System.currentTimeMillis(), outcome, posted)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = (e as? ApiException)?.code ?: e.javaClass.simpleName
                NetLog.event("notifications", "$name check failed: $reason ${e.message.orEmpty().take(80)}")
                NotifyRules.Status(System.currentTimeMillis(), NotifyRules.Outcome.Failed, error = reason)
            }
            prefs(context).edit().putString(KEY_STATUS, NotifyRules.encodeStatus(status)).apply()
            _status.value = status
            return status
        } finally {
            running.unlock()
        }
    }

    private fun skipReason(context: Context, container: AppContainer, byUser: Boolean): String? = when {
        !byUser && !container.settings.settings.value.backgroundNotifications -> "turned off"
        !container.session.session.value.signedIn -> "signed out"
        !canPost(context) -> "Android doesn't allow notifications"
        !byUser && appVisible -> SKIP_VISIBLE
        !byUser && !RateGuard.allowBackground() -> "staying under Stips' request limit"
        else -> null
    }

    private const val SKIP_VISIBLE = "the app is on screen"

    /** Asks Stips what's unread, and posts what's new. Returns how many phone notifications it posted. */
    private suspend fun check(context: Context, container: AppContainer): Int {
        val prefs = prefs(context)
        val now = System.currentTimeMillis()
        val counts = container.repository.unreadCounts()
        var posted = 0

        // Answers, flowers, thanks: the first page, on every check (v0.17). Stips' count of them can't decide that:
        // other apps on the account (the official one, the site) zero it as they read the list, often before a check.
        val me = container.session.session.value.userId
        val seen = container.seenNotifications
        val legacy = if (prefs.contains(KEY_LEGACY)) prefs.getLong(KEY_LEGACY, 0L) else null
        // The first check, and the first under v0.17's rules (they keep what older ones dropped), only take note.
        val first = (!prefs.contains(KEY_KNOWN) && legacy == null) || prefs.getInt(KEY_RULES, 0) < RULES_VERSION
        val list = container.repository.notifications(page = 1)
        if (me != null) seen.learn(me, list)
        val seenInApp = me?.let { seen.lastSeenId(it) } ?: 0L
        val pick = NotifyRules.pick(list, NotifyRules.decode(prefs.getString(KEY_KNOWN, null)), first, legacy, seenInApp)
        pick.read.forEach { cancel(context, TAG_UPDATE, it.toInt()) }
        // One phone notification per question (v0.17), counting all its updates the bell hasn't shown yet.
        val waiting = me?.let { seen.waiting(it).keys }.orEmpty()
        NotificationCategories.rows(pick.post.sortedByDescending { it.id }).forEach { row ->
            val questionId = row.questionId
            val updates = if (questionId == null) {
                row.items
            } else {
                (row.items + list.filter { it.id in waiting && NotificationCategories.groupKey(it) == questionId })
                    .distinctBy { it.id }
                    .sortedByDescending { it.id }
            }
            post(context, row.newest, updates)
            posted++
        }
        prefs.edit().putString(KEY_KNOWN, NotifyRules.encode(pick.known)).putInt(KEY_RULES, RULES_VERSION).remove(KEY_LEGACY).apply()

        // Messages: the chats list when the unread count says something changed; one notification per chat. With
        // message notifications off (v0.12) nothing is kept, so turning them on again doesn't replay old ones.
        val lastUnread = if (prefs.contains(KEY_MESSAGES)) prefs.getInt(KEY_MESSAGES, 0) else null
        val chatsKnown = prefs.getString(KEY_CHATS, null)
        if (!container.settings.settings.value.chatNotifications) {
            if (chatsKnown != null) cancelAll(context, TAG_CHAT, TAG_CHATS)
            prefs.edit().remove(KEY_CHATS).apply()
        } else if (counts.messages <= 0) {
            if ((lastUnread ?: 0) > 0) cancelAll(context, TAG_CHAT, TAG_CHATS)
            prefs.edit().putString(KEY_CHATS, "").apply()
        } else if (NotifyRules.listChats(counts.messages, lastUnread, prefs.getLong(KEY_CHATS_AT, 0L), now)) {
            val chats = try {
                container.repository.conversations(1)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                NetLog.event("notifications", "chats not listed: ${e.javaClass.simpleName}")
                null
            }
            if (chats != null) {
                val pick = NotifyRules.pickChats(chats, NotifyRules.decode(chatsKnown), first = chatsKnown == null)
                pick.read.forEach { cancel(context, TAG_CHAT, it.toInt()) }
                pick.post.forEach { postChat(context, container, it) }
                posted += pick.post.size
                prefs.edit().putString(KEY_CHATS, NotifyRules.encode(pick.known)).putLong(KEY_CHATS_AT, now).apply()
            } else if (lastUnread != null && counts.messages > lastUnread) {
                postMessages(context, counts.messages)
                posted++
            }
        }
        prefs.edit().putInt(KEY_MESSAGES, counts.messages).apply()
        NetLog.event("notifications", "check: ${counts.notifications} notifications, ${counts.messages} messages unread; $posted posted")
        return posted
    }

    /**
     * One notification, or for an update the question's notification (v0.17): a newer burst of answers replaces it,
     * saying in one sentence all the answers that came since the bell was last opened ([updates], newest first; v0.18).
     * Tapping it marks them read in the bell (v0.18); a notice from Stips' team opens over the app in full (#27).
     */
    private fun post(context: Context, notification: StipsNotification, updates: List<StipsNotification> = listOf(notification)) {
        val target = notification.target
        val link = when (target) {
            is NotificationTarget.OpenQuestion -> "$SITE_URL/ask/${target.id}"
            is NotificationTarget.OpenProfile -> "$SITE_URL/profile/${target.id}"
            null -> null
        }
        val questionId = NotificationCategories.groupKey(notification)
        val focus = when {
            target !is NotificationTarget.OpenQuestion -> null
            questionId != null -> NotificationCategories.focusFor(updates)
            else -> JumpRules.focusFor(notification)
        }
        // Stips' team's notices say who they're from, with the team's words and the points taken (v0.13).
        val kind = NotificationKinds.kind(notification)
        val team = NotificationKinds.fromTeam(kind)
        val title = context.getString(if (team) R.string.notification_team_title else R.string.notification_title)
        val said = if (team) {
            listOfNotNull(
                notification.text.takeIf { it.isNotBlank() },
                notification.note?.takeIf { it.isNotBlank() && it != notification.text },
                if (notification.pointsRemoved > 0) context.getString(R.string.notifications_points_removed, notification.pointsRemoved) else null,
            ).joinToString("\n")
        } else if (questionId != null) {
            NotificationCategories.combinedText(updates)
        } else {
            notification.text
        }
        // A question's title as other Stips apps wrote it, emoji and all (v0.27, D-214).
        val text = CompatText.display(said)
        val (tag, id) = if (questionId != null) TAG_QUESTION to questionId.toInt() else TAG_UPDATE to notification.id.toInt()
        val ids = updates.map { it.id }.toLongArray()
        val open = if (team) openNotice(context, notification, id, ids) else openApp(context, link, id, focus, ids)
        val category = NotificationCategories.of(notification)
        val builder = NotificationCompat.Builder(context, channelOf(category))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
        if (kind == NotificationKinds.Kind.Flower) builder.setColor(FLOWER_COLOR)
        if (!team) updateActions(context, category, questionId, tag, id, ids).forEach { builder.addAction(it) }
        notification.time?.let { builder.setWhen(it.toEpochMilli()).setShowWhen(true) }
        show(context, tag, id, builder)
    }

    /**
     * Stop updates and Mark as read on a question's notification (v0.27, D-218); Mark as read alone on a flower's or a
     * thanks message's. Stips' team's notices have neither: they open in full.
     */
    private fun updateActions(
        context: Context,
        category: NotificationCategories.Category,
        questionId: Long?,
        tag: String,
        id: Int,
        ids: LongArray,
    ): List<NotificationCompat.Action> {
        if (category == NotificationCategories.Category.System) return emptyList()
        fun pending(action: String) = PendingIntent.getBroadcast(
            context,
            id,
            Intent(context, UpdateActionReceiver::class.java).apply {
                this.action = action
                // Each notification its own intents, so one's action never lands on another.
                data = Uri.parse("stipsplus://update/$tag/$id")
                putExtra(EXTRA_UPDATE_TAG, tag)
                putExtra(EXTRA_UPDATE_ID, id)
                questionId?.let { putExtra(EXTRA_UPDATE_QUESTION, it) }
                putExtra(EXTRA_IDS, ids)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return buildList {
            if (category == NotificationCategories.Category.Updates && questionId != null) {
                add(
                    NotificationCompat.Action.Builder(R.drawable.ic_notifications_off, context.getString(R.string.notification_stop_updates), pending(ACTION_UPDATE_STOP))
                        .setShowsUserInterface(false)
                        .build(),
                )
            }
            add(
                NotificationCompat.Action.Builder(R.drawable.ic_done, context.getString(R.string.chat_mark_read), pending(ACTION_UPDATE_READ))
                    .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
                    .setShowsUserInterface(false)
                    .build(),
            )
        }
    }

    /**
     * Stop updates or Mark as read, from a question's notification (v0.27, D-218): either way it goes, and its updates
     * are read in the bell, as a tap would make them. Stop updates also tells Stips to send no more about the question,
     * as the question's own switch does, and says for a moment that it did (or, when it couldn't, how to do it there).
     */
    suspend fun onUpdateAction(context: Context, container: AppContainer, intent: Intent) {
        val tag = intent.getStringExtra(EXTRA_UPDATE_TAG) ?: return
        val id = intent.getIntExtra(EXTRA_UPDATE_ID, 0)
        cancel(context, tag, id)
        val ids = intent.getLongArrayExtra(EXTRA_IDS)?.toList().orEmpty()
        container.session.session.value.userId?.let { container.seenNotifications.markHandled(it, ids) }
        if (intent.action != ACTION_UPDATE_STOP) return
        val questionId = intent.getLongExtra(EXTRA_UPDATE_QUESTION, 0L).takeIf { it > 0L } ?: return
        val stopped = try {
            container.repository.setFollowing(questionId, false)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            NetLog.event("notifications", "updates not stopped: ${e.javaClass.simpleName}")
            false
        }
        val text = context.getString(if (stopped) R.string.notification_updates_stopped else R.string.notification_updates_not_stopped)
        val builder = NotificationCompat.Builder(context, channelOf(NotificationCategories.Category.Updates))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSilent(true)
            .setContentIntent(openApp(context, "$SITE_URL/ask/$questionId", id))
            .setAutoCancel(true)
        if (stopped) builder.setTimeoutAfter(STOPPED_SHOWN_MS)
        show(context, tag, id, builder)
    }

    /**
     * One chat: who wrote, with their photo (v0.27), and their last message, as a conversation; a tap opens the chat,
     * and Reply and Mark as read answer from the shade (v0.27). With the chats lock on, those two ask for the phone to be
     * unlocked first (Android 12 and later; before that they're left out).
     */
    private suspend fun postChat(context: Context, container: AppContainer, chat: Conversation) {
        val userId = chat.other.userId ?: return
        val name = chat.other.nickname
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Shortcuts.ACTION_CHAT
            data = Uri.parse(Shortcuts.chatUri(userId, name))
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            // The app's own tap: the chat may show this name until the profile loads (D-209).
            putExtra(EXTRA_KEY, tapKey(context))
        }
        val open = PendingIntent.getActivity(context, userId.toInt(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = ReplyRefs.preview(chat.lastMessage)
        val photo = if (container.settings.settings.value.showImages) senderPhoto(context, container, chat.other) else null
        val sender = Person.Builder()
            .setName(name)
            .setKey("stips:$userId")
            .apply { photo?.let { setIcon(IconCompat.createWithBitmap(it)) } }
            .build()
        val me = Person.Builder().setName(context.getString(R.string.chat_you)).build()
        val style = NotificationCompat.MessagingStyle(me)
            .addMessage(text, chat.time?.toEpochMilli() ?: System.currentTimeMillis(), sender)
        val builder = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(name)
            .setContentText(text)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setNumber(chat.unread)
            .setContentIntent(open)
            .setAutoCancel(true)
        photo?.let { builder.setLargeIcon(it) }
        chatActions(context, container, userId, name).forEach { builder.addAction(it) }
        chat.time?.let { builder.setWhen(it.toEpochMilli()).setShowWhen(true) }
        show(context, TAG_CHAT, userId.toInt(), builder)
        // The chats speak for themselves now.
        cancel(context, TAG_CHATS, MESSAGES_ID)
    }

    /** The sender's photo, cut as a circle (v0.27), from the app's image cache or Stips' CDN; null without one. */
    private suspend fun senderPhoto(context: Context, container: AppContainer, author: Author): Bitmap? {
        val url = author.avatarUrl(large = true) ?: return null
        return try {
            val request = ImageRequest.Builder(context).data(url).size(SENDER_PHOTO_PX).allowHardware(false).build()
            // A slow photo never holds the message back: it's posted without one.
            val result = withTimeoutOrNull(SENDER_PHOTO_TIMEOUT_MS) { container.imageLoader.execute(request) }
            val drawable = (result as? SuccessResult)?.drawable ?: return null
            circle(drawable.toBitmap(SENDER_PHOTO_PX, SENDER_PHOTO_PX, Bitmap.Config.ARGB_8888))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun circle(source: Bitmap): Bitmap {
        val side = minOf(source.width, source.height)
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        Canvas(out).apply {
            drawCircle(side / 2f, side / 2f, side / 2f, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            drawBitmap(source, ((side - source.width) / 2).toFloat(), ((side - source.height) / 2).toFloat(), paint)
        }
        return out
    }

    /** Reply (typed right in the shade) and Mark as read, for the chat with [userId] (v0.27). */
    private fun chatActions(context: Context, container: AppContainer, userId: Long, name: String): List<NotificationCompat.Action> {
        val locked = container.settings.settings.value.chatLock && DeviceAuth.available(context)
        if (locked && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return emptyList()
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val reply = PendingIntent.getBroadcast(
            context,
            userId.toInt(),
            chatActionIntent(context, ACTION_REPLY, userId, name),
            PendingIntent.FLAG_UPDATE_CURRENT or mutable,
        )
        val read = PendingIntent.getBroadcast(
            context,
            userId.toInt(),
            chatActionIntent(context, ACTION_MARK_READ, userId, name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val input = RemoteInput.Builder(KEY_REPLY_TEXT).setLabel(context.getString(R.string.message_hint)).build()
        return listOf(
            NotificationCompat.Action.Builder(R.drawable.ic_reply, context.getString(R.string.action_reply), reply)
                .addRemoteInput(input)
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                .setShowsUserInterface(false)
                .setAuthenticationRequired(locked)
                .build(),
            NotificationCompat.Action.Builder(R.drawable.ic_done, context.getString(R.string.chat_mark_read), read)
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
                .setShowsUserInterface(false)
                .setAuthenticationRequired(locked)
                .build(),
        )
    }

    private fun chatActionIntent(context: Context, action: String, userId: Long, name: String): Intent =
        Intent(context, ChatActionReceiver::class.java).apply {
            this.action = action
            // Each chat its own intent, so one chat's reply never lands in another's.
            data = Uri.parse("stipsplus://chat/$userId")
            putExtra(EXTRA_CHAT_USER, userId)
            putExtra(EXTRA_CHAT_NAME, name)
        }

    /**
     * Reply on a chat's notification (v0.27): [text] goes as a message, as the chat's box would send it; then the chat
     * is read, and its notification goes. When it can't be sent, it's kept as the chat's draft, and the notification
     * says so.
     */
    suspend fun reply(context: Context, container: AppContainer, userId: Long, name: String, text: String?) {
        val message = text?.trim().orEmpty()
        if (message.isEmpty()) {
            cancel(context, TAG_CHAT, userId.toInt())
            return
        }
        try {
            container.repository.sendMessage(userId, message)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            NetLog.event("notifications", "a reply from a notification wasn't sent: ${e.javaClass.simpleName}")
            container.session.session.value.userId?.let { account ->
                val kept = container.chatDrafts.get(account, userId)
                val draft = if (kept == null || kept.text.isBlank()) ChatDraft(message) else kept.copy(text = kept.text.trimEnd() + "\n" + message)
                container.chatDrafts.set(account, userId, draft)
            }
            postReplyFailed(context, userId, name)
            return
        }
        cancel(context, TAG_CHAT, userId.toInt())
        markRead(context, container, userId)
    }

    /** Mark as read on a chat's notification (v0.27): the notification goes at once, and Stips is told. */
    suspend fun markRead(context: Context, container: AppContainer, userId: Long) {
        cancel(context, TAG_CHAT, userId.toInt())
        try {
            container.markChatRead(userId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Still unread on Stips: the next check shows it again.
            NetLog.event("notifications", "a chat wasn't marked read: ${e.javaClass.simpleName}")
        }
    }

    /** A reply from the shade wasn't sent (v0.27): it's the chat's draft now; a tap opens the chat with it. */
    private fun postReplyFailed(context: Context, userId: Long, name: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Shortcuts.ACTION_CHAT
            data = Uri.parse(Shortcuts.chatUri(userId, name))
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_KEY, tapKey(context))
        }
        val open = PendingIntent.getActivity(context, userId.toInt(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = context.getString(R.string.notification_reply_failed)
        val builder = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(name)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .setAutoCancel(true)
        show(context, TAG_CHAT, userId.toInt(), builder)
    }

    /** When the chats list couldn't be read: how many messages are unread. */
    private fun postMessages(context: Context, count: Int) {
        val text = context.resources.getQuantityString(R.plurals.notification_messages, count, count)
        val builder = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_title))
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp(context, "$SITE_URL/messages", MESSAGES_ID))
            .setAutoCancel(true)
        show(context, TAG_CHATS, MESSAGES_ID, builder)
    }

    /** A sample, so the user sees that (and how) notifications arrive. False without Android's permission. */
    fun postTest(context: Context): Boolean {
        if (!canPost(context)) return false
        val builder = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_test_title))
            .setContentText(context.getString(R.string.notification_test_text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp(context, null, TEST_REQUEST))
            .setAutoCancel(true)
        show(context, TAG_TEST, TEST_REQUEST, builder)
        return true
    }

    /** The bell was opened: the notifications about answers, flowers and thanks have been seen. */
    fun clearUpdates(context: Context) {
        cancelAll(context, TAG_UPDATE, TAG_QUESTION)
    }

    /**
     * Signing out (#14): the account's notifications leave the shade (a message's sender and words would stay there
     * for the next person on a shared phone), and what the checks knew is forgotten. The next account's first check
     * only takes note of what's there, as on a first run.
     */
    fun forgetAccount(context: Context) {
        cancelAll(context, TAG_UPDATE, TAG_QUESTION, TAG_CHAT, TAG_CHATS, TAG_TEST)
        prefs(context).edit().clear().apply()
        _status.value = null
    }

    /** A chat was opened: its notification goes, with the general one about messages. */
    fun clearChat(context: Context, userId: Long) {
        cancel(context, TAG_CHAT, userId.toInt())
        cancel(context, TAG_CHATS, MESSAGES_ID)
    }

    private fun show(context: Context, tag: String, id: Int, builder: NotificationCompat.Builder) {
        if (!canPost(context)) return
        ensureChannels(context)
        try {
            NotificationManagerCompat.from(context).notify(tag, id, builder.build())
        } catch (e: SecurityException) {
            // The permission was revoked between the check and now.
        }
    }

    private fun cancel(context: Context, tag: String, id: Int) {
        NotificationManagerCompat.from(context).cancel(tag, id)
    }

    private fun cancelAll(context: Context, vararg tags: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val active = try {
            manager.activeNotifications
        } catch (e: RuntimeException) {
            return
        }
        active.filter { it.tag in tags }.forEach { manager.cancel(it.tag, it.id) }
    }

    private fun openApp(
        context: Context,
        link: String?,
        requestCode: Int,
        focus: QuestionFocus? = null,
        ids: LongArray = LongArray(0),
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (link != null) {
                action = Intent.ACTION_VIEW
                data = Uri.parse(link)
            }
            if (focus != null) {
                putExtra(EXTRA_FOCUS, JumpRules.kind(focus))
                putExtra(EXTRA_FOCUS_COUNT, JumpRules.count(focus))
                putExtra(EXTRA_FOCUS_AT, JumpRules.at(focus))
            }
            if (ids.isNotEmpty()) {
                putExtra(EXTRA_IDS, ids)
                putExtra(EXTRA_KEY, tapKey(context))
            }
        }
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** A notice from Stips' team: the app opens with it in full, its reason and points, over where it was (v0.18, #27). */
    private fun openNotice(context: Context, notice: StipsNotification, requestCode: Int, ids: LongArray): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            action = ACTION_TEAM_NOTICE
            // Each notice its own intent, so two of them don't share one.
            data = Uri.parse("stipsplus://notice/${notice.id}")
            putExtra(EXTRA_NOTICE_ID, notice.id)
            putExtra(EXTRA_NOTICE_TYPE, notice.type)
            putExtra(EXTRA_NOTICE_TEXT, notice.text)
            notice.note?.let { putExtra(EXTRA_NOTICE_NOTE, it) }
            putExtra(EXTRA_NOTICE_POINTS, notice.pointsRemoved)
            putExtra(EXTRA_NOTICE_TIME, notice.time?.toEpochMilli() ?: -1L)
            putExtra(EXTRA_NOTICE_TARGET, NotifyRules.encodeTarget(notice.target))
            putExtra(EXTRA_IDS, ids)
            putExtra(EXTRA_KEY, tapKey(context))
        }
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** This install's key for its notifications' taps, made once (a random UUID, from Android's secure random). */
    private fun tapKey(context: Context): String {
        cachedTapKey?.let { return it }
        return synchronized(this) {
            cachedTapKey ?: run {
                val prefs = context.getSharedPreferences(KEY_PREFS, Context.MODE_PRIVATE)
                val key = prefs.getString(KEY_TAP, null) ?: UUID.randomUUID().toString().also {
                    prefs.edit().putString(KEY_TAP, it).apply()
                }
                cachedTapKey = key
                key
            }
        }
    }

    /** The tap came from one of Stips+'s own phone notifications: it carries this install's key. */
    private fun fromOwnNotification(context: Context, intent: Intent): Boolean {
        val key = intent.getStringExtra(EXTRA_KEY) ?: return false
        return MessageDigest.isEqual(key.toByteArray(), tapKey(context).toByteArray())
    }

    /**
     * [intent] with this install's tap key (v0.27, D-209), for the app's own ways into a chat: its message notifications
     * and the chats widget's rows. Only then is the name in a chat's link shown ([fromOwnTap]).
     */
    fun withTapKey(context: Context, intent: Intent): Intent = intent.putExtra(EXTRA_KEY, tapKey(context))

    /**
     * Whether [intent] came from Stips+ itself (v0.27, D-209): any app can open MainActivity with a chat's link and any
     * name in it (Fallen showed "מערכת סטיפס"), so a name is taken only from a tap that carries the key.
     */
    fun fromOwnTap(context: Context, intent: Intent): Boolean = fromOwnNotification(context, intent)

    private fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Checks every 15 minutes; Android picks the moment in each window, and holds it back while it saves battery. */
class NotificationCheckJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val container = (applicationContext as StipsApp).container
        work = container.appScope.launch {
            try {
                Notifier.run(applicationContext, container, Notifier.Trigger.Job)
            } finally {
                // Android clears alarms on a restart; the job comes back by itself and brings the alarm back.
                Notifier.rearm(applicationContext, container)
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }
}

/** The check while the phone is awake (v0.11): each alarm checks once and sets the next. */
class NotificationAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Notifier.ACTION_CHECK) return
        val app = context.applicationContext as? StipsApp ?: return
        val container = app.container
        val pending = goAsync()
        container.appScope.launch {
            try {
                withTimeoutOrNull(ALARM_BUDGET_MS) { Notifier.run(app, container, Notifier.Trigger.Alarm) }
            } finally {
                Notifier.rearm(app, container)
                pending.finish()
            }
        }
    }
}

/** How long Reply or Mark as read on a notification may take (v0.27): a background broadcast has about a minute. */
private const val CHAT_ACTION_BUDGET_MS = 30_000L

/** Reply and Mark as read on a chat's notification (v0.27); only the app's own notifications reach it. */
class ChatActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val userId = intent.getLongExtra(Notifier.EXTRA_CHAT_USER, 0L).takeIf { it > 0L } ?: return
        val app = context.applicationContext as? StipsApp ?: return
        val container = app.container
        val action = intent.action
        val name = intent.getStringExtra(Notifier.EXTRA_CHAT_NAME).orEmpty()
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifier.KEY_REPLY_TEXT)?.toString()
        val pending = goAsync()
        container.appScope.launch {
            try {
                withTimeoutOrNull(CHAT_ACTION_BUDGET_MS) {
                    when (action) {
                        Notifier.ACTION_REPLY -> Notifier.reply(app, container, userId, name, text)
                        Notifier.ACTION_MARK_READ -> Notifier.markRead(app, container, userId)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** Stop updates and Mark as read on a question's notification (v0.27, D-218); only the app's own notifications reach it. */
class UpdateActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Notifier.ACTION_UPDATE_STOP && intent.action != Notifier.ACTION_UPDATE_READ) return
        val app = context.applicationContext as? StipsApp ?: return
        val container = app.container
        val pending = goAsync()
        container.appScope.launch {
            try {
                withTimeoutOrNull(CHAT_ACTION_BUDGET_MS) { Notifier.onUpdateAction(app, container, intent) }
            } finally {
                pending.finish()
            }
        }
    }
}
