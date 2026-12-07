package io.github.eyalshimshi.betterstips.util

/**
 * Vocaroo voice recordings (v0.25): links like `https://voca.ro/1lVEipfjSTbW` play in the app, in a voice-note row right
 * below the link (v0.26). Nothing is read until ▶: then the MP3 streams from Vocaroo's media server, the one its own
 * page uses for that id, with its Referer, since the server answers nothing else (SPEC-04 §2.13). Pure.
 */
object Vocaroo {
    /** One recording: its [id], and the [link] as written. */
    data class Recording(val id: String, val link: String)

    /** Vocaroo's media server refuses requests without its page's Referer (403, measured Nov 2026); its player sends this. */
    const val REFERER = "https://vocaroo.com/"

    /** The most rows one text shows: a list of links shouldn't turn into a wall of players. */
    const val MAX_PER_TEXT = 3

    private const val MEDIA = "https://media.vocaroo.com/mp3/"
    private const val MEDIA1 = "https://media1.vocaroo.com/mp3/"

    // The short link and the page, old ("/i/") and embedded ones too. Ids are 10 to 12 letters and digits, the lengths
    // Vocaroo's own script knows; its pages ("/about", "/upload") are shorter.
    private val recordingLink = Regex(
        """^https?://(?:www\.)?(?:voca\.ro|vocaroo\.com)/(?:i/|embed/)?([A-Za-z0-9]{10,12})/?(?:[?#].*)?$""",
        RegexOption.IGNORE_CASE,
    )

    /** The recording [link] leads to, or null for any other link. */
    fun recording(link: String?): Recording? {
        val trimmed = link?.trim().orEmpty()
        val id = recordingLink.matchEntire(trimmed)?.groupValues?.get(1) ?: return null
        return Recording(id, trimmed)
    }

    /** The recordings linked in [text], each once, in their order, at most [MAX_PER_TEXT]. */
    fun find(text: String): List<Recording> = linked(text).map { it.second }

    /** A stretch of a text (its [range] in the text, maybe empty) and the recordings whose rows come right after it. */
    data class Piece(val range: IntRange, val recordings: List<Recording>)

    /**
     * [text] cut so each recording's row comes right below the line with its link (v0.26, the owner's ask: "so it's
     * clear it's about that link"), the link itself staying in the text: the pieces in order, each ending with a line
     * that links recordings, then the rest. A recording linked twice gets its row at the first link; past
     * [MAX_PER_TEXT], links stay links. Spaces and line breaks at a cut are left out; a text without recordings is one
     * piece.
     */
    fun pieces(text: String): List<Piece> {
        val linked = linked(text)
        if (linked.isEmpty()) return listOf(Piece(trimmed(text, 0, text.length), emptyList()))
        val pieces = mutableListOf<Piece>()
        var start = 0
        var next = 0
        while (next < linked.size) {
            val newline = text.indexOf('\n', linked[next].first.last + 1)
            val lineEnd = if (newline < 0) text.length else newline
            val rows = mutableListOf<Recording>()
            while (next < linked.size && linked[next].first.first < lineEnd) {
                rows += linked[next].second
                next++
            }
            pieces += Piece(trimmed(text, start, lineEnd), rows)
            start = lineEnd
        }
        val rest = trimmed(text, start, text.length)
        if (!rest.isEmpty()) pieces += Piece(rest, emptyList())
        return pieces
    }

    /** The recordings linked in [text] with where their links are: each once, at its first link, at most [MAX_PER_TEXT]. */
    private fun linked(text: String): List<Pair<IntRange, Recording>> =
        Links.find(text).mapNotNull { range -> recording(text.substring(range))?.let { range to it } }
            .distinctBy { it.second.id }
            .take(MAX_PER_TEXT)

    /** [start] until [end] in [text] without the spaces and line breaks at either end; empty when that's all it has. */
    private fun trimmed(text: String, start: Int, end: Int): IntRange {
        var first = start
        var last = end
        while (first < last && text[first].isWhitespace()) first++
        while (last > first && text[last - 1].isWhitespace()) last--
        return first until last
    }

    /**
     * Where the recording's MP3 is: first the server Vocaroo's own page picks for the id (its script, Nov 2026: 11
     * letters on `media`, 12 starting with "1" and 10 on `media1`, anything else on `media`), then the other one.
     */
    fun mediaUrls(id: String): List<String> {
        val first = if ((id.length == 12 && id.startsWith("1")) || id.length == 10) MEDIA1 else MEDIA
        val second = if (first == MEDIA) MEDIA1 else MEDIA
        return listOf(first + id, second + id)
    }

    /** "1:05" for 65 s; "1:02:03" past an hour. */
    fun clock(ms: Int): String {
        val total = (ms.coerceAtLeast(0) + 500) / 1000
        val hours = total / 3600
        val minutes = total % 3600 / 60
        val seconds = (total % 60).toString().padStart(2, '0')
        return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$seconds" else "$minutes:$seconds"
    }
}
