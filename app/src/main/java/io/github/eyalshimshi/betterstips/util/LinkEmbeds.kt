package io.github.eyalshimshi.betterstips.util

/**
 * What a text shows right below the line with a link (D-192, D-207): a Vocaroo recording's voice-note row (v0.26) and,
 * since v0.27, a YouTube or Spotify link's card. The owner asked for the voice note "right below the link itself, so
 * it's clear it's about that link", and cards follow it. The text is cut after each such line, the link staying in it.
 * A GIF or sticker other Stips apps posted (v0.27, D-216) takes the place of its line and link instead. Pure.
 */
object LinkEmbeds {
    /** What comes below a line with a link: a recording's row, or a video's or song's card; or a GIF in its place. */
    sealed interface Embed {
        data class Voice(val recording: Vocaroo.Recording) : Embed

        data class Card(val media: MediaLinks.Media) : Embed

        data class Gif(val gif: GifLinks.Gif) : Embed
    }

    /** A stretch of a text (its [range] in the text, maybe empty) and what comes right after it, in its links' order. */
    data class Piece(val range: IntRange, val embeds: List<Embed>)

    /**
     * [text] cut so each recording's row, and with [cards] each video's or song's card, comes right below the line with
     * its link, the link itself staying in the text: the pieces in order, each ending with a line that links one, then
     * the rest. Each recording or video once, at its first link; past [Vocaroo.MAX_PER_TEXT] rows and
     * [MediaLinks.MAX_PER_TEXT] cards, links stay links. A GIF ([GifLinks]) leaves the text, its line with it, and shows
     * where it was. Spaces and line breaks at a cut are left out; a text without any is one piece.
     */
    fun pieces(text: String, cards: Boolean = true): List<Piece> {
        val gifs = GifLinks.find(text)
        val linked = buildList<Pair<IntRange, Embed>> {
            Vocaroo.linked(text).forEach { (range, recording) -> add(range to Embed.Voice(recording)) }
            if (cards) MediaLinks.linked(text).forEach { (range, media) -> add(range to Embed.Card(media)) }
            gifs.forEach { (range, gif) -> add(range to Embed.Gif(gif)) }
        }.sortedBy { it.first.first }
        if (linked.isEmpty()) return listOf(Piece(trimmed(text, 0, text.length), emptyList()))
        val pieces = mutableListOf<Piece>()
        var start = 0
        var next = 0
        while (next < linked.size) {
            val (range, embed) = linked[next]
            if (embed is Embed.Gif) {
                pieces += Piece(trimmed(text, start, maxOf(start, range.first)), listOf(embed))
                start = maxOf(start, range.last + 1)
                next++
                continue
            }
            val newline = text.indexOf('\n', range.last + 1)
            val lineEnd = if (newline < 0) text.length else newline
            val embeds = mutableListOf<Embed>()
            while (next < linked.size && linked[next].first.first < lineEnd && linked[next].second !is Embed.Gif) {
                embeds += linked[next].second
                next++
            }
            pieces += Piece(trimmed(text, start, lineEnd), embeds)
            start = lineEnd
        }
        val rest = trimmed(text, start, text.length)
        if (!rest.isEmpty()) pieces += Piece(rest, emptyList())
        return pieces
    }

    /** [start] until [end] in [text] without the spaces and line breaks at either end; empty when that's all it has. */
    private fun trimmed(text: String, start: Int, end: Int): IntRange {
        var first = start
        var last = end
        while (first < last && text[first].isWhitespace()) first++
        while (last > first && text[last - 1].isWhitespace()) last--
        return first until last
    }
}
