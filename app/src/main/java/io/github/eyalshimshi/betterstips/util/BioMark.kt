package io.github.eyalshimshi.betterstips.util

/**
 * The invisible "I use Stips+" mark at the start of a bio (v0.27, D-211): Stips+ users see a small "+" by each other's
 * names, and nobody else sees anything. The idea is MIC986's Stips++ extension's (its look rides at a bio's start the
 * same way); the format is Stips+'s own, made to sit next to Stips++'s without either app breaking the other's. Pure.
 *
 * The mark: U+2060 U+FEFF, then bytes written as invisible base-4 digits (U+200B = 0, U+200C = 1, U+200D = 2,
 * U+2060 = 3; four per byte, high digits first), then U+FEFF U+2060. Stips keeps these characters as they are (Stips++
 * bios use the same digits), and phones and browsers draw them as nothing. The bytes:
 *
 *     0x53 ("S")   version << 4   fields…   CRC-8 of everything before it
 *
 * Each field is one byte, `tag << 4 | length`, then its data. None is written yet: [Tags] keeps room for a name's
 * color and gradient and the photo ring's color and style. A reader skips fields it doesn't know, and a mark from a
 * newer version still says "Stips+", so later looks never break older copies. With no fields the mark is 16
 * characters.
 *
 * Where: Stips++ reads its own block only at a bio's very first character and, saving, puts it there, so ours goes
 * right after a Stips++ block when there is one, else first. Ours starts with U+2060 rather than U+FEFF, so Stips++
 * finds no block of its own at the start (rather than a damaged one it would replace). A bio can then hold both, in
 * the order Stips++'s, Stips+'s, the text, whichever app saves it.
 */
object BioMark {
    private const val ZERO = '\u200B'
    private const val ONE = '\u200C'
    private const val TWO = '\u200D'
    private const val THREE = '\u2060'
    private val DIGITS = charArrayOf(ZERO, ONE, TWO, THREE)
    private const val EDGE = '\uFEFF'

    const val OPEN = "\u2060\uFEFF"
    const val CLOSE = "\uFEFF\u2060"
    const val MAGIC = 0x53
    const val VERSION = 1

    /** The tags the format keeps for later looks (D-211); none is written or shown yet. */
    object Tags {
        const val NAME_COLOR = 1
        const val NAME_GRADIENT = 2
        const val RING_COLOR = 3
        const val RING_STYLE = 4
        const val FLAGS = 5
    }

    /** A mark read from a bio: its version, and its fields (tag to data) when the version is one this app reads. */
    data class Mark(val version: Int, val fields: Map<Int, List<Int>>)

    /**
     * A bio taken apart: Stips++'s block as written (or ""), our mark (null without one, or when it doesn't add up) and
     * the text as written, which people read. [markBlock] is the mark as written, so saving keeps a newer version's.
     */
    data class Parts(val plusPlus: String, val mark: Mark?, val markBlock: String, val text: String)

    /** The mark this version writes: no fields. */
    val block: String = encode()

    /** The digits of our magic byte, right after [OPEN]: how a mark is found away from its place. */
    private val start: String = OPEN + digitsOf(MAGIC)

    fun parts(bio: String?): Parts {
        val raw = bio.orEmpty()
        val plusPlusEnd = plusPlusEnd(raw)
        var rest = raw.substring(plusPlusEnd)
        var mark: Mark? = null
        var markBlock = ""
        // Ours, where it belongs; or anywhere, if something got in front of it. Extra copies go too.
        while (true) {
            val at = if (rest.startsWith(OPEN)) 0 else rest.indexOf(start).takeIf { it >= 0 } ?: break
            val end = blockEnd(rest, at) ?: break
            val written = rest.substring(at, end)
            if (mark == null) {
                mark = decode(written)
                if (mark != null) markBlock = written
            }
            rest = rest.removeRange(at, end)
        }
        return Parts(raw.substring(0, plusPlusEnd), mark, markBlock, rest)
    }

    /** The bio as people read it: without Stips++'s block or our mark. */
    fun visible(bio: String?): String = parts(bio).text

    /** Whether the bio has our mark (any version). */
    fun has(bio: String?): Boolean = parts(bio).mark != null

    /** Whether the bio says its writer uses Stips+: our mark, or the "גם אני משתמש בסטיפס+" line (D-116). */
    fun recognized(bio: String?): Boolean = has(bio) || BioPromo.has(bio)

    /**
     * The bio to save for [text] (what the person wrote, as shown in the editor): Stips++'s block from [current] as it
     * was, then our mark when [marked] and [text] has words (an empty bio of invisible characters alone would hide the
     * profile's quote on the site), then [text].
     */
    fun compose(current: String?, text: String, marked: Boolean): String {
        val parts = parts(current)
        val mark = if (marked && text.isNotBlank()) parts.markBlock.ifEmpty { block } else ""
        return parts.plusPlus + mark + text
    }

    /** [bio] with our mark (kept as written if it has one), when it has words. */
    fun withMark(bio: String?): String = compose(bio, visible(bio), marked = true)

    /** [bio] without our mark; Stips++'s block stays. */
    fun withoutMark(bio: String?): String = compose(bio, visible(bio), marked = false)

    /** How long the words of a bio may be so that it still fits with its blocks: Stips takes [BioPromo.BIO_MAX]. */
    fun roomFor(current: String?, marked: Boolean): Int {
        val parts = parts(current)
        val mark = if (marked) parts.markBlock.ifEmpty { block }.length else 0
        return BioPromo.BIO_MAX - parts.plusPlus.length - mark
    }

    /**
     * The bio's characters made visible, for the developer's x-ray (v0.27): each invisible one as its code in brackets
     * ("‹200B›"), the rest as they are.
     */
    fun xray(bio: String): String = buildString {
        for (c in bio) {
            if (isInvisible(c)) append('‹').append("%04X".format(c.code)).append('›') else append(c)
        }
    }

    /** What the x-ray says about the blocks: Stips++'s bytes in hex (its own format), ours read; empty with neither. */
    fun describe(bio: String): List<String> {
        val parts = parts(bio)
        return buildList {
            if (parts.plusPlus.isNotEmpty()) {
                val digits = parts.plusPlus.trim(EDGE)
                val bytes = bytesOf(digits)
                add("Stips++: " + (bytes?.joinToString(" ") { "%02X".format(it) } ?: "${digits.length} digits") + " (${parts.plusPlus.length} chars)")
            }
            val mark = parts.mark
            if (mark != null) {
                val fields = if (mark.fields.isEmpty()) "no fields" else mark.fields.entries.joinToString { (tag, data) -> "$tag=" + data.joinToString(",") }
                add("Stips+: v${mark.version}, $fields (${parts.markBlock.length} chars)")
            }
        }
    }

    /** Characters that take no room: zero-width ones, joiners, direction marks, the soft hyphen, the BOM. */
    fun isInvisible(c: Char): Boolean = c == '\u00AD' || c == '\u034F' || c == '\u180E' || c == EDGE ||
        c in '\u200B'..'\u200F' || c in '\u202A'..'\u202E' || c in '\u2060'..'\u2064' || c in '\u2066'..'\u2069'

    /** A mark with [fields] (tag to data, at most 15 bytes each). */
    fun encode(fields: Map<Int, List<Int>> = emptyMap()): String {
        val bytes = mutableListOf(MAGIC, VERSION shl 4)
        fields.toSortedMap().forEach { (tag, data) ->
            require(tag in 1..15 && data.size <= 15)
            bytes += (tag shl 4) or data.size
            bytes += data.map { it and 0xFF }
        }
        bytes += crc8(bytes)
        return OPEN + bytes.joinToString("") { digitsOf(it) } + CLOSE
    }

    /** The mark [written] holds ([OPEN], digits, [CLOSE]), or null when it isn't one or doesn't add up. */
    private fun decode(written: String): Mark? {
        val bytes = bytesOf(written.removePrefix(OPEN).removeSuffix(CLOSE)) ?: return null
        if (bytes.size < 3 || bytes[0] != MAGIC || crc8(bytes.dropLast(1)) != bytes.last()) return null
        val version = bytes[1] shr 4
        if (version != VERSION) return Mark(version, emptyMap())
        val fields = linkedMapOf<Int, List<Int>>()
        var i = 2
        val end = bytes.size - 1
        while (i < end) {
            val tag = bytes[i] shr 4
            val length = bytes[i] and 15
            if (i + 1 + length > end) return null
            fields[tag] = bytes.subList(i + 1, i + 1 + length).toList()
            i += 1 + length
        }
        return Mark(version, fields)
    }

    /**
     * Where Stips++'s block ends (0 without one): U+FEFF, its digits, U+FEFF, at the very start. A block that lost its
     * closing U+FEFF ends where its digits do, unless our mark comes right after (its first character is a digit too).
     */
    private fun plusPlusEnd(raw: String): Int {
        if (raw.isEmpty() || raw[0] != EDGE) return 0
        var i = 1
        while (i < raw.length && raw[i] in DIGITS) i++
        if (i > 1 && raw.startsWith(start, i - 1)) return i - 1
        return if (i < raw.length && raw[i] == EDGE) i + 1 else i
    }

    /** Where the mark starting at [at] in [text] ends, or null when it isn't closed. */
    private fun blockEnd(text: String, at: Int): Int? {
        var i = at + OPEN.length
        while (i < text.length && text[i] in DIGITS) i++
        return if (text.startsWith(CLOSE, i)) i + CLOSE.length else null
    }

    private fun digitsOf(byte: Int): String = buildString {
        for (shift in intArrayOf(6, 4, 2, 0)) append(DIGITS[(byte shr shift) and 3])
    }

    private fun bytesOf(digits: String): List<Int>? {
        if (digits.isEmpty() || digits.length % 4 != 0) return null
        return digits.chunked(4).map { chunk ->
            chunk.fold(0) { acc, c ->
                val d = DIGITS.indexOf(c)
                if (d < 0) return null
                (acc shl 2) or d
            }
        }
    }

    /** CRC-8 with the polynomial x⁸ + x² + x + 1 (0x07), starting from 0. */
    private fun crc8(bytes: List<Int>): Int {
        var c = 0
        for (b in bytes) {
            c = c xor b
            repeat(8) { c = if (c and 0x80 != 0) ((c shl 1) xor 0x07) and 0xFF else (c shl 1) and 0xFF }
        }
        return c
    }
}
