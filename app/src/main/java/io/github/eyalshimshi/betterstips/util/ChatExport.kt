package io.github.eyalshimshi.betterstips.util

import io.github.eyalshimshi.betterstips.data.model.ChatMessage
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * "Export chat" (v0.27): a chat as a text file, the way WhatsApp exports one. A line per message, oldest first,
 * "d.M.yyyy, HH:mm - Name: text"; a message's further lines follow as they were written. Pure.
 */
object ChatExport {
    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("d.M.yyyy, HH:mm", Locale.ROOT)

    /** What can't be in a file's name on Android or on a computer it's sent to. */
    private val UNSAFE = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    private val SPACES = Regex("\\s+")
    private const val MAX_NAME = 80

    /** The whole chat as text; [myId]'s messages under [myName], everyone else's under [otherName]. */
    fun text(messages: List<ChatMessage>, myId: Long?, myName: String, otherName: String, zone: ZoneId): String = buildString {
        for (message in messages.sortedBy { it.id }) {
            val name = if (myId != null && message.fromUserId == myId) myName else otherName
            message.time?.let { append(TIME.format(it.atZone(zone))).append(" - ") }
            append(name).append(": ")
            append(message.text.replace("\r\n", "\n").replace('\r', '\n').trimEnd())
            append('\n')
        }
    }

    /** The file's name, from [title] ("Stips+ chat with …"): without what a file name can't have, and not too long. */
    fun fileName(title: String): String {
        val clean = title.replace(UNSAFE, " ").replace(SPACES, " ").trim().take(MAX_NAME).trim()
        return clean.ifEmpty { "Stips+ chat" } + ".txt"
    }
}
