package io.github.eyalshimshi.betterstips

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import io.github.eyalshimshi.betterstips.data.AnonymousAnswers
import io.github.eyalshimshi.betterstips.data.AnswerDrafts
import io.github.eyalshimshi.betterstips.data.Announcements
import io.github.eyalshimshi.betterstips.data.AppUpdates
import io.github.eyalshimshi.betterstips.data.BioMarkSync
import io.github.eyalshimshi.betterstips.data.FeatureNews
import io.github.eyalshimshi.betterstips.data.TagFeedStore
import io.github.eyalshimshi.betterstips.data.TagLists
import io.github.eyalshimshi.betterstips.data.FeedWarmer
import io.github.eyalshimshi.betterstips.data.BlockStore
import io.github.eyalshimshi.betterstips.data.ChannelsSource
import io.github.eyalshimshi.betterstips.data.ChatDrafts
import io.github.eyalshimshi.betterstips.data.ChatLock
import io.github.eyalshimshi.betterstips.data.ChatReadMarks
import io.github.eyalshimshi.betterstips.data.ChatUnreadMarks
import io.github.eyalshimshi.betterstips.data.FeedCache
import io.github.eyalshimshi.betterstips.data.ImageLinkResolver
import io.github.eyalshimshi.betterstips.data.LinkPreviews
import io.github.eyalshimshi.betterstips.data.MediaPreviews
import io.github.eyalshimshi.betterstips.data.Tutorials
import io.github.eyalshimshi.betterstips.data.PinnedChats
import io.github.eyalshimshi.betterstips.data.ReadMarks
import io.github.eyalshimshi.betterstips.data.ReplyTargets
import io.github.eyalshimshi.betterstips.data.SavedStore
import io.github.eyalshimshi.betterstips.data.SearchHistory
import io.github.eyalshimshi.betterstips.data.SeenNotifications
import io.github.eyalshimshi.betterstips.data.SessionStore
import io.github.eyalshimshi.betterstips.data.SettingsStore
import io.github.eyalshimshi.betterstips.data.StipsRepository
import io.github.eyalshimshi.betterstips.data.Timings
import io.github.eyalshimshi.betterstips.data.UserBadges
import io.github.eyalshimshi.betterstips.data.VoicePlayer
import io.github.eyalshimshi.betterstips.data.api.CookieGenerationStamp
import io.github.eyalshimshi.betterstips.data.api.NetLogListener
import io.github.eyalshimshi.betterstips.data.api.SessionCookieJar
import io.github.eyalshimshi.betterstips.data.api.StaleCookieGuard
import io.github.eyalshimshi.betterstips.data.api.StipsApi
import io.github.eyalshimshi.betterstips.data.api.UserAgentInterceptor
import io.github.eyalshimshi.betterstips.diag.NetLog
import io.github.eyalshimshi.betterstips.util.CompatText
import io.github.eyalshimshi.betterstips.util.StipsEmoji
import io.github.eyalshimshi.betterstips.widget.ChatsWidgetFeed
import io.github.eyalshimshi.betterstips.widget.HotWidgetFeed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** The app's objects, built once by hand (no dependency-injection framework, playbook §4). */
class AppContainer(private val app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The application context, for work that outlives a screen (image decoding, notifications). */
    val appContext: android.content.Context get() = app

    @Suppress("DEPRECATION")
    val versionName: String = try {
        app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    private val cookieJar = SessionCookieJar()
    private val userAgentText = "StipsPlus/$versionName (Android ${Build.VERSION.RELEASE}; unofficial; +$REPO_URL)"
    private val userAgent = UserAgentInterceptor(userAgentText)

    /**
     * API calls share one HTTP/2 connection, as the official app's do. v0.3 used HTTP/1.1 because #3 looked like a
     * stalled connection; it was Stips' request limit (#5), and HTTP/1.1 only added a TLS handshake per extra
     * connection (about 20 in four minutes). A dead connection still fails within the timeouts and is dropped.
     */
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .addInterceptor(userAgent)
        // A late answer from before a sign-in can't replace its session cookie (#9).
        .addInterceptor(CookieGenerationStamp(cookieJar))
        .addNetworkInterceptor(StaleCookieGuard(cookieJar))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .eventListenerFactory(NetLogListener.factory(verbose = true))
        .build()

    /** Images (cdn.stips.co.il, Unsplash) on their own connections, without cookies, so they never share the API's. */
    private val imageClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(userAgent)
        .connectionPool(ConnectionPool())
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .eventListenerFactory(NetLogListener.factory(verbose = false))
        .build()

    private val api = StipsApi(httpClient)

    /**
     * GitHub, for Stips+'s own updates (#25): its own connections, without cookies, never Stips'. It only reads the list
     * of releases; the APK itself downloads in the browser (v0.20, D-145).
     */
    private val updateClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(userAgent)
            .connectionPool(ConnectionPool())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .eventListenerFactory(NetLogListener.factory(verbose = false))
            .build()
    }

    /** New versions of Stips+ from GitHub (#25); built when the screens first ask, not for the widget or the checks. */
    val updates: AppUpdates by lazy { AppUpdates(app, updateClient, appScope) { settings.settings.value.testBuilds } }

    /** Announcements from Stips+ (#41), read from its repository on GitHub's connections; built when the screens ask. */
    val announcements: Announcements by lazy { Announcements(app, updateClient, appScope) }

    val settings = SettingsStore(app)
    val session = SessionStore(app, api, cookieJar)
    val saved = SavedStore(app)
    val anonymousAnswers = AnonymousAnswers(app)
    val seenNotifications = SeenNotifications(app)
    val timings = Timings()
    val channels = ChannelsSource(app, api)
    val blocks = BlockStore(app)
    val userBadges = UserBadges(app)
    val readMarks = ReadMarks(app)
    val chatReadMarks = ChatReadMarks(app)
    val replyTargets = ReplyTargets(app)
    val repository = StipsRepository(api, session, FeedCache(File(app.filesDir, "feeds")), channels, timings, blocks, userBadges)

    /** Which picture an image link shows (#15): imgbb's small oEmbed answers, without cookies. */
    val imageLinks = ImageLinkResolver(imageClient)

    /** What the cards for YouTube and Spotify links show (v0.27): their sites' oEmbed answers, without cookies. */
    val mediaPreviews: MediaPreviews by lazy { MediaPreviews(imageClient) }

    /** What the cards for Stips question and profile links in chats show (v0.18), once per session each. */
    val linkPreviews = LinkPreviews(repository)

    /** Feature tips (#28): which showed, and which the user has done. */
    val tutorials = Tutorials(app)

    /** Chats pinned on top of Chats (#33), kept on this phone. */
    val pinnedChats = PinnedChats(app)

    /** Your feeds (#40), kept on this phone. */
    val tagFeeds = TagFeedStore(app)

    /** Each tag's lists from Stips, shared by every feed (v0.24): in memory and the app's cache folder. */
    val tagLists = TagLists(repository, session, File(app.cacheDir, "tag_lists"), appScope)

    /** Brings your feeds' lists up to date while the app is on screen, with requests to spare (v0.24). */
    val feedWarmer = FeedWarmer(tagFeeds, tagLists, appScope)

    /** The "Hot right now" widget's list (D-51). */
    val hotWidget = HotWidgetFeed(app, repository, appScope)

    /** The chats widget's list (#8). */
    val chatsWidget = ChatsWidgetFeed(app, repository, session, appScope)

    /** Vocaroo recordings, played in their rows (v0.25); built when a screen first plays one. */
    val voicePlayer: VoicePlayer by lazy { VoicePlayer(app, userAgentText) }

    /** Whether chats are open now, with the chats lock on (v0.25). In memory: each start of the app finds them locked. */
    val chatLock = ChatLock()

    /** Recent question searches (#51), on this phone only; read when search first opens. */
    val searchHistory: SearchHistory by lazy { SearchHistory(app) }

    /** What was typed in each chat and not sent yet (#57), on this phone only; read when chats first open. */
    val chatDrafts: ChatDrafts by lazy { ChatDrafts(app, appScope) }

    /** Answers being written and not posted yet (v0.27), on this phone only; read when a question first opens. */
    val answerDrafts: AnswerDrafts by lazy { AnswerDrafts(app, appScope) }

    /** Chats marked unread by hand (v0.27), on this phone only. */
    val chatUnreadMarks: ChatUnreadMarks by lazy { ChatUnreadMarks(app) }

    /** The invisible Stips+ mark in the signed-in user's bio (v0.27, D-211): checked when the screens open. */
    val bioMarks: BioMarkSync by lazy { BioMarkSync(app, repository, session, settings) }

    /** New options an update brought, with their dots (v0.27, D-217); built when the screens first ask. */
    val featureNews: FeatureNews by lazy { FeatureNews(app) }

    /**
     * Marks the chat with [userId] read (v0.27), from Chats' menu or a message notification: reading its first page is
     * what marks it read on Stips, as opening it does. Its notification and any unread mark go, and the counts follow.
     */
    suspend fun markChatRead(userId: Long) {
        val thread = repository.thread(userId, beforeId = null)
        repository.chatRead(userId)
        thread.messages.lastOrNull()?.let { chatReadMarks.markSeen(userId, it.id) }
        session.session.value.userId?.let { chatUnreadMarks.mark(it, userId, false) }
        io.github.eyalshimshi.betterstips.notify.Notifier.clearChat(app, userId)
        try {
            repository.unreadCounts()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The next check brings the counts.
        }
    }

    val imageLoader: ImageLoader = ImageLoader.Builder(app)
        .okHttpClient(imageClient)
        .memoryCache { MemoryCache.Builder(app).maxSizePercent(0.2).build() }
        .diskCache { DiskCache.Builder().directory(File(app.cacheDir, "images")).maxSizeBytes(64L * 1024 * 1024).build() }
        .crossfade(true)
        // GIFs and stickers other Stips apps post move (v0.27): Android's own decoder from Android 9, Coil's before.
        .components { add(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ImageDecoderDecoder.Factory() else GifDecoder.Factory()) }
        .build()

    /** Runs for every process start, including the widget's and the notification check's: nothing that costs requests. */
    fun start() {
        // Read on first use (a chat with a :code: in it), or early by warmUp(); a file in the app, not a request (#22).
        StipsEmoji.source { app.assets.open(StipsEmoji.ASSET).bufferedReader().useLines { StipsEmoji.parse(it) } }
        // Other Stips apps' emoji names (v0.27), the same way.
        CompatText.source { app.assets.open(CompatText.ASSET).bufferedReader().useLines { CompatText.parse(it) } }
        watchNetwork()
        repository.onFirstPage = { query, list ->
            if (query == HotWidgetFeed.QUERY) hotWidget.publish(list)
            // Home's newest questions reach the feeds' lists too, without asking Stips again (v0.24).
            tagLists.absorb(query, list)
        }
        // Stips refused a call because the account is blocked: read why, and show the block screen again (v0.13).
        api.onBanned = { write -> appScope.launch { session.onBanned(write) } }
        session.onSignedOut = ::forgetAccountData
        chatsWidget.start()
    }

    /**
     * Signing out leaves nothing of the account on the phone (#14): its notifications, which questions it answered
     * anonymously, what it read and replied to, what it was writing in chats (#57). Settings, saved questions and hidden
     * content are the phone's.
     */
    private fun forgetAccountData() {
        io.github.eyalshimshi.betterstips.notify.Notifier.forgetAccount(app)
        anonymousAnswers.clear()
        readMarks.clear()
        chatReadMarks.clear()
        replyTargets.clear()
        seenNotifications.clear()
        chatDrafts.clear()
        answerDrafts.clear()
        chatUnreadMarks.clear()
        bioMarks.clear()
        // The feeds' kept lists carry the account's pins and safe filter (v0.24).
        tagLists.clear()
    }

    private val warmedUp = AtomicBoolean(false)

    /**
     * The screens are opening: refresh the channels and restore the session, once per process. Background work (the
     * widget, phone notifications) skips this; account calls restore the session when they need it.
     */
    fun warmUp() {
        if (!warmedUp.compareAndSet(false, true)) return
        appScope.launch(Dispatchers.IO) {
            StipsEmoji.warmUp()
            CompatText.warmUp()
        }
        appScope.launch { channels.refresh() }
        if (session.session.value.signedIn) {
            appScope.launch {
                runCatching { session.ensureSession() }
                session.refreshProfile()
                // Credibility, flowers and any block, for the screens that depend on them (v0.13).
                session.refreshAccount()
            }
        }
    }

    /** First lines of a shared network log: which app and phone it came from. */
    fun diagnosticsHeader(): String =
        "Stips+ $versionName | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | ${Build.MANUFACTURER} ${Build.MODEL}"

    /** Closes idle connections (off the main thread: closing TLS is network I/O), so the next request starts fresh. */
    fun dropIdleConnections() {
        appScope.launch(Dispatchers.IO) {
            httpClient.connectionPool.evictAll()
            imageClient.connectionPool.evictAll()
        }
    }

    /** Logs network changes and drops connections made on the previous network (#3). */
    private fun watchNetwork() {
        val connectivity = app.getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var last: String? = null

            override fun onAvailable(network: Network) {
                NetLog.event("network", "network available")
                dropIdleConnections()
            }

            override fun onLost(network: Network) {
                NetLog.event("network", "network lost")
                dropIdleConnections()
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val text = describeNetwork(networkCapabilities)
                if (text != last) {
                    last = text
                    NetLog.event("network", text)
                }
            }
        }
        try {
            connectivity.registerDefaultNetworkCallback(callback)
        } catch (e: RuntimeException) {
            NetLog.event("network", "can't watch network changes: ${e.javaClass.simpleName}")
        }
    }

    private fun describeNetwork(caps: NetworkCapabilities): String {
        val transports = listOf(
            NetworkCapabilities.TRANSPORT_WIFI to "wifi",
            NetworkCapabilities.TRANSPORT_CELLULAR to "cellular",
            NetworkCapabilities.TRANSPORT_ETHERNET to "ethernet",
            NetworkCapabilities.TRANSPORT_VPN to "vpn",
        ).filter { caps.hasTransport(it.first) }.joinToString("+") { it.second }.ifEmpty { "other" }
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return "now on $transports" + if (validated) "" else " (no internet yet)"
    }

    companion object {
        const val REPO_URL = "https://github.com/EyalShimshi/stips-plus"

        /** Settings' "Buy me a coffee" (v0.19): the creator's page on Buy Me a Coffee, opened in the browser. */
        const val COFFEE_URL = "https://buymeacoffee.com/eyalshimshi"
    }
}

class StipsApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun attachBaseContext(base: android.content.Context) {
        // In the language picked in Stips+ (#32), before Android 13; from 13 Android applies it itself.
        super.attachBaseContext(io.github.eyalshimshi.betterstips.util.AppLanguage.wrap(base))
        // Before the libraries' start-up providers run (WorkManager's crashed v0.6-v0.7 there, #7), so a crash at
        // that point still leaves a report.
        io.github.eyalshimshi.betterstips.crash.CrashReporter.install(this)
    }

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.start()
        val settings = container.settings.settings.value
        if (!io.github.eyalshimshi.betterstips.notify.Notifier.sync(this, settings) && settings.backgroundNotifications) {
            // Android refused the job; show the switch as off rather than pretend.
            container.settings.update { it.copy(backgroundNotifications = false) }
        }
    }
}
