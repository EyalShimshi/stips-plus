package io.github.eyalshimshi.betterstips.util

import io.github.eyalshimshi.betterstips.data.model.QuestionFocus
import io.github.eyalshimshi.betterstips.data.model.StipsNotification
import io.github.eyalshimshi.betterstips.data.model.TagFeed
import java.net.URLDecoder
import java.net.URLEncoder

object Links {
    private val url = Regex("""https?://[^\s<>"'\u05f3\u05f4]+""", RegexOption.IGNORE_CASE)
    private val trailing = ".,;:!?)]}\u05be"
    private val questionLink = Regex("""^https?://(?:www\.)?stips\.co\.il/ask/(\d+)""", RegexOption.IGNORE_CASE)
    private val profileLink = Regex("""^https?://(?:www\.)?stips\.co\.il/profile/(\d+)""", RegexOption.IGNORE_CASE)

    /** Where the URLs are in [text], without trailing punctuation. */
    fun find(text: String): List<IntRange> = url.findAll(text).mapNotNull { match ->
        var end = match.range.last
        while (end > match.range.first && text[end] in trailing) end--
        val range = match.range.first..end
        if (text.substring(range).length > "https://".length) range else null
    }.toList()

    /** The question id in a Stips question link, or null. */
    fun questionId(link: String): Long? = questionLink.find(link.trim())?.groupValues?.get(1)?.toLongOrNull()

    /** The user id in a Stips profile link, or null. */
    fun profileId(link: String): Long? = profileLink.find(link.trim())?.groupValues?.get(1)?.toLongOrNull()

    /**
     * "example.com" for a link, for compact labels. Only the real host: a "name@" before it (which browsers skip)
     * is dropped, so "https://stips.co.il@other.example" reads "other.example" (#14).
     */
    fun host(link: String): String {
        val authority = Regex("""^https?://([^/?#\\]+)""", RegexOption.IGNORE_CASE).find(link.trim())?.groupValues?.get(1) ?: return link
        val hostAndPort = authority.substringAfterLast('@')
        val host = if (hostAndPort.startsWith("[")) hostAndPort.substringBefore(']') + "]" else hostAndPort.substringBefore(':')
        return host.removePrefix("www.").removePrefix("WWW.").ifEmpty { link }
    }

    private val messagesLink = Regex("""^https?://(?:www\.)?stips\.co\.il/messages(?:[/?#].*)?$""", RegexOption.IGNORE_CASE)

    /** Where a Stips link leads inside the app, or null for links that belong in the browser. */
    fun deepLink(link: String?): DeepLink? {
        if (link.isNullOrBlank()) return null
        questionId(link)?.let { return DeepLink.Question(it) }
        profileId(link)?.let { return DeepLink.Profile(it) }
        if (messagesLink.matches(link.trim())) return DeepLink.Messages
        // A feed someone shared (#40): the website's link for it. Saving it gives it an id of its own.
        TagFeedRules.fromShareLink(link, SHARED_FEED_ID)?.let { return DeepLink.Feed(it) }
        return null
    }

    /** The id a shared feed carries until it's added. */
    const val SHARED_FEED_ID = "shared"
}

/** A place in the app that a link, a phone notification or a launcher shortcut opens. */
sealed interface DeepLink {
    /** A question; [focus] says where to open it when a notification leads there (v0.10). */
    data class Question(val id: Long, val focus: QuestionFocus? = null) : DeepLink

    data class Profile(val id: Long) : DeepLink

    data object Messages : DeepLink

    /** One chat (the chats widget's rows, #8). */
    data class Conversation(val userId: Long, val name: String) : DeepLink

    /** The full Hot list (the launcher shortcut). */
    data object Hot : DeepLink

    /** A notice from Stips' team, shown in full over the app: a phone notification about it was tapped (v0.18, #27). */
    data class TeamNotice(val notice: StipsNotification) : DeepLink

    /** Text another app shared to Stips+ (v0.19): picking up to five chats to send it to. */
    data class SendTo(val text: String) : DeepLink

    /** A feed someone shared (#40): Stips+ offers to add it. */
    data class Feed(val feed: TagFeed) : DeepLink
}

/** Launcher shortcuts (`res/xml/shortcuts.xml`): each opens MainActivity with its own action. */
object Shortcuts {
    const val ACTION_HOT = "io.github.eyalshimshi.betterstips.action.HOT"
    const val ACTION_CHATS = "io.github.eyalshimshi.betterstips.action.CHATS"

    /** A row of the chats widget or a message notification (v0.11): [chatUri] says which chat. Only the app sends it. */
    const val ACTION_CHAT = "io.github.eyalshimshi.betterstips.action.CHAT"
    const val ID_HOT = "hot"
    const val ID_CHATS = "chats"
    private const val CHAT_PREFIX = "stipsplus://chat/"
    private val chatLink = Regex("""^stipsplus://chat/(\d+)(?:\?name=(.*))?$""")

    /**
     * Where a shortcut's (or the chats widget's) intent leads, or null for any other intent. A chat's link keeps its
     * name only from the app's own taps ([trusted], v0.27, D-209); from anyone else the chat opens without one until
     * the person's profile loads, so another app can't put "מערכת סטיפס" on someone else's chat.
     */
    fun link(action: String?, data: String? = null, trusted: Boolean = false): DeepLink? = when (action) {
        ACTION_HOT -> DeepLink.Hot
        ACTION_CHATS -> DeepLink.Messages
        ACTION_CHAT -> chat(data, trusted) ?: DeepLink.Messages
        else -> null
    }

    /** One chat's address for [ACTION_CHAT]: a different one per chat, so Android keeps their taps apart. Pure. */
    fun chatUri(userId: Long, name: String): String = CHAT_PREFIX + userId + "?name=" + URLEncoder.encode(name, "UTF-8")

    private fun chat(data: String?, trusted: Boolean): DeepLink.Conversation? {
        val match = chatLink.matchEntire(data?.trim() ?: return null) ?: return null
        val userId = match.groupValues[1].toLongOrNull() ?: return null
        val name = if (trusted) runCatching { URLDecoder.decode(match.groupValues[2], "UTF-8") }.getOrDefault("") else ""
        return DeepLink.Conversation(userId, name)
    }
}
