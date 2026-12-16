package io.github.eyalshimshi.betterstips.data

import android.content.Context
import android.content.SharedPreferences
import io.github.eyalshimshi.betterstips.data.model.ModeratorRank
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/** The newest answer Stips+ showed on each question, so a notification can open at what's new since (v0.10). */
class ReadMarks(context: Context) {
    private val prefs = context.getSharedPreferences("read_marks", Context.MODE_PRIVATE)

    fun newestSeen(questionId: Long): Long? = prefs.getLong(questionId.toString(), 0L).takeIf { it > 0 }

    fun markSeen(questionId: Long, newestAnswerId: Long) {
        if (newestAnswerId <= (newestSeen(questionId) ?: 0L)) return
        prefs.edit().putLong(questionId.toString(), newestAnswerId).apply()
        keepNewest(prefs, MAX)
    }

    /** Signing out forgets what this account read (#14). */
    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val MAX = 500
    }
}

/**
 * The newest message Stips+ showed in each chat (v0.13), so the next visit can mark what came since as unread when
 * Stips' own count isn't at hand. Keyed by the other person's id; the chats with the oldest marks go first past [MAX].
 */
class ChatReadMarks(context: Context) {
    private val prefs = context.getSharedPreferences("chat_read_marks", Context.MODE_PRIVATE)

    fun newestSeen(userId: Long): Long? = prefs.getLong(userId.toString(), 0L).takeIf { it > 0 }

    fun markSeen(userId: Long, newestMessageId: Long) {
        if (newestMessageId <= (newestSeen(userId) ?: 0L)) return
        prefs.edit().putLong(userId.toString(), newestMessageId).apply()
        val all = prefs.all
        if (all.size <= MAX) return
        val drop = all.entries.sortedBy { (it.value as? Long) ?: 0L }.take(all.size - MAX).map { it.key }
        prefs.edit().apply { drop.forEach { remove(it) } }.apply()
    }

    /** Signing out forgets this account's chats (#14). */
    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val MAX = 300
    }
}

/**
 * Which answers each of the user's easy replies points at, so its carets can be corrected after posting (v0.10). One
 * target is kept as a number, as before; two (v0.27, a held swipe) as "id,id".
 */
class ReplyTargets(context: Context) {
    private val prefs = context.getSharedPreferences("reply_targets", Context.MODE_PRIVATE)

    fun target(answerId: Long): Long? = targets(answerId).firstOrNull()

    /** The answers [answerId] replies to, in the order of its pointers. */
    fun targets(answerId: Long): List<Long> = decode(prefs.all[answerId.toString()])

    fun remember(answerId: Long, targetId: Long) = remember(answerId, listOf(targetId))

    fun remember(answerId: Long, targets: List<Long>) {
        val key = answerId.toString()
        when (targets.size) {
            0 -> prefs.edit().remove(key).apply()
            1 -> prefs.edit().remove(key).putLong(key, targets[0]).apply()
            else -> prefs.edit().remove(key).putString(key, targets.joinToString(",")).apply()
        }
        keepNewest(prefs, MAX)
    }

    /** An edited answer that doesn't reply any more (#56): nothing to correct later. */
    fun forget(answerId: Long) {
        if (prefs.contains(answerId.toString())) prefs.edit().remove(answerId.toString()).apply()
    }

    /** Signing out forgets this account's replies (#14). */
    fun clear() = prefs.edit().clear().apply()

    companion object {
        private const val MAX = 300

        /** What [remember] kept: a number, or numbers joined by commas. Pure. */
        fun decode(value: Any?): List<Long> = when (value) {
            is Long -> listOfNotNull(value.takeIf { it > 0 })
            is String -> value.split(',').mapNotNull { it.trim().toLongOrNull()?.takeIf { id -> id > 0 } }
            else -> emptyList()
        }
    }
}

/** Keeps the [max] entries with the highest ids (Stips' ids grow with time), so these lists stay small. */
private fun keepNewest(prefs: SharedPreferences, max: Int) {
    val keys = prefs.all.keys
    if (keys.size <= max) return
    val drop = keys.sortedBy { it.toLongOrNull() ?: 0L }.take(keys.size - max)
    prefs.edit().apply { drop.forEach { remove(it) } }.apply()
}

/**
 * The badges of people who answer (`profile.page_data`), kept for a day (#31), so answers can show who's a moderator
 * without opening profiles (v0.10). A moderator's entry also keeps the gender, for "נאמן" or "נאמנת". Since v0.27 the
 * same page's bio also says whether they use Stips+ (D-212), for the "+" by their name, at no extra request.
 */
class UserBadges(context: Context) {
    /** [stipsPlus]: their bio has the mark or the line (D-211); null for an entry from before v0.27, not read yet. */
    data class Entry(val badges: Set<String>, val female: Boolean?, val checkedAt: Long, val stipsPlus: Boolean? = null) {
        val moderator: ModeratorRank? get() = ModeratorRank.of(badges)
    }

    private val prefs = context.getSharedPreferences("user_badges", Context.MODE_PRIVATE)
    private val entries = ConcurrentHashMap<Long, Entry>()

    @Volatile private var loaded = false

    private val _version = MutableStateFlow(0)

    /** Changes when someone's moderator mark does, so screens draw it. */
    val version: StateFlow<Int> = _version.asStateFlow()

    fun entry(userId: Long): Entry? {
        load()
        return entries[userId]
    }

    /** Whether [userId] hasn't been checked in the last day, or not since v0.27 (whether they use Stips+). */
    fun needsLookup(userId: Long, now: Long = System.currentTimeMillis()): Boolean {
        val entry = entry(userId) ?: return true
        return entry.stipsPlus == null || now - entry.checkedAt >= TTL_MS
    }

    /** Whether [userId]'s bio says they use Stips+, as last read; false when unknown. */
    fun usesStipsPlus(userId: Long): Boolean = entry(userId)?.stipsPlus == true

    fun record(
        userId: Long,
        badges: Collection<String>,
        female: Boolean? = null,
        stipsPlus: Boolean? = null,
        now: Long = System.currentTimeMillis(),
    ) {
        load()
        val before = entries[userId]
        val entry = Entry(badges.toSet(), female ?: before?.female, now, stipsPlus ?: before?.stipsPlus)
        entries[userId] = entry
        prefs.edit().putString(userId.toString(), encode(entry)).apply()
        if (entries.size > MAX) trim()
        if (before?.moderator != entry.moderator || before?.female != entry.female || before?.stipsPlus != entry.stipsPlus) {
            _version.update { it + 1 }
        }
    }

    /** A profile was opened: its gender, for a moderator's mark. */
    fun recordGender(userId: Long, female: Boolean) {
        load()
        val before = entries[userId] ?: return
        if (before.female == female) return
        val entry = before.copy(female = female)
        entries[userId] = entry
        prefs.edit().putString(userId.toString(), encode(entry)).apply()
        _version.update { it + 1 }
    }

    private fun load() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            prefs.all.forEach { (key, value) ->
                val id = key.toLongOrNull() ?: return@forEach
                val entry = (value as? String)?.let(::decode) ?: return@forEach
                entries.putIfAbsent(id, entry)
            }
            loaded = true
        }
    }

    private fun trim() {
        val drop = entries.entries.sortedBy { it.value.checkedAt }.take(entries.size - MAX).map { it.key }
        drop.forEach { entries.remove(it) }
        prefs.edit().apply { drop.forEach { remove(it.toString()) } }.apply()
    }

    companion object {
        /** Each person is checked again after a day (#31, v0.18; two weeks before): a new moderator shows within a day. */
        const val TTL_MS = 24L * 60 * 60 * 1000
        const val MAX = 3_000

        /** "moderator,old_expert|f|1730000000000|p" (gender "f", "m" or empty; "p" for Stips+, "n" not, since v0.27). Pure. */
        fun encode(entry: Entry): String {
            val gender = when (entry.female) {
                true -> "f"
                false -> "m"
                null -> ""
            }
            val plus = when (entry.stipsPlus) {
                true -> "p"
                false -> "n"
                null -> ""
            }
            return entry.badges.joinToString(",") + "|" + gender + "|" + entry.checkedAt + "|" + plus
        }

        /** The entry [encode] wrote (also before v0.27, without the last part), or null. Pure. */
        fun decode(text: String): Entry? {
            val parts = text.split('|')
            if (parts.size != 3 && parts.size != 4) return null
            val at = parts[2].toLongOrNull() ?: return null
            val female = when (parts[1]) {
                "f" -> true
                "m" -> false
                else -> null
            }
            val stipsPlus = when (parts.getOrNull(3)) {
                "p" -> true
                "n" -> false
                else -> null
            }
            return Entry(parts[0].split(',').filter { it.isNotBlank() }.toSet(), female, at, stipsPlus)
        }
    }
}
