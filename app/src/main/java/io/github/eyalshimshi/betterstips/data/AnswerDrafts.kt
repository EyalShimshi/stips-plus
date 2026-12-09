package io.github.eyalshimshi.betterstips.data

import android.content.Context
import io.github.eyalshimshi.betterstips.data.model.AnswerLink
import io.github.eyalshimshi.betterstips.data.parse.arr
import io.github.eyalshimshi.betterstips.data.parse.asArray
import io.github.eyalshimshi.betterstips.data.parse.asObject
import io.github.eyalshimshi.betterstips.data.parse.bool
import io.github.eyalshimshi.betterstips.data.parse.long
import io.github.eyalshimshi.betterstips.data.parse.primitiveText
import io.github.eyalshimshi.betterstips.data.parse.str
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** An answer being written (v0.27): its words, its link, whether it's anonymous, and the answers it replies to. */
data class AnswerDraft(
    val text: String,
    val link: AnswerLink? = null,
    val anonymous: Boolean = false,
    val replyTo: List<Long> = emptyList(),
)

/**
 * What was typed as an answer and not posted (v0.27), as chats keep theirs (#57): the composer has it again when the
 * question opens. Per account and question, with its link, its anonymous switch and the answers it replies to. On this
 * phone only, in Android's no-backup folder; posting clears it, signing out forgets all. Edits aren't drafts.
 */
class AnswerDrafts(context: Context, private val scope: CoroutineScope) {
    data class Key(val account: Long, val questionId: Long)

    private val file = File(context.noBackupFilesDir, FILE_NAME)
    private val temp = File(context.noBackupFilesDir, "$FILE_NAME.tmp")
    private val lock = Any()
    private val drafts = MutableStateFlow(read())
    private val writeScheduled = AtomicBoolean(false)

    fun get(account: Long, questionId: Long): AnswerDraft? = drafts.value[Key(account, questionId)]

    /** Keeps [draft] for [questionId], or forgets it when it has neither words nor a link; on disk a moment later. */
    fun set(account: Long, questionId: Long, draft: AnswerDraft?) {
        var changed = false
        drafts.update { current -> putDraft(current, Key(account, questionId), draft).also { changed = it != current } }
        if (changed) scheduleWrite()
    }

    /** Signing out leaves nothing of the account (#14): every draft goes. */
    fun clear() {
        drafts.value = emptyMap()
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
            val current = drafts.value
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

    private fun read(): Map<Key, AnswerDraft> = try {
        if (file.exists()) decode(file.readText()) else emptyMap()
    } catch (e: Exception) {
        emptyMap()
    }

    companion object {
        const val FILE_NAME = "answer_drafts.json"

        /** The most questions with a draft kept; past it, the one written in longest ago goes. */
        const val MAX = 100
        private const val WRITE_DELAY_MS = 500L

        /** A draft worth keeping: words, or a link attached. Pure. */
        fun worthKeeping(draft: AnswerDraft?): Boolean = draft != null && (draft.text.isNotBlank() || draft.link != null)

        /** [drafts] with [draft] for [key], the latest last, or without it when it isn't [worthKeeping]. Pure. */
        fun putDraft(drafts: Map<Key, AnswerDraft>, key: Key, draft: AnswerDraft?): Map<Key, AnswerDraft> {
            val kept = draft?.takeIf { worthKeeping(it) }
            if (drafts[key] == kept) return drafts
            val next = LinkedHashMap(drafts)
            next.remove(key)
            if (kept != null) next[key] = kept
            while (next.size > MAX) next.remove(next.keys.first())
            return next
        }

        /** The file's JSON, the latest last. Pure. */
        fun encode(drafts: Map<Key, AnswerDraft>): String = buildJsonArray {
            drafts.forEach { (key, draft) ->
                addJsonObject {
                    put("account", key.account)
                    put("question", key.questionId)
                    put("text", draft.text)
                    draft.link?.let { link ->
                        put("link", link.url)
                        link.title?.let { put("linkTitle", it) }
                    }
                    if (draft.anonymous) put("anonymous", true)
                    if (draft.replyTo.isNotEmpty()) putJsonArray("replyTo") { draft.replyTo.forEach { add(it) } }
                }
            }
        }.toString()

        /** What [encode] wrote; entries it can't read are left out. Pure. */
        fun decode(json: String): Map<Key, AnswerDraft> {
            val result = LinkedHashMap<Key, AnswerDraft>()
            Json.parseToJsonElement(json).asArray()?.forEach { element ->
                val o = element.asObject() ?: return@forEach
                val account = o.long("account") ?: return@forEach
                val question = o.long("question") ?: return@forEach
                val link = o.str("link")?.takeIf { it.isNotBlank() }?.let { AnswerLink(it, o.str("linkTitle")?.takeIf { title -> title.isNotBlank() }) }
                val draft = AnswerDraft(
                    text = o.str("text").orEmpty(),
                    link = link,
                    anonymous = o.bool("anonymous") == true,
                    replyTo = o.arr("replyTo")?.mapNotNull { it.primitiveText()?.trim()?.toLongOrNull() }.orEmpty(),
                )
                if (worthKeeping(draft)) result[Key(account, question)] = draft
            }
            return result
        }
    }
}
