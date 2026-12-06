package io.github.eyalshimshi.betterstips.util

import java.net.URLDecoder
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The tab the search screen's results open on (#51, Settings → Home → Search). */
enum class SearchTab { Questions, Topics, People }

/** How question results are ordered. Google orders them itself: its `sort` parameter, nothing sorted on the phone. */
enum class SearchOrder { Relevance, Newest, Oldest }

/** Which questions, by their date, Google keeps: a `date:r:` range up to today, or one picked by hand ([Custom]). */
enum class SearchTime { Any, Day, Week, Month, Year, Custom }

/**
 * Searching questions (#51, v0.26). Stips' API has no text search, and the website's own search box is a Google
 * search engine limited to Stips (Programmable Search, [ENGINE]). Stips+ runs that engine on a page of its own
 * (assets/search.html) that draws Google's results as the app's rows, with the questions it finds opening in the
 * app. Pure.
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

    /** The pager's words carry these, for the page to fill in: "Page {page} of {pages}". */
    const val PAGE_TOKEN = "{page}"
    const val PAGES_TOKEN = "{pages}"

    /** The app's colors for the page, 0xRRGGBB each, and whether they're dark. */
    data class Palette(
        val background: Int,
        val text: Int,
        val muted: Int,
        val primary: Int,
        val onPrimary: Int,
        val surface: Int,
        val outline: Int,
        val secondaryContainer: Int,
        val onSecondaryContainer: Int,
        val dark: Boolean,
    )

    /** The page's words, in the app's language: nothing found, and its pager ([pageOf] has [PAGE_TOKEN] and [PAGES_TOKEN]). */
    data class Words(val noResults: String, val previous: String, val next: String, val pageOf: String)

    /** How the page is doing, as its title says: "loading:N", "done:N" or "error:N" (N only makes each change new). */
    enum class PageState { Loading, Done, Error }

    /** What the keyboard's Search key does. */
    sealed interface EnterAction {
        data class Questions(val query: String) : EnterAction

        data class Topic(val name: String) : EnterAction

        data object None : EnterAction
    }

    /** [text] as a query: one line, single spaces, at most [MAX_QUERY]; empty when there's nothing to look for. */
    fun query(text: String): String = text.replace(Regex("\\s+"), " ").trim().take(MAX_QUERY).trim()

    /** The Search key: "#tag" opens the topic; anything else looks for questions. */
    fun onEnter(text: String): EnterAction {
        val trimmed = text.trim()
        if (trimmed.startsWith("#")) {
            val name = query(trimmed.removePrefix("#"))
            return if (name.isEmpty()) EnterAction.None else EnterAction.Topic(name)
        }
        val asked = query(trimmed)
        return if (asked.isEmpty()) EnterAction.None else EnterAction.Questions(asked)
    }

    /** [recent] with [asked] on top, each search once (whatever its case), at most [MAX_RECENT]. */
    fun remember(recent: List<String>, asked: String): List<String> {
        val clean = query(asked)
        if (clean.isEmpty()) return recent
        return (listOf(clean) + recent.filterNot { it.equals(clean, ignoreCase = true) }).take(MAX_RECENT)
    }

    /** [recent] without [entry] (a long press on it, then *Delete*). */
    fun forget(recent: List<String>, entry: String): List<String> = recent.filterNot { it.equals(entry, ignoreCase = true) }

    /**
     * The days [time] keeps, up to [today], both ends included; null for any time. [Day] is today and yesterday:
     * Google knows a question's day, not its hour. A [SearchTime.Custom] range is [from] to [to], in order, never past
     * [today]; null until both are picked.
     */
    fun range(time: SearchTime, today: LocalDate, from: LocalDate? = null, to: LocalDate? = null): Pair<LocalDate, LocalDate>? = when (time) {
        SearchTime.Any -> null
        SearchTime.Day -> today.minusDays(1) to today
        SearchTime.Week -> today.minusWeeks(1) to today
        SearchTime.Month -> today.minusMonths(1) to today
        SearchTime.Year -> today.minusYears(1) to today
        SearchTime.Custom -> if (from == null || to == null) {
            null
        } else {
            // LocalDate compares as a ChronoLocalDate, so no minOf/coerceAtMost here: they'd lose the type.
            val (start, end) = if (from.isAfter(to)) Pair(to, from) else Pair(from, to)
            (if (start.isAfter(today)) today else start) to (if (end.isAfter(today)) today else end)
        }
    }

    /**
     * Google's sort expression for Stips' engine, whose sorting key is the question's date: empty is by relevance;
     * `date:d` is newest first, `date:a` oldest first; `date:r:FROM:TO` keeps only those days (in relevance order unless
     * a direction follows). All checked against the engine (SPEC-04 §2.19).
     */
    fun sortExpression(order: SearchOrder, range: Pair<LocalDate, LocalDate>?): String = buildList {
        if (range != null) add("date:r:" + ymd(range.first) + ":" + ymd(range.second))
        when (order) {
            SearchOrder.Relevance -> Unit
            SearchOrder.Newest -> add("date:d")
            SearchOrder.Oldest -> add("date:a")
        }
    }.joinToString(",")

    private val ymdFormat = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.ROOT)

    private fun ymd(date: LocalDate): String = date.format(ymdFormat)

    /**
     * The page for [asked], sorted by [sort] ([sortExpression]), with SafeSearch on when [safe] (Stips' safe filter,
     * D-21), in English or Hebrew, with pictures only when [images] (Settings → Appearance).
     */
    fun pageUrl(asked: String, sort: String, safe: Boolean, english: Boolean, images: Boolean, palette: Palette, words: Words): String {
        val params = listOf(
            "q" to query(asked),
            "cx" to ENGINE,
            "sort" to sort,
            "safe" to if (safe) "1" else "0",
            "hl" to if (english) "en" else "iw",
            "dir" to if (english) "ltr" else "rtl",
            "img" to if (images) "1" else "0",
            "dark" to if (palette.dark) "1" else "0",
            "bg" to hex(palette.background),
            "fg" to hex(palette.text),
            "muted" to hex(palette.muted),
            "primary" to hex(palette.primary),
            "onprimary" to hex(palette.onPrimary),
            "surface" to hex(palette.surface),
            "outline" to hex(palette.outline),
            "sc" to hex(palette.secondaryContainer),
            "onsc" to hex(palette.onSecondaryContainer),
            "none" to words.noResults,
            "prev" to words.previous,
            "next" to words.next,
            "pageof" to words.pageOf,
        )
        return PAGE_URL + "?" + params.joinToString("&") { (name, value) -> name + "=" + encode(value) }
    }

    /** The page's own call that runs [asked], sorted by [sort], in place, without loading the page again. */
    fun searchScript(asked: String, sort: String): String =
        "window.stipsPlus && window.stipsPlus.search(" + jsString(query(asked)) + "," + jsString(sort) + ")"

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
     * Where a tap leads. A result is a plain link to its question; a link Google counts first goes through its own
     * address (`https://www.google.com/url?…&q=<the link>`), which is opened as its link. Anything else stays as it is.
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
