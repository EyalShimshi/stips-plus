package io.github.eyalshimshi.betterstips.data

import android.content.Context
import io.github.eyalshimshi.betterstips.data.parse.asArray
import io.github.eyalshimshi.betterstips.data.parse.asObject
import io.github.eyalshimshi.betterstips.data.parse.long
import io.github.eyalshimshi.betterstips.data.parse.str
import io.github.eyalshimshi.betterstips.util.ReplyRefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** A message being written in a chat (#57): its words, the message it replies to, the question it's about. */
data class ChatDraft(val text: String, val replyTo: Long? = null, val about: Long? = null)

/**
 * What was typed in each chat and not sent yet (#57), kept as WhatsApp keeps it: the box has it again when the chat
 * opens, and Chats shows it in place of the last message. Per account and chat, with the message it replies to and the
 * question it's about (reply in private), so a reply still points at the right message. On this phone only, in
 * Android's no-backup folder, so a backup or a new phone never carries it; sending clears it, signing out forgets all.
 */
class ChatDrafts(context: Context, private val scope: CoroutineScope) {
    data class Key(val account: Long, val userId: Long)

    private val file = File(context.noBackupFilesDir, FILE_NAME)
    private val temp = File(context.noBackupFilesDir, "$FILE_NAME.tmp")
    private val lock = Any()
    private val _drafts = MutableStateFlow(read())
    val drafts: StateFlow<Map<Key, ChatDraft>> = _drafts.asStateFlow()
    private val writeScheduled = AtomicBoolean(false)

    fun get(account: Long, userId: Long): ChatDraft? = _drafts.value[Key(account, userId)]

    /** Keeps [draft] for the chat with [userId], or forgets it when it has no words; on disk a moment later. */
    fun set(account: Long, userId: Long, draft: ChatDraft?) {
        var changed = false
        _drafts.update { current -> putDraft(current, Key(account, userId), draft).also { changed = it != current } }
        if (changed) scheduleWrite()
    }

    /** Signing out leaves nothing of the account (#14): every draft goes. */
    fun clear() {
        _drafts.value = emptyMap()
        synchronized(lock) {
            file.delete()
            temp.delete()
        }
    }

    // One write for a burst of typing, with what's kept by then.
    private fun scheduleWrite() {
        if (!writeScheduled.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            delay(WRITE_DELAY_MS)
            writeScheduled.set(false)
            write()
        }
    }

    private fun write() {
        synchronized(lock) {
            val current = _drafts.value
            try {
                if (current.isEmpty()) {
                    file.delete()
                } else {
                    val json = encode(current)
                    temp.writeText(json)
                    if (!temp.renameTo(file)) {
                        file.writeText(json)
                        temp.delete()
                    }
                }
            } catch (e: IOException) {
                // Only a convenience: the next change writes again.
            }
        }
    }

    private fun read(): Map<Key, ChatDraft> = try {
        if (file.exists()) decode(file.readText()) else emptyMap()
    } catch (e: Exception) {
        emptyMap()
    }

    companion object {
        const val FILE_NAME = "chat_drafts.json"

        /** The most chats with a draft kept; past it, the one written in longest ago goes. */
        const val MAX = 100
        private const val WRITE_DELAY_MS = 500L
        private const val PREVIEW_MAX = 200

        /** [drafts] with [draft] for [key], the latest last, or without it when it has no words. Pure. */
        fun putDraft(drafts: Map<Key, ChatDraft>, key: Key, draft: ChatDraft?): Map<Key, ChatDraft> {
            val kept = draft?.takeIf { it.text.isNotBlank() }
            if (drafts[key] == kept) return drafts
            val next = LinkedHashMap(drafts)
            next.remove(key)
            if (kept != null) next[key] = kept
            while (next.size > MAX) next.remove(next.keys.first())
            return next
        }

        /**
         * What Chats shows for [draft] in place of the last message, after "Draft:": its words on one line, without the
         * carets it opens with. Null when it has none, as when a reply was started and nothing typed yet. Pure.
         */
        fun preview(draft: ChatDraft?): String? {
            val text = draft?.text ?: return null
            if (ReplyRefs.withoutReply(text).isBlank()) return null
            return ReplyRefs.snippet(text, PREVIEW_MAX, hideLeading = true).takeIf { it.isNotEmpty() }
        }

        /** The file's JSON, the latest last. Pure. */
        fun encode(drafts: Map<Key, ChatDraft>): String = buildJsonArray {
            drafts.forEach { (key, draft) ->
                addJsonObject {
                    put("account", key.account)
                    put("user", key.userId)
                    put("text", draft.text)
                    draft.replyTo?.let { put("replyTo", it) }
                    draft.about?.let { put("about", it) }
                }
            }
        }.toString()

        /** What [encode] wrote; entries it can't read are left out. Pure. */
        fun decode(json: String): Map<Key, ChatDraft> {
            val drafts = LinkedHashMap<Key, ChatDraft>()
            Json.parseToJsonElement(json).asArray()?.forEach { element ->
                val o = element.asObject() ?: return@forEach
                val account = o.long("account") ?: return@forEach
                val user = o.long("user") ?: return@forEach
                val text = o.str("text")?.takeIf { it.isNotBlank() } ?: return@forEach
                drafts[Key(account, user)] = ChatDraft(text, o.long("replyTo"), o.long("about"))
            }
            return drafts
        }
    }
}
