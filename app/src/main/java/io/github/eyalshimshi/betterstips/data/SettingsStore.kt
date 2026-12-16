package io.github.eyalshimshi.betterstips.data

import android.content.Context
import android.content.SharedPreferences
import io.github.eyalshimshi.betterstips.SpecialAccounts
import io.github.eyalshimshi.betterstips.data.model.HotWindow
import io.github.eyalshimshi.betterstips.util.PrivacyRules
import io.github.eyalshimshi.betterstips.util.SearchTab
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { System, Light, Dark }

/** What Home shows below the channel chips (#8). */
enum class HomeLayout {
    /** The hottest questions as big cards, then the New feed (the default since v0.2). */
    HotAndNew,

    /** Like the website: the hottest questions, then sections of questions by topic, and no New feed. */
    LikeWebsite,

    /** Only the New feed. */
    NewOnly,
}

/** The tab the app opens on (#8). */
enum class StartTab { Home, PenPals, Chats, Profile }


/** How much Stips+ animates (#18): three presets, or each kind of animation picked by hand ([Custom]). */
enum class MotionPreset { Full, Less, Off, Custom }

/**
 * Which animations play (#18). [screens]: moving between screens, with the bottom bar, the intro and full-screen
 * covers; [jumps]: scrolling to an answer or a message that a reply or a notification points at; [scrolls]: back to
 * the top (tapping the open tab, refreshing) and the thread's ↓/↑ button; [glow]: the light on what was jumped to;
 * [elements]: buttons appearing, graphs and gauges filling, new questions sliding in, the Live dot. [quick] makes
 * jumps, scrolls and the glow faster. [search]: Home's search bar unfolding into the search screen, and back (v0.26),
 * which "Less" keeps too. Pure.
 */
data class Motion(
    val screens: Boolean = true,
    val jumps: Boolean = true,
    val scrolls: Boolean = true,
    val glow: Boolean = true,
    val elements: Boolean = true,
    val quick: Boolean = false,
    val search: Boolean = true,
) {
    /** How long timed animations take, as a share of their usual time. */
    val pace: Float get() = if (quick) QUICK_PACE else 1f

    fun toBits(): Int = listOf(screens, jumps, scrolls, glow, elements, quick, search)
        .foldIndexed(SAVED_WITH_SEARCH) { i, bits, on -> if (on) bits or (1 shl i) else bits }

    companion object {
        const val QUICK_PACE = 0.55f

        /** Marks bits saved since [search] was added (v0.26); older ones had no such bit, and get it on. */
        private const val SAVED_WITH_SEARCH = 1 shl 7

        val FULL = Motion()

        /** The owner's "less" (#18): no screen transitions; jumps, scrolls, the glow, moving elements and search stay, faster. */
        val LESS = Motion(screens = false, quick = true)
        val OFF = Motion(screens = false, jumps = false, scrolls = false, glow = false, elements = false, search = false)

        fun of(preset: MotionPreset, custom: Motion): Motion = when (preset) {
            MotionPreset.Full -> FULL
            MotionPreset.Less -> LESS
            MotionPreset.Off -> OFF
            MotionPreset.Custom -> custom
        }

        fun fromBits(bits: Int): Motion {
            fun on(i: Int) = bits and (1 shl i) != 0
            return Motion(on(0), on(1), on(2), on(3), on(4), on(5), search = bits and SAVED_WITH_SEARCH == 0 || on(6))
        }

        /**
         * The saved preset; v0.14 and earlier had one switch: off is [MotionPreset.Off], and on is the default,
         * [MotionPreset.Less] since v0.16 (the owner's ask: closer to Stips itself).
         */
        fun presetFrom(saved: String?, legacyAnimations: Boolean): MotionPreset =
            MotionPreset.entries.firstOrNull { it.name == saved } ?: if (legacyAnimations) MotionPreset.Less else MotionPreset.Off
    }
}

/** What swiping a question in a list does (#18); [PrivateReply] messages the asker about it (v0.18). */
enum class QuestionSwipe { None, Pin, Follow, PrivateReply, Share, CopyLink, OpenOnSite, Export, History, Report, Hide, HideUser }

/**
 * What swiping an answer to the left does (#18); swiping it to the right replies (easy reply). [PrivateReply] messages
 * the answerer about the question (v0.18), a swipe only, not in the answer's ⋮ menu. No "delete" (#34): Stips lets you
 * detach your answer, not delete it; a saved "Delete" falls back to the default. [Copy] copies its text (#38).
 */
enum class AnswerSwipe { None, Edit, Detach, History, PrivateReply, Report, Hide, HideUser, Copy }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val pureBlack: Boolean = false,
    val dynamicColor: Boolean = true,
    val accent: Int = DEFAULT_ACCENT,
    val showImages: Boolean = true,
    /** How much the app animates (#18); [customMotion] is what "Customized" plays. See [motion]. Less since v0.16. */
    val motionPreset: MotionPreset = MotionPreset.Less,
    val customMotion: Motion = Motion.FULL,
    /** New questions appear on Home by themselves (polls every [liveIntervalSeconds] while Home is open). */
    val autoRefreshNew: Boolean = false,
    /** New posts appear on Pen pals by themselves, at the same rate, while it's open (v0.16). */
    val penPalsLive: Boolean = false,
    /** Phone notifications: Stips+ checks every [checkMinutes] while the phone is awake, and every 15 minutes anyway. */
    val backgroundNotifications: Boolean = false,
    /** Minutes between checks while the phone is awake: one of [CHECK_MINUTES]; 15 leaves only the job (v0.11). */
    val checkMinutes: Int = DEFAULT_CHECK_MINUTES,
    /** The one-time offer to turn phone notifications on (or let them run in the background) was answered (v0.11). */
    val notificationsPrompted: Boolean = false,
    /** Live: seconds between checks, [LIVE_MIN_SECONDS] to [LIVE_MAX_SECONDS] (#4). */
    val liveIntervalSeconds: Int = LIVE_MAX_SECONDS,
    /** Anonymous mode: answers and questions go out anonymously until this time (epoch ms); 0 is off (#4). */
    val anonymousUntil: Long = 0L,
    /**
     * Expert mode (#8): diagnostics, load times, and ids and server data on questions, answers and profiles. Since v0.27
     * only on the developer's account ([forAccount], D-208).
     */
    val expertMode: Boolean = false,
    /** Times under an hour count up every second on screen, from the phone's clock (#8); on since v0.16. */
    val liveTimes: Boolean = true,
    val homeLayout: HomeLayout = HomeLayout.HotAndNew,
    /** How many hot questions Home shows: one of [HOT_COUNTS]. */
    val hotCount: Int = 5,
    /** The time window of Home's hot questions: one of [HOT_WINDOWS] (in a channel, Stips' own week/month apply). */
    val hotWindow: HotWindow = HotWindow.Now,
    val showChannelChips: Boolean = true,
    val startTab: StartTab = StartTab.Home,
    /** Swipe an answer to the right to reply to it with Stips' carets (v0.10). */
    val easyReply: Boolean = true,
    /** Answers that point up with carets show the answer they reply to (v0.10). */
    val replyQuotes: Boolean = true,
    /** The opening carets of an answer shown with its quote are left out (v0.11); on since v0.16, the owner's ask. */
    val hideReplyCarets: Boolean = true,
    /** Easy reply in private chats: swipe a message to reply to it with carets (v0.12). Apart from answers' switch. */
    val chatEasyReply: Boolean = true,
    /** Chat messages that point up with carets show the message they reply to (v0.12). */
    val chatReplyQuotes: Boolean = true,
    /** The opening carets of a chat message shown with its quote are left out (v0.12); on since v0.16. */
    val chatHideReplyCarets: Boolean = true,
    /** Phone notifications include new chat messages (v0.12); off, they're only about answers, flowers and thanks. */
    val chatNotifications: Boolean = true,
    /**
     * The first-run welcome (sign in, or go on as a guest) was answered (#8). Not read since build 34: backups restore
     * it, so the intro's own marker is a file Android never backs up (D-148).
     */
    val onboarded: Boolean = false,
    /** Swiping a question in a list to the right (left to right, in Hebrew too) and to the left (#18). */
    val swipeRight: QuestionSwipe = QuestionSwipe.Pin,
    val swipeLeft: QuestionSwipe = QuestionSwipe.Report,
    /** Swiping an answer to the left (#18): someone else's, and your own. Swiping one to the right replies. */
    val answerSwipe: AnswerSwipe = AnswerSwipe.None,
    val myAnswerSwipe: AnswerSwipe = AnswerSwipe.Edit,
    /** Notifications about questions show the question's title and photo, read from Stips (#13); off by default. */
    val notificationDetails: Boolean = false,
    /** Stips+ asks GitHub once a day whether a newer version is out, and offers it (#25). */
    val checkUpdates: Boolean = true,
    /** Test builds (#41) are offered too, before they're released to everyone; off by default. */
    val testBuilds: Boolean = false,
    /** Your feeds (#40) also show as chips in Home's channel row. */
    val feedChipsOnHome: Boolean = false,
    /** The privacy screen (v0.25): a blank card in recent apps; before Android 13 that blocks screenshots too. */
    val hideInRecents: Boolean = false,
    /** The privacy screen (v0.25): no screenshots or screen recordings of the app. */
    val blockScreenshots: Boolean = false,
    /** Chats open only with the fingerprint, face or screen lock (v0.25); the rest of the app stays open. */
    val chatLock: Boolean = false,
    /** Minutes away from the app before chats lock again: one of [PrivacyRules.LOCK_MINUTES]; 0 is at once. */
    val chatLockMinutes: Int = PrivacyRules.DEFAULT_LOCK_MINUTES,
    /** The tab a search's results open on (#51, v0.26). */
    val searchTab: SearchTab = SearchTab.Questions,
    /** The invisible mark in the bio that shows other Stips+ users the "+" by the name (v0.27, D-211); on by default. */
    val showStipsPlus: Boolean = true,
    /** Each answer's likes and dislikes apart, by their arrows, instead of one score (v0.27, D-213); off by default. */
    val splitVotes: Boolean = false,
) {
    fun anonymousModeOn(now: Long = System.currentTimeMillis()): Boolean = anonymousUntil > now

    /**
     * These settings as [userId]'s account may use them (v0.27, D-208): expert mode only on the developer's account
     * ([SpecialAccounts.isDeveloper]), whatever was stored before; nothing else changes. MainActivity applies it to the
     * settings every screen reads ([io.github.eyalshimshi.betterstips.ui.theme.LocalAppSettings]).
     */
    fun forAccount(userId: Long?): AppSettings =
        if (expertMode && !SpecialAccounts.isDeveloper(userId)) copy(expertMode = false) else this

    /** The animations that play now (#18). */
    val motion: Motion get() = Motion.of(motionPreset, customMotion)

    companion object {
        /**
         * The owner's pick (#5 follow-up): Live at 2 s alone sent 30 calls a minute in #5. At 5 s it takes 12 of the
         * request budget's 30 a minute, leaving the rest for taps; the official app never checks by itself.
         */
        const val LIVE_MIN_SECONDS = 5
        const val LIVE_MAX_SECONDS = 30

        /** The choices for [hotCount]. */
        val HOT_COUNTS = listOf(3, 5, 10)

        /** The choices for [checkMinutes]. */
        val CHECK_MINUTES = listOf(1, 2, 5, 15)
        const val DEFAULT_CHECK_MINUTES = 2

        /** The choices for [hotWindow]: the windows Stips offers on its main hot list. */
        val HOT_WINDOWS = listOf(HotWindow.Now, HotWindow.Today, HotWindow.Week)

        /** Anonymous mode with no end time. */
        const val ANONYMOUS_FOREVER = Long.MAX_VALUE

        /** One Live check is the first New page: about 9.5 KB compressed (SPEC-04 §2.8). */
        private const val LIVE_CHECK_KB = 9.5

        /** Data Live uses in an hour of Home on screen at [seconds] between checks. Pure. */
        fun liveMegabytesPerHour(seconds: Int): Double =
            3_600.0 / seconds.coerceIn(LIVE_MIN_SECONDS, LIVE_MAX_SECONDS) * LIVE_CHECK_KB / 1_024.0

        /** The wait before the next Live check: the chosen rate, doubled after each failed check, at most a minute. Pure. */
        fun liveDelayMs(seconds: Int, misses: Int): Long {
            val base = seconds.coerceIn(LIVE_MIN_SECONDS, LIVE_MAX_SECONDS) * 1_000L
            return (base shl misses.coerceIn(0, 5)).coerceAtMost(60_000L)
        }

        /** Stips green: the fallback seed when dynamic color is off (D-06). */
        val DEFAULT_ACCENT: Int = 0xFF09C286.toInt()

        /** Stips green, then DESIGN-PHILOSOPHY's 8 presets. */
        val ACCENTS: List<Int> = listOf(
            0xFF09C286, 0xFF6750A4, 0xFF0061A4, 0xFF006A6A, 0xFF386A20, 0xFF8B5000, 0xFF9C4146, 0xFFB4236C, 0xFF0038B8,
        ).map { it.toInt() }
    }
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE).also { applyNewDefaults(it) }
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putInt("themeMode", next.themeMode.ordinal)
            .putBoolean("pureBlack", next.pureBlack)
            .putBoolean("dynamicColor", next.dynamicColor)
            .putInt("accent", next.accent)
            .putBoolean("showImages", next.showImages)
            .putString("motionPreset", next.motionPreset.name)
            .putInt("motionCustom", next.customMotion.toBits())
            .putBoolean("autoRefreshNew", next.autoRefreshNew)
            .putBoolean("penPalsLive", next.penPalsLive)
            .putBoolean("backgroundNotifications", next.backgroundNotifications)
            .putInt("checkMinutes", next.checkMinutes)
            .putBoolean("notificationsPrompted", next.notificationsPrompted)
            .putInt("liveIntervalSeconds", next.liveIntervalSeconds)
            .putLong("anonymousUntil", next.anonymousUntil)
            .putBoolean("expertMode", next.expertMode)
            .putBoolean("liveTimes", next.liveTimes)
            .putString("homeLayout", next.homeLayout.name)
            .putInt("hotCount", next.hotCount)
            .putString("hotWindow", next.hotWindow.name)
            .putBoolean("showChannelChips", next.showChannelChips)
            .putString("startTab", next.startTab.name)

            .putBoolean("easyReply", next.easyReply)
            .putBoolean("replyQuotes", next.replyQuotes)
            .putBoolean("hideReplyCarets", next.hideReplyCarets)
            .putBoolean("chatEasyReply", next.chatEasyReply)
            .putBoolean("chatReplyQuotes", next.chatReplyQuotes)
            .putBoolean("chatHideReplyCarets", next.chatHideReplyCarets)
            .putBoolean("chatNotifications", next.chatNotifications)
            .remove("moderatorBadges")
            .putBoolean("onboarded", next.onboarded)
            .putString("swipeRight", next.swipeRight.name)
            .putString("swipeLeft", next.swipeLeft.name)
            .putString("answerSwipe", next.answerSwipe.name)
            .putString("myAnswerSwipe", next.myAnswerSwipe.name)
            .putBoolean("notificationDetails", next.notificationDetails)
            .putBoolean("checkUpdates", next.checkUpdates)
            .putBoolean("testBuilds", next.testBuilds)
            .putBoolean("feedChipsOnHome", next.feedChipsOnHome)
            .putBoolean("hideInRecents", next.hideInRecents)
            .putBoolean("blockScreenshots", next.blockScreenshots)
            .putBoolean("chatLock", next.chatLock)
            .putInt("chatLockMinutes", next.chatLockMinutes)
            .putString("searchTab", next.searchTab.name)
            .putBoolean("showStipsPlus", next.showStipsPlus)
            .putBoolean("splitVotes", next.splitVotes)
            .apply()
    }

    private fun read(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            themeMode = ThemeMode.entries.getOrNull(prefs.getInt("themeMode", 0)) ?: ThemeMode.System,
            pureBlack = prefs.getBoolean("pureBlack", defaults.pureBlack),
            dynamicColor = prefs.getBoolean("dynamicColor", defaults.dynamicColor),
            accent = prefs.getInt("accent", defaults.accent),
            showImages = prefs.getBoolean("showImages", defaults.showImages),
            motionPreset = Motion.presetFrom(prefs.getString("motionPreset", null), prefs.getBoolean("animations", true)),
            customMotion = prefs.getInt("motionCustom", -1).let { if (it < 0) defaults.customMotion else Motion.fromBits(it) },
            autoRefreshNew = prefs.getBoolean("autoRefreshNew", defaults.autoRefreshNew),
            penPalsLive = prefs.getBoolean("penPalsLive", defaults.penPalsLive),
            backgroundNotifications = prefs.getBoolean("backgroundNotifications", defaults.backgroundNotifications),
            checkMinutes = prefs.getInt("checkMinutes", defaults.checkMinutes).takeIf { it in AppSettings.CHECK_MINUTES }
                ?: defaults.checkMinutes,
            notificationsPrompted = prefs.getBoolean("notificationsPrompted", defaults.notificationsPrompted),
            liveIntervalSeconds = prefs.getInt("liveIntervalSeconds", defaults.liveIntervalSeconds)
                .coerceIn(AppSettings.LIVE_MIN_SECONDS, AppSettings.LIVE_MAX_SECONDS),
            anonymousUntil = prefs.getLong("anonymousUntil", defaults.anonymousUntil),
            expertMode = prefs.getBoolean("expertMode", defaults.expertMode),
            liveTimes = prefs.getBoolean("liveTimes", defaults.liveTimes),
            homeLayout = enumOr(prefs.getString("homeLayout", null), defaults.homeLayout),
            hotCount = prefs.getInt("hotCount", defaults.hotCount).takeIf { it in AppSettings.HOT_COUNTS } ?: defaults.hotCount,
            hotWindow = enumOr(prefs.getString("hotWindow", null), defaults.hotWindow).takeIf { it in AppSettings.HOT_WINDOWS }
                ?: defaults.hotWindow,
            showChannelChips = prefs.getBoolean("showChannelChips", defaults.showChannelChips),
            startTab = enumOr(prefs.getString("startTab", null), defaults.startTab),

            easyReply = prefs.getBoolean("easyReply", defaults.easyReply),
            replyQuotes = prefs.getBoolean("replyQuotes", defaults.replyQuotes),
            hideReplyCarets = prefs.getBoolean("hideReplyCarets", defaults.hideReplyCarets),
            chatEasyReply = prefs.getBoolean("chatEasyReply", defaults.chatEasyReply),
            chatReplyQuotes = prefs.getBoolean("chatReplyQuotes", defaults.chatReplyQuotes),
            chatHideReplyCarets = prefs.getBoolean("chatHideReplyCarets", defaults.chatHideReplyCarets),
            chatNotifications = prefs.getBoolean("chatNotifications", defaults.chatNotifications),
            onboarded = prefs.getBoolean("onboarded", defaults.onboarded),
            swipeRight = enumOr(prefs.getString("swipeRight", null), defaults.swipeRight),
            swipeLeft = enumOr(prefs.getString("swipeLeft", null), defaults.swipeLeft),
            answerSwipe = enumOr(prefs.getString("answerSwipe", null), defaults.answerSwipe),
            myAnswerSwipe = enumOr(prefs.getString("myAnswerSwipe", null), defaults.myAnswerSwipe),
            notificationDetails = prefs.getBoolean("notificationDetails", defaults.notificationDetails),
            checkUpdates = prefs.getBoolean("checkUpdates", defaults.checkUpdates),
            testBuilds = prefs.getBoolean("testBuilds", defaults.testBuilds),
            feedChipsOnHome = prefs.getBoolean("feedChipsOnHome", defaults.feedChipsOnHome),
            hideInRecents = prefs.getBoolean("hideInRecents", defaults.hideInRecents),
            blockScreenshots = prefs.getBoolean("blockScreenshots", defaults.blockScreenshots),
            chatLock = prefs.getBoolean("chatLock", defaults.chatLock),
            chatLockMinutes = prefs.getInt("chatLockMinutes", defaults.chatLockMinutes).takeIf { it in PrivacyRules.LOCK_MINUTES }
                ?: defaults.chatLockMinutes,
            searchTab = enumOr(prefs.getString("searchTab", null), defaults.searchTab),
            showStipsPlus = prefs.getBoolean("showStipsPlus", defaults.showStipsPlus),
            splitVotes = prefs.getBoolean("splitVotes", defaults.splitVotes),
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: fallback

    companion object {
        /** The defaults' version the saved settings were brought up to. */
        private const val KEY_DEFAULTS = "defaultsVersion"
        private const val DEFAULTS_VERSION = 16

        /**
         * v0.16's new defaults (the owner's ask): less animations, counting the seconds, and the carets hidden behind
         * their quotes, in answers and in chats. Every change saves all the settings, so a value equal to the old default
         * can't be told from a choice; those move to the new default, once. From [stored], the values to write. Pure.
         */
        fun v16DefaultChanges(stored: Map<String, *>): Map<String, Any> = buildMap {
            if (stored["motionPreset"] == MotionPreset.Full.name) put("motionPreset", MotionPreset.Less.name)
            for (key in listOf("liveTimes", "hideReplyCarets", "chatHideReplyCarets")) {
                if (stored[key] == false) put(key, true)
            }
        }

        private fun applyNewDefaults(prefs: SharedPreferences) {
            if (prefs.getInt(KEY_DEFAULTS, 0) >= DEFAULTS_VERSION) return
            val edit = prefs.edit()
            v16DefaultChanges(prefs.all).forEach { (key, value) ->
                when (value) {
                    is Boolean -> edit.putBoolean(key, value)
                    is String -> edit.putString(key, value)
                }
            }
            // The old order of answers is now picked in each question, for that visit (v0.16).
            edit.remove("answersOrder").putInt(KEY_DEFAULTS, DEFAULTS_VERSION).apply()
        }
    }
}
