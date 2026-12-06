package io.github.eyalshimshi.betterstips.util

import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/** How search starts on Home (#51, being tried out in v0.26). */
enum class SearchStart {
    /** Home's bar: rows under it as you type; the keyboard's Search key looks for questions ("#tag" opens the topic). */
    QuestionsFirst,

    /** The same rows; the Search key opens the topic, as before 0.26. */
    TopicFirst,

    /** Home's bar opens a search screen: recent searches, suggestions as you type, then Questions | Topics | People. */
    Screen,
}

/** How question results look (#51, being tried out in v0.26); [code] is the page's name for it. */
enum class SearchLook(val code: String) {
    /** The photo at the side, the title and a few lines next to it. */
    Rows("rows"),

    /** The photo on top with the title over it, like Home's hot questions. */
    Cards("cards"),

    /** Words only. */
    Compact("compact"),
}

/**
 * Searching questions (#51, v0.26). Stips' API has no text search, and the website's own search box is a Google
 * search engine limited to Stips (Programmable Search, [ENGINE]). Stips+ runs that engine on a page of its own
 * (assets/search.html): results only, drawn in the app's colors, with the questions it finds opening in the app.
 * Pure.
 */
object StipsSearch {
    /** The engine stips.co.il's search box loads (`cse.js?cx=…` in the site's script, as of Dec 2026). */
    const val ENGINE = "009624935971197767024:h50bn5qyw4s"

    /** Where the page is served from the app's assets: Android's own reserved name for local content in a WebView. */
    const val PAGE_HOST = "appassets.androidplatform.net"
    const val PAGE_PATH = "/stipsplus/search.html"
    const val PAGE_URL = "https://$PAGE_HOST$PAGE_PATH"

    /** The asset the page is read from. */
    const val PAGE_ASSET = "search.html"

    /** The longest query sent: a question's title is at most 120 characters, and Google cuts long ones anyway. */
    const val MAX_QUERY = 200

    /** How many recent searches are kept. */
    const val MAX_RECENT = 10

    /** The app's colors for the page, 0xRRGGBB each, and whether they're dark. */
    data class Palette(
        val background: Int,
        val text: Int,
        val muted: Int,
        val primary: Int,
        val onPrimary: Int,
        val surface: Int,
        val outline: Int,
        val dark: Boolean,
    )

    /** How the page is doing, as its title says: "loading:N", "done:N" or "error:N" (N only makes each change new). */
    enum class PageState { Loading, Done, Error }

    /** What the keyboard's Search key does with Home's bar. */
    sealed interface EnterAction {
        data class Questions(val query: String) : EnterAction

        data class Topic(val name: String) : EnterAction

        data object None : EnterAction
    }

    /** [text] as a query: one line, single spaces, at most [MAX_QUERY]; empty when there's nothing to look for. */
    fun query(text: String): String = text.replace(Regex("\\s+"), " ").trim().take(MAX_QUERY).trim()

    /** The Search key on Home's bar: "#tag" always opens the topic; otherwise as [start] says. */
    fun onEnter(text: String, start: SearchStart): EnterAction {
        val trimmed = text.trim()
        if (trimmed.startsWith("#")) {
            val name = query(trimmed.removePrefix("#"))
            return if (name.isEmpty()) EnterAction.None else EnterAction.Topic(name)
        }
        val asked = query(trimmed)
        if (asked.isEmpty()) return EnterAction.None
        return if (start == SearchStart.TopicFirst) EnterAction.Topic(asked) else EnterAction.Questions(asked)
    }

    /** [recent] with [asked] on top, each search once (whatever its case), at most [MAX_RECENT]. */
    fun remember(recent: List<String>, asked: String): List<String> {
        val clean = query(asked)
        if (clean.isEmpty()) return recent
        return (listOf(clean) + recent.filterNot { it.equals(clean, ignoreCase = true) }).take(MAX_RECENT)
    }

    /** The page for [asked], in [look], with SafeSearch on when [safe] (Stips' safe filter, D-21), in English or Hebrew. */
    fun pageUrl(asked: String, look: SearchLook, safe: Boolean, english: Boolean, palette: Palette, noResults: String): String {
        val params = listOf(
            "q" to query(asked),
            "cx" to ENGINE,
            "safe" to if (safe) "1" else "0",
            "hl" to if (english) "en" else "iw",
            "dir" to if (english) "ltr" else "rtl",
            "look" to look.code,
            "dark" to if (palette.dark) "1" else "0",
            "bg" to hex(palette.background),
            "fg" to hex(palette.text),
            "muted" to hex(palette.muted),
            "primary" to hex(palette.primary),
            "onprimary" to hex(palette.onPrimary),
            "surface" to hex(palette.surface),
            "outline" to hex(palette.outline),
            "none" to noResults,
        )
        return PAGE_URL + "?" + params.joinToString("&") { (name, value) -> name + "=" + encode(value) }
    }

    /** The page's own call that runs [asked] in place, without loading the page again. */
    fun searchScript(asked: String): String = "window.stipsPlus && window.stipsPlus.search(" + jsString(query(asked)) + ")"

    /** The page's own call that changes how its results look. */
    fun lookScript(look: SearchLook): String = "window.stipsPlus && window.stipsPlus.look(" + jsString(look.code) + ")"

    /** [title] as the page's state, or null for any other title. */
    fun state(title: String?): PageState? = when (title?.substringBefore(':')) {
        "loading" -> PageState.Loading
        "done" -> PageState.Done
        "error" -> PageState.Error
        else -> null
    }

    /** Whether [url] is the page itself, which loads in place. Everything else it opens is a tap on a result. */
    fun isPage(url: String): Boolean {
        val trimmed = url.trim()
        val origin = "https://$PAGE_HOST"
        if (!trimmed.regionMatches(0, origin, 0, origin.length, ignoreCase = true)) return false
        val rest = trimmed.substring(origin.length)
        if (!rest.startsWith(PAGE_PATH)) return false
        val after = rest.substring(PAGE_PATH.length)
        return after.isEmpty() || after[0] == '?' || after[0] == '#'
    }

    // google.com, google.co.il, google.com.au: Google's own addresses, not ones that only start like them.
    private val googleRedirect = Regex("""^https?://(?:www\.)?google\.[a-z]{2,3}(?:\.[a-z]{2})?/url\?([^#]*)(?:#.*)?$""", RegexOption.IGNORE_CASE)

    /**
     * Where a tap on a result leads. Google counts a click by sending it through its own address first
     * (`https://www.google.com/url?client=internal-element-cse&…&q=<the result>`); that's opened as its result.
     * Anything else stays as it is.
     */
    fun target(url: String): String {
        val match = googleRedirect.matchEntire(url.trim()) ?: return url
        val query = match.groupValues[1]
        val inner = param(query, "q") ?: param(query, "url") ?: return url
        return if (inner.startsWith("https://", ignoreCase = true) || inner.startsWith("http://", ignoreCase = true)) inner else url
    }

    private fun param(query: String, name: String): String? = query.split('&')
        .firstOrNull { it.substringBefore('=') == name }
        ?.substringAfter('=', "")
        ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
        ?.takeIf { it.isNotBlank() }

    /** [value] as a JavaScript string literal, quotes and line breaks escaped. */
    fun jsString(value: String): String = buildString {
        append('"')
        value.forEach { c ->
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\u2028' -> append("\\u2028")
                '\u2029' -> append("\\u2029")
                '<' -> append("\\u003c")
                else -> if (c < ' ') append(String.format(Locale.ROOT, "\\u%04x", c.code)) else append(c)
            }
        }
        append('"')
    }

    private fun hex(color: Int) = String.format(Locale.ROOT, "%06x", color and 0xFFFFFF)

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
