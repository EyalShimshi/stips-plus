package io.github.eyalshimshi.betterstips.util

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * GIFs and stickers other Stips apps post (v0.27, D-216), shown as what they are. Stips keeps no pictures in text, so
 * the Stips++ extension (MIC986) posts a GIF as a line that says what it is and a link to it:
 *
 *     גיף: חתול רוקד · נוסף על ידי סטיפס++
 *     https://media.giphy.com/media/HYhn2apjEJhOCIOibB/giphy.gif
 *
 * and an animated emoji sticker the same way ("סטיקר: …", Google's Noto emoji). Its users see the picture; so do
 * Stips+'s, in place of the line and the link. A link to a GIF without the line is shown too. Read: GIPHY, Tenor, Imgur,
 * KLIPY and Wikimedia Commons GIFs (Stips++'s first ones), Noto's animated emoji, Gboard's stickers and its Emoji Kitchen
 * mixes. Never written: Stips+ doesn't send them. Pure.
 */
object GifLinks {
    data class Gif(
        /** The picture, at a size that suits a post. */
        val src: String,
        /** The picture as big as it comes, for the viewer. */
        val full: String,
        /** Where its link leads, as written. */
        val link: String,
        /** A sticker (an emoji, Gboard's) shows small and without a frame; a GIF as a picture. */
        val sticker: Boolean,
        /** What its line says it is ("חתול רוקד"), without the credit, or null. */
        val label: String?,
    )

    /** How many show in one text; links past them stay links. */
    const val MAX_PER_TEXT = 6

    /** The longest link that's read. */
    private const val MAX_LINK = 600

    /** [text]'s GIFs and stickers, in order: each with the part of the text it takes the place of (its line too). */
    fun find(text: String): List<Pair<IntRange, Gif>> {
        if (!text.contains("http")) return emptyList()
        val found = mutableListOf<Pair<IntRange, Gif>>()
        for (range in Links.find(text)) {
            if (found.size >= MAX_PER_TEXT) break
            val url = text.substring(range)
            val label = labelBefore(text, range.first)
            val gif = parse(url, label?.second) ?: continue
            found += ((label?.first ?: range.first)..range.last) to gif
        }
        return found
    }

    /** The GIF or sticker [url] shows, or null when it isn't one. [label]: what its line says, if it has one. */
    fun parse(url: String, label: String? = null): Gif? {
        val u = url.trim().replace("&amp;", "&")
        if (u.length > MAX_LINK) return null
        GIPHY_MEDIA.matchEntire(u)?.let { return giphy(it.groupValues[1], u, label) }
        GIPHY_SHORT.matchEntire(u)?.let { return giphy(it.groupValues[1], u, label) }
        GIPHY_PAGE.matchEntire(u)?.let { return giphy(it.groupValues[1], u, label) }
        TENOR_MEDIA.matchEntire(u)?.let {
            val src = "https://media.tenor.com/${it.groupValues[1]}/${it.groupValues[2]}"
            return Gif(src, src, u, sticker = false, label = label)
        }
        // Tenor gives the GIF itself for its page's address with ".gif" at the end.
        TENOR_PAGE.matchEntire(u)?.let {
            val src = "https://tenor.com/view/${it.groupValues[1]}.gif"
            return Gif(src, src, u, sticker = false, label = label)
        }
        TENOR_SHORT.matchEntire(u)?.let {
            val src = "https://tenor.com/${it.groupValues[1]}.gif"
            return Gif(src, src, u, sticker = false, label = label)
        }
        IMGUR.matchEntire(u)?.let {
            val src = "https://i.imgur.com/${it.groupValues[1]}.gif"
            return Gif(src, src, u, sticker = false, label = label)
        }
        KLIPY.matchEntire(u)?.let {
            val src = "https://${it.groupValues[1]}"
            return Gif(src, src, u, sticker = false, label = label)
        }
        NOTO.matchEntire(u)?.let {
            val src = "https://fonts.gstatic.com/s/e/notoemoji/latest/${it.groupValues[1]}/512.gif"
            return Gif(src, src, u, sticker = true, label = label)
        }
        GBOARD.matchEntire(u)?.let {
            val src = "https://www.gstatic.com/${it.groupValues[1]}"
            return Gif(src, src, u, sticker = true, label = label)
        }
        commonsFile(u)?.let { file ->
            val title = encodeTitle(file)
            val base = "https://commons.wikimedia.org/wiki/Special:FilePath/$title"
            return Gif("$base?width=$COMMONS_WIDTH", base, u, sticker = false, label = label)
        }
        return null
    }

    private fun giphy(id: String, link: String, label: String?): Gif =
        Gif("https://media.giphy.com/media/$id/200w.gif", "https://media.giphy.com/media/$id/giphy.gif", link, sticker = false, label = label)

    /**
     * The line right above the link at [linkStart] when it says what's linked ("גיף: …", "סטיקר: …"): where it starts,
     * and its words without the credit. Null when there's no such line, or the link isn't the start of its own line.
     */
    private fun labelBefore(text: String, linkStart: Int): Pair<Int, String?>? {
        var i = linkStart
        while (i > 0 && (text[i - 1] == ' ' || text[i - 1] == '\t')) i--
        if (i == 0 || text[i - 1] != '\n') return null
        val lineEnd = i - 1
        val lineStart = text.lastIndexOf('\n', lineEnd - 1) + 1
        val line = text.substring(lineStart, lineEnd)
        val match = LABEL.matchEntire(line.trimEnd('\r')) ?: return null
        val words = match.groupValues[1].replace(CREDIT, "").trim().trim('·').trim()
        return lineStart to words.ifEmpty { null }
    }

    /** The file a Wikimedia Commons link shows ("Cat_dance.gif"), or null. */
    private fun commonsFile(url: String): String? {
        val name = COMMONS_PAGE.matchEntire(url)?.groupValues?.get(1)
            ?: COMMONS_UPLOAD.matchEntire(url)?.groupValues?.get(1)
            ?: return null
        val decoded = if (name.contains('%')) runCatching { URLDecoder.decode(name.replace("+", "%2B"), "UTF-8") }.getOrDefault(name) else name
        val file = decoded.removePrefix("File:").replace(' ', '_')
        if (!file.endsWith(".gif", ignoreCase = true) || file.length > 200 || file.any { it in "/<>\"#?|{}[]" }) return null
        return file.replaceFirstChar { it.uppercaseChar() }
    }

    /** A file's name as a link's part: %-encoded, keeping what Commons writes as it is. */
    private fun encodeTitle(file: String): String =
        URLEncoder.encode(file, "UTF-8").replace("+", "%20").replace("%2C", ",").replace("%3A", ":").replace("%40", "@")

    /** Commons makes a copy this wide for posts. */
    private const val COMMONS_WIDTH = 360

    private const val GIPHY_ID = "[A-Za-z0-9]{6,40}"
    private val GIPHY_MEDIA =
        Regex("https?://(?:media\\d?|i)\\.giphy\\.com/media/(?:v1\\.[A-Za-z0-9_=-]+/)?($GIPHY_ID)/[A-Za-z0-9_.-]{1,40}\\.(?:gif|webp)(?:\\?\\S*)?")
    private val GIPHY_SHORT = Regex("https?://i\\.giphy\\.com/($GIPHY_ID)\\.(?:gif|webp)")
    private val GIPHY_PAGE = Regex("https?://(?:www\\.)?giphy\\.com/(?:gifs|stickers|embed)/(?:[A-Za-z0-9-]*-)?($GIPHY_ID)/?(?:[?#]\\S*)?")
    private val TENOR_MEDIA = Regex("https?://(?:media1?|c)\\.tenor\\.com/(?:m/)?([A-Za-z0-9_-]{8,48})/([A-Za-z0-9_.%-]{1,120}\\.(?:gif|webp))")
    private val TENOR_PAGE =
        Regex("https?://(?:www\\.)?tenor\\.com/(?:[a-z]{2}(?:-[A-Za-z]{2})?/)?view/([A-Za-z0-9%_-]{0,160}?-?\\d{5,15})(?:\\.gif)?/?(?:[?#]\\S*)?")
    private val TENOR_SHORT = Regex("https?://(?:www\\.)?tenor\\.com/([A-Za-z0-9]{4,12})\\.gif")
    private val IMGUR = Regex("https?://i\\.imgur\\.com/([A-Za-z0-9]{5,10})\\.gif")
    private val KLIPY = Regex("https?://(static\\d?\\.klipy\\.com/[A-Za-z0-9_./-]{4,200}\\.(?:gif|webp))")
    private val NOTO =
        Regex("https?://fonts\\.gstatic\\.com/s/e/notoemoji/(?:latest|[0-9.]+)/([0-9a-f]{4,6}(?:_[0-9a-f]{4,6}){0,9})/(?:512\\.(?:gif|webp)|emoji\\.svg|lottie\\.json)")
    private val GBOARD = Regex(
        "https://www\\.gstatic\\.com/((?:allo/stickers|android/keyboard/(?:stickers|expressions))/[A-Za-z0-9_/-]{1,120}\\.(?:png|gif|webp)" +
            "|android/keyboard/emojikitchen/\\d{8}/[a-z0-9-]{2,40}/[a-z0-9_-]{2,90}\\.png)",
    )
    private val COMMONS_PAGE = Regex("https?://commons\\.wikimedia\\.org/wiki/(?:File:|Special:FilePath/)([^\\s<>\"?#]+?\\.gif)(?:\\?\\S*)?", RegexOption.IGNORE_CASE)
    private val COMMONS_UPLOAD =
        Regex("https?://upload\\.wikimedia\\.org/wikipedia/commons/(?:thumb/)?[0-9a-f]/[0-9a-f]{2}/([^\\s<>\"/?#]+?\\.gif)(?:/\\S*)?", RegexOption.IGNORE_CASE)

    /** "גיף: …" or "סטיקר: …" alone on its line (the words optional). */
    private val LABEL = Regex("[ \\t]*(?:גיף|סטיקר)(?::(.{0,240}))?")

    /** What people without either app read at the end of the line: Stips++ leaves it out, and so does Stips+. */
    private val CREDIT = Regex("\\s*·?\\s*נוסף (?:על ידי|עם) סטיפס\\+{0,2}\\s*$")
}
