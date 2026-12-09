package io.github.eyalshimshi.betterstips.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException

/**
 * Chats marked unread by hand (v0.27), as in WhatsApp: Stips has no such mark, so it's kept on this phone, per account,
 * in Android's no-backup folder. Chats shows a dot by such a chat, and the Chats tab a dot when there's one; opening
 * the chat, or *Mark as read*, takes it off. Signing out forgets them.
 */
class ChatUnreadMarks(context: Context) {
    private val file = File(context.noBackupFilesDir, FILE_NAME)
    private val lock = Any()
    private val _marks = MutableStateFlow(read())

    /** Per account, the people whose chat is marked unread. */
    val marks: StateFlow<Map<Long, Set<Long>>> = _marks.asStateFlow()

    fun isMarked(account: Long, userId: Long): Boolean = userId in _marks.value[account].orEmpty()

    /** Marks the chat with [userId] unread, or takes the mark off. */
    fun mark(account: Long, userId: Long, unread: Boolean) {
        var changed = false
        _marks.update { current -> withMark(current, account, userId, unread).also { changed = it != current } }
        if (changed) write(_marks.value)
    }

    /** Signing out leaves nothing of the account (#14). */
    fun clear() {
        _marks.value = emptyMap()
        synchronized(lock) { file.delete() }
    }

    private fun write(marks: Map<Long, Set<Long>>) {
        synchronized(lock) {
            try {
                if (marks.isEmpty()) file.delete() else file.writeText(encode(marks))
            } catch (e: IOException) {
                // Only a convenience: the next change writes again.
            }
        }
    }

    private fun read(): Map<Long, Set<Long>> = try {
        if (file.exists()) decode(file.readText()) else emptyMap()
    } catch (e: IOException) {
        emptyMap()
    }

    companion object {
        const val FILE_NAME = "chat_unread_marks.txt"

        /** The most chats marked at once per account; past it, the oldest mark goes. */
        const val MAX = 50

        /** [marks] with the chat with [userId] marked unread for [account], or not. Pure. */
        fun withMark(marks: Map<Long, Set<Long>>, account: Long, userId: Long, unread: Boolean): Map<Long, Set<Long>> {
            val mine = marks[account].orEmpty()
            val next = if (unread) (mine - userId + userId).toList().takeLast(MAX).toSet() else mine - userId
            if (next == mine) return marks
            return if (next.isEmpty()) marks - account else marks + (account to next)
        }

        /** One line per account: "account:id,id". Pure. */
        fun encode(marks: Map<Long, Set<Long>>): String =
            marks.entries.joinToString("\n") { (account, ids) -> "$account:" + ids.joinToString(",") }

        /** What [encode] wrote; lines it can't read are left out. Pure. */
        fun decode(text: String): Map<Long, Set<Long>> = text.lineSequence().mapNotNull { line ->
            val account = line.substringBefore(':', "").trim().toLongOrNull() ?: return@mapNotNull null
            val ids = line.substringAfter(':', "").split(',').mapNotNull { it.trim().toLongOrNull()?.takeIf { id -> id > 0 } }
            if (ids.isEmpty()) null else account to LinkedHashSet(ids)
        }.toMap()
    }
}
