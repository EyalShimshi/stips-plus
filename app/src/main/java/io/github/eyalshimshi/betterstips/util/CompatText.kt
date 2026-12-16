package io.github.eyalshimshi.betterstips.util

/**
 * What other Stips apps write instead of what Stips can't keep, shown as they meant it (v0.27, D-214, D-215). Stips
 * drops emoji and refuses a letter three times in a row, so the Stips++ extension (MIC986) sends 😂 as
 * `:פרצוף_עם_דמעות_שמחה:` and "כןןןן" as `כ(ן*4)`, and its users see them back. Stips+ shows them the same way, so
 * its users aren't left out. It never writes them: only what's shown changes, never what's stored or sent again
 * (an edit, an easy reply's fix), so [decode] runs where text is drawn. Links stay exactly as written. Pure, once the
 * names are loaded.
 *
 * Emoji codes, between two colons:
 * - a Hebrew emoji name from Unicode CLDR, the way Stips++ writes it ([ASSET], made by tools/gen_emoji_names_he.js);
 * - several joined by "__" into one emoji ("משפחה" parts, "❤️‍🔥");
 * - a name ending with a skin tone's name, a flag ("דגל_il", "flag_il"), a keycap ("מקש_1", "keycap_1");
 * - Unicode's English name of a single emoji, lower case with "_" ("face_with_tears_of_joy");
 * - the code points in hex, "-" between them and "_" for a joiner (":1f602:", ":1f468_1f469_1f467:"), for emoji newer
 *   than its names.
 * Anything else between colons ("10:30:00", ":שלום:" that isn't an emoji's name) stays as written; each closing
 * colon may open the next code, as Stips++ reads them.
 *
 * Repeated letters: `(x*N)` with N from 3 to 5 is the letter N times. A Latin letter only when a letter is right next
 * to it ("no(o*5)"), so "(x*3)" in a math question stays.
 */
object CompatText {
    /** The Hebrew names, under `assets/`: the name, a space, the emoji's code points in hex joined by "-". */
    const val ASSET = "emoji_names_he.txt"

    /**
     * [text] as shown, and where each of its characters went ([at]): reply pointers and other spans found in the text
     * as written keep pointing at the same words.
     */
    class Shown(val text: String, private val offsets: IntArray?) {
        /** Where the character at [index] of the text as written is in [text]; [index] may be the length. */
        fun at(index: Int): Int = offsets?.getOrNull(index) ?: index

        /** [range] of the text as written, in [text]; empty when what it covered is gone. */
        fun range(range: IntRange): IntRange = at(range.first) until at(range.last + 1)

        val changed: Boolean get() = offsets != null
    }

    private class Names(
        val byName: Map<String, String>,
        val byKey: Map<String, String>,
        val english: Map<String, String>,
        /** Each skin tone's names (Hebrew and English) and the tone. */
        val tones: List<Pair<String, String>>,
    )

    @Volatile
    private var loader: (() -> Map<String, String>)? = null

    @Volatile
    private var names: Names? = null

    /** Where the names come from. They're read once, the first time a text needs them (or [warmUp]). */
    fun source(load: () -> Map<String, String>) {
        loader = load
    }

    /** Puts [map] (name to emoji) in use at once (tests). */
    fun install(map: Map<String, String>) {
        names = build(map)
    }

    /** Reads the names now, off the main thread, so the first screen doesn't wait for them. */
    fun warmUp() {
        names()
    }

    /** The list's lines as a map from the name to its emoji; comments, blank lines and bad lines are skipped. */
    fun parse(lines: Sequence<String>): Map<String, String> {
        val map = HashMap<String, String>(4_096)
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val space = line.indexOf(' ')
            if (space <= 0) continue
            val emoji = fromHex(line.substring(space + 1).trim(), '-') ?: continue
            map.putIfAbsent(line.substring(0, space), emoji)
        }
        return map
    }

    /** [text] as shown. */
    fun display(text: String): String = decode(text).text

    fun decode(text: String): Shown {
        if (text.indexOf(':') < 0 && text.indexOf('*') < 0) return Shown(text, null)
        val links = Links.find(text)
        val out = StringBuilder(text.length)
        val offsets = IntArray(text.length + 1)
        var changed = false
        var i = 0
        var link = 0
        fun copy(until: Int) {
            while (i < until) {
                offsets[i] = out.length
                out.append(text[i])
                i++
            }
        }
        fun replace(end: Int, with: String) {
            for (k in i until end) offsets[k] = out.length
            out.append(with)
            i = end
            changed = true
        }
        while (i < text.length) {
            while (link < links.size && links[link].last < i) link++
            val inLink = link < links.size && links[link].first <= i
            if (inLink) {
                copy(links[link].last + 1)
                continue
            }
            val nextLink = if (link < links.size) links[link].first else text.length
            val c = text[i]
            if (c == '(') {
                val letters = letters(text, i, nextLink)
                if (letters != null) {
                    replace(i + CODE_LENGTH, letters)
                    continue
                }
            } else if (c == ':') {
                val code = emojiAt(text, i, nextLink)
                if (code != null) {
                    replace(code.first, code.second)
                    continue
                }
            }
            copy(i + 1)
        }
        offsets[text.length] = out.length
        return if (changed) Shown(out.toString(), offsets) else Shown(text, null)
    }

    /** `(x*N)` at [at], before [limit], as N letters, or null. */
    private fun letters(text: String, at: Int, limit: Int): String? {
        if (at + CODE_LENGTH > limit || text[at + 2] != '*' || text[at + 4] != ')') return null
        val letter = text[at + 1]
        val count = text[at + 3] - '0'
        if (!letter.isLetter() || count !in 3..5) return null
        val hebrew = letter in '\u05D0'..'\u05EA'
        val glued = text.getOrNull(at - 1)?.isLetter() == true || text.getOrNull(at + CODE_LENGTH)?.isLetter() == true
        if (!hebrew && !glued) return null
        return letter.toString().repeat(count)
    }

    /** The emoji code whose opening colon is at [at], before [limit]: where it ends and its emoji; or null. */
    private fun emojiAt(text: String, at: Int, limit: Int): Pair<Int, String>? {
        val close = text.indexOf(':', at + 1)
        if (close < 0 || close >= limit || close - at - 1 !in 1..MAX_BODY) return null
        val emoji = emoji(text.substring(at + 1, close)) ?: return null
        return close + 1 to emoji
    }

    /** The emoji a code's [body] (between its colons) stands for, or null when it isn't one. */
    fun emoji(body: String): String? {
        if (HEX_BODY.matches(body)) {
            val names = names()
            fromKey(body, names)?.let { return it }
        }
        if (!NAME_BODY.matches(body)) return null
        val names = names()
        names.byName[body]?.let { return it }
        val parts = body.split("__")
        if (parts.any { it.isEmpty() }) return null
        val emoji = parts.map { part(it, names) ?: return null }
        return emoji.joinToString(ZWJ.toString())
    }

    /** One emoji of a joined code. */
    private fun part(name: String, names: Names): String? {
        names.byName[name]?.let { return it }
        names.english[name]?.let { return it }
        FLAG.matchEntire(name)?.let { match ->
            return match.groupValues[1].map { String(Character.toChars(REGIONAL_A + (it - 'a'))) }.joinToString("")
        }
        KEYCAP.matchEntire(name)?.let { match ->
            val key = when (val k = match.groupValues[1]) {
                "number_sign", "סולמית" -> "#"
                "asterisk", "כוכבית" -> "*"
                else -> k
            }
            return key + VS16 + KEYCAP_MARK
        }
        // A name and a skin tone's: "אגודל_למעלה_גוון_עור_בינוני".
        for ((toneName, tone) in names.tones) {
            if (!name.endsWith("_$toneName")) continue
            val base = single(name.removeSuffix("_$toneName"), names) ?: continue
            return String(Character.toChars(base)) + tone
        }
        return null
    }

    /** The one code point [name] stands for, without its emoji selector, for a base with a skin tone. */
    private fun single(name: String, names: Names): Int? {
        val emoji = names.byName[name] ?: names.english[name] ?: return null
        val points = emoji.codePoints().toArray().filter { it != VS16.code }
        return points.singleOrNull()
    }

    /** An emoji by its code points in hex ("1f468_1f469": "_" for a joiner), in the form the names have; or null. */
    private fun fromKey(body: String, names: Names): String? {
        names.byKey[body]?.let { return it }
        // Newer than the names: its code points, when one is outside the Basic Multilingual Plane (an emoji, then).
        val parts = body.split('-', '_')
        val points = parts.map { it.toIntOrNull(16)?.takeIf(Character::isValidCodePoint) ?: return null }
        if (points.none { it > 0xFFFF } || points.any { it in 0xD800..0xDFFF }) return null
        val out = StringBuilder()
        var p = 0
        for ((index, part) in parts.withIndex()) {
            if (index > 0) {
                val separator = body[p - 1]
                if (separator == '_') out.append(ZWJ)
            }
            out.appendCodePoint(points[index])
            p += part.length + 1
        }
        return out.toString()
    }

    /** The key of an emoji: its code points in hex, "-" between them and "_" for a joiner, without the selector. */
    fun keyOf(emoji: String): String {
        val key = StringBuilder()
        var joined = false
        for (cp in emoji.codePoints().toArray()) {
            if (cp == VS16.code) continue
            if (cp == ZWJ.code) {
                joined = true
                continue
            }
            if (key.isNotEmpty()) key.append(if (joined) '_' else '-')
            key.append(cp.toString(16).padStart(4, '0'))
            joined = false
        }
        return key.toString()
    }

    private fun fromHex(hex: String, separator: Char): String? {
        val out = StringBuilder()
        for (part in hex.split(separator)) {
            val cp = part.toIntOrNull(16) ?: return null
            if (!Character.isValidCodePoint(cp)) return null
            out.appendCodePoint(cp)
        }
        return out.toString().ifEmpty { null }
    }

    private fun names(): Names {
        names?.let { return it }
        val load = loader ?: return EMPTY
        synchronized(this) {
            names?.let { return it }
            val loaded = try {
                build(load())
            } catch (e: Exception) {
                EMPTY
            }
            names = loaded
            return loaded
        }
    }

    private fun build(byName: Map<String, String>): Names {
        val byKey = HashMap<String, String>(byName.size)
        val english = HashMap<String, String>(1_500)
        for (emoji in byName.values) {
            byKey.putIfAbsent(keyOf(emoji), emoji)
            val points = emoji.codePoints().toArray().filter { it != VS16.code }
            val single = points.singleOrNull() ?: continue
            val name = runCatching { Character.getName(single) }.getOrNull() ?: continue
            val code = name.lowercase().replace(NOT_WORD, "_").trim('_')
            if (code.isNotEmpty()) english.putIfAbsent(code, emoji)
        }
        val tones = TONE_POINTS.flatMap { cp ->
            val tone = String(Character.toChars(cp))
            (byName.entries + english.entries).filter { it.value == tone }.map { it.key to tone }
        }
        return Names(byName, byKey, english, tones)
    }

    private val EMPTY = Names(emptyMap(), emptyMap(), emptyMap(), emptyList())

    /** Stips++ reads no longer code. */
    private const val MAX_BODY = 160

    /** "(x*N)". */
    private const val CODE_LENGTH = 5
    private const val ZWJ = '\u200D'
    private const val VS16 = '\uFE0F'
    private const val KEYCAP_MARK = '\u20E3'
    private const val REGIONAL_A = 0x1F1E6
    private val TONE_POINTS = 0x1F3FB..0x1F3FF
    private val HEX_BODY = Regex("[0-9a-f]{4,6}(?:[-_][0-9a-f]{4,6}){0,15}")
    private val NAME_BODY = Regex("[a-z0-9\u05D0-\u05EA\u05F3\u05F4]+(?:__?[a-z0-9\u05D0-\u05EA\u05F3\u05F4]+){0,40}")
    private val FLAG = Regex("(?:flag|דגל)_([a-z]{2})")
    private val KEYCAP = Regex("(?:keycap|מקש)_([0-9]|number_sign|asterisk|סולמית|כוכבית)")
    private val NOT_WORD = Regex("[^a-z0-9]+")
}
