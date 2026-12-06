package io.github.eyalshimshi.betterstips.ui.search

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.content.res.AssetManager
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eyalshimshi.betterstips.R
import io.github.eyalshimshi.betterstips.ui.components.LocalAppContainer
import io.github.eyalshimshi.betterstips.ui.components.MessageCard
import io.github.eyalshimshi.betterstips.ui.components.appViewModel
import io.github.eyalshimshi.betterstips.ui.theme.LocalAppSettings
import io.github.eyalshimshi.betterstips.util.StipsSearch
import kotlinx.coroutines.delay
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlin.math.roundToInt

/**
 * The question results page (#51, v0.26) in a WebView, kept while its screen is on the back stack: back from a question
 * finds the results as they were, scrolled where they were. On screen it sits in a frame of that screen's own, with the
 * activity as its context. Off screen it's in no frame, its context is the application's, and it holds nothing of the
 * screen's, so an old activity (after turning the phone, say) is never kept. Nothing reaches the page from the app but
 * its address and one call (run a query in an order), and nothing reaches the app from the page but its title,
 * its answer to those calls, and the addresses it tries to open: each a tap on a result, which the app opens itself.
 */
class SearchPage : ViewModel() {
    // The WebView outlives its screen's views on purpose (see above); its context is swapped, never an old activity.
    @SuppressLint("StaticFieldLeak")
    private var webView: WebView? = null

    // What the page shows now: its address, what it was built with, the query run in it and Google's sort for it.
    private var shownUrl: String? = null
    private var shownKey: String? = null
    private var shownQuery: String? = null
    private var shownSort: String? = null

    // Each load is numbered in its address (the page ignores it), so a load that a newer one replaced, ending late,
    // isn't taken for the newer one.
    private var loads = 0
    private var loaded = false

    var state by mutableStateOf(StipsSearch.PageState.Loading)
        private set

    /** Android System WebView is missing or being updated: there's no page to show. */
    var unavailable by mutableStateOf(false)
        private set

    /** Goes up when the page's process went away and Retry builds a new page. */
    var generation by mutableIntStateOf(0)
        private set

    /** A tap on a result: its address, with Google's click-counting step undone. */
    var onOpen: (String) -> Unit = {}

    /**
     * A new frame for [context] with the page in it: the kept page, moved from wherever it was, or a new one loading
     * [url]. Each screen gets a frame of its own, so one that leaves after the next one took the page can't take the
     * page with it.
     */
    fun view(context: Context, url: String, key: String, query: String, sort: String, zoom: Int, background: Int): FrameLayout {
        val frame = FrameLayout(context)
        val page = webView ?: create(context, zoom, background)?.also { load(it, url, key, query, sort) } ?: return frame
        (page.context as? MutableContextWrapper)?.setBaseContext(context)
        (page.parent as? ViewGroup)?.removeView(page)
        frame.addView(page, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        page.onResume()
        return frame
    }

    /** [frame] left the screen: if the page is still in it, it leaves the frame and waits, with the application's context. */
    fun detach(frame: FrameLayout) {
        val page = webView ?: return
        if (page.parent !== frame) return
        frame.removeView(page)
        page.onPause()
        (page.context as? MutableContextWrapper)?.let { it.setBaseContext(it.applicationContext) }
    }

    private fun create(context: Context, zoom: Int, background: Int): WebView? {
        val created = try {
            WebView(MutableContextWrapper(context))
        } catch (e: RuntimeException) {
            // No WebView on the phone, or it's being updated (MissingWebViewPackageException and friends).
            unavailable = true
            return null
        }
        setUp(created, context.applicationContext.assets, zoom, background)
        webView = created
        return created
    }

    fun pause() {
        webView?.onPause()
    }

    fun resume() {
        webView?.onResume()
    }

    /**
     * What the screen wants shown. A new query or order runs in the page as it is. Anything else that changed (the
     * colors, the language, the safe filter, the text size, pictures) loads the page again, and so does a new search
     * before the page has loaded or after it failed (offline, or Google's script didn't come): a page without Google's
     * search can't run one. The page answers the call with whether it took it; when it doesn't, it's loaded again.
     */
    fun update(url: String, key: String, query: String, sort: String, zoom: Int, background: Int) {
        val page = webView ?: return
        if (key != shownKey) {
            page.settings.textZoom = zoom
            page.setBackgroundColor(background)
            load(page, url, key, query, sort)
            return
        }
        if (query == shownQuery && sort == shownSort) return
        if (!loaded || state == StipsSearch.PageState.Error) {
            load(page, url, key, query, sort)
            return
        }
        val asked = loads
        shownUrl = url
        shownQuery = query
        shownSort = sort
        state = StipsSearch.PageState.Loading
        page.evaluateJavascript(StipsSearch.searchScript(query, sort)) { taken -> takenOrReload(page, asked, taken) }
    }

    /** The page answers `true` to a call it took; for anything else it's loaded again, showing what it should now. */
    private fun takenOrReload(page: WebView, asked: Int, taken: String?) {
        if (taken != "true" && page === webView && loads == asked) reload(page)
    }

    fun retry() {
        val page = webView
        if (page != null && shownUrl != null) {
            reload(page)
        } else {
            // The page's process went away: a new page, in a new frame.
            state = StipsSearch.PageState.Loading
            generation += 1
        }
    }

    /** The page again, for what it should show now. */
    private fun reload(page: WebView) {
        load(page, shownUrl ?: return, shownKey ?: return, shownQuery ?: return, shownSort ?: return)
    }

    private fun load(page: WebView, url: String, key: String, query: String, sort: String) {
        shownUrl = url
        shownKey = key
        shownQuery = query
        shownSort = sort
        loads += 1
        loaded = false
        state = StipsSearch.PageState.Loading
        page.loadUrl("$url&$LOAD_PARAM=$loads")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setUp(page: WebView, assets: AssetManager, zoom: Int, background: Int) {
        page.setBackgroundColor(background)
        with(page.settings) {
            // Google's search element runs on JavaScript. The page gets no bridge into the app's code.
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setGeolocationEnabled(false)
            textZoom = zoom
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(page, false)
        page.webViewClient = PageClient(assets)
        page.webChromeClient = PageChrome()
    }

    /** The page's process went away (out of memory, or it crashed): this page is gone, and Retry builds a new one. */
    private fun rendererGone(page: WebView) {
        if (page !== webView) return
        (page.parent as? ViewGroup)?.removeView(page)
        page.destroy()
        webView = null
        loaded = false
        state = StipsSearch.PageState.Error
    }

    override fun onCleared() {
        webView?.let { page ->
            (page.parent as? ViewGroup)?.removeView(page)
            page.stopLoading()
            page.destroy()
        }
        webView = null
    }

    private inner class PageClient(private val assets: AssetManager) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val asked = request ?: return true
            val url = asked.url.toString()
            if (StipsSearch.isPage(url)) return false
            // An ad's frame loads by itself; a tap in it opens outside, like a tap on a result.
            if (!asked.isForMainFrame && !asked.hasGesture()) return false
            // Only web addresses leave the page; anything else (about:, intent:, …) goes nowhere.
            val target = StipsSearch.target(url)
            if (target.startsWith("https://", ignoreCase = true) || target.startsWith("http://", ignoreCase = true)) onOpen(target)
            return true
        }

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            val url = request?.url ?: return null
            if (!StipsSearch.PAGE_HOST.equals(url.host, ignoreCase = true)) return null
            if (url.path != StipsSearch.PAGE_PATH) {
                return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
            return try {
                WebResourceResponse("text/html", "utf-8", assets.open(StipsSearch.PAGE_ASSET))
            } catch (e: IOException) {
                null
            }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            // Only the newest load counts: one that a newer load replaced can still end.
            val newest = "&$LOAD_PARAM=$loads"
            if (view != null && view === webView && url != null && StipsSearch.isPage(url) && url.substringBefore('#').endsWith(newest)) {
                loaded = true
            }
        }

        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
            if (view != null) rendererGone(view)
            return true
        }
    }

    private inner class PageChrome : WebChromeClient() {
        override fun onReceivedTitle(view: WebView?, title: String?) {
            if (view == null || view !== webView) return
            StipsSearch.state(title)?.let { state = it }
        }
    }
}

/**
 * Question results for [query] (#51), ordered by Google as [sort] says ([StipsSearch.sortExpression]), drawn as the
 * app's rows in its colors, with Stips' safe filter as Google's SafeSearch (D-21). A tap on a question opens it in the
 * app; other links open as the app's links do.
 */
@Composable
fun QuestionResults(query: String, sort: String, modifier: Modifier = Modifier) {
    val page = appViewModel(key = "search-page") { SearchPage() }
    val uriHandler = LocalUriHandler.current
    val session by LocalAppContainer.current.session.session.collectAsStateWithLifecycle()
    val images = LocalAppSettings.current.showImages
    val colors = MaterialTheme.colorScheme
    val english = LocalLayoutDirection.current == LayoutDirection.Ltr
    val words = StipsSearch.Words(
        noResults = stringResource(R.string.search_no_results),
        previous = stringResource(R.string.search_previous),
        next = stringResource(R.string.search_next),
        pageOf = stringResource(R.string.search_page_of, StipsSearch.PAGE_TOKEN, StipsSearch.PAGES_TOKEN),
    )
    val zoom = (LocalDensity.current.fontScale * 100).roundToInt().coerceIn(80, 200)
    val palette = StipsSearch.Palette(
        background = colors.background.toArgb(),
        text = colors.onBackground.toArgb(),
        muted = colors.onSurfaceVariant.toArgb(),
        primary = colors.primary.toArgb(),
        onPrimary = colors.onPrimary.toArgb(),
        surface = colors.surfaceContainerHigh.toArgb(),
        outline = colors.outlineVariant.toArgb(),
        secondaryContainer = colors.secondaryContainer.toArgb(),
        onSecondaryContainer = colors.onSecondaryContainer.toArgb(),
        dark = colors.background.luminance() < 0.5f,
    )
    val safe = session.safeFilter
    val url = StipsSearch.pageUrl(query, sort, safe, english, images, palette, words)
    // What the page is built with, apart from the query and the order: a change loads it again.
    val pageKey = listOf(palette, safe, english, images, words, zoom).toString()
    // Only while the results are on screen: the page outlives the activity (turning the phone), and this handler doesn't.
    DisposableEffect(page, uriHandler) {
        page.onOpen = { target -> uriHandler.openUri(target) }
        onDispose { page.onOpen = {} }
    }
    LaunchedEffect(url, pageKey) { page.update(url, pageKey, query, sort, zoom, palette.background) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> page.pause()
                Lifecycle.Event.ON_RESUME -> page.resume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // A search Google is slow to finish stops showing as loading after a while; its results still come in.
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(page.state, page.generation) {
        slow = false
        if (page.state == StipsSearch.PageState.Loading) {
            delay(SLOW_MS)
            slow = true
        }
    }

    Box(modifier) {
        if (page.unavailable) {
            MessageCard(title = stringResource(R.string.search_unavailable), body = null, actionLabel = null, onAction = null)
        } else {
            key(page.generation) {
                AndroidView(
                    factory = { context -> page.view(context, url, pageKey, query, sort, zoom, palette.background) },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { frame -> page.detach(frame) },
                )
            }
            if (page.state == StipsSearch.PageState.Loading && !slow) {
                LinearProgressIndicator(
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                )
            }
            if (page.state == StipsSearch.PageState.Error) {
                MessageCard(
                    title = stringResource(R.string.search_error),
                    body = null,
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = page::retry,
                    modifier = Modifier.align(Alignment.TopCenter),
                    isError = true,
                )
            }
        }
    }
}

private const val SLOW_MS = 12_000L

/** The load's number in the page's address, for [SearchPage]'s own use; the page doesn't read it. */
private const val LOAD_PARAM = "load"
