package io.github.eyalshimshi.betterstips.data

import android.content.Context
import io.github.eyalshimshi.betterstips.data.api.ApiException
import io.github.eyalshimshi.betterstips.diag.NetLog
import io.github.eyalshimshi.betterstips.util.BioMark
import io.github.eyalshimshi.betterstips.util.BioPromo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the invisible Stips+ mark at the start of the signed-in user's bio (v0.27, D-211), so other Stips+ users see the
 * "+" by their name: added on sign-in and on the first start after the update, then checked at most once a day per
 * account (a website edit may have taken it out). Settings → Privacy → "Show I use Stips+" off takes it out again. An
 * empty bio gets none (a bio of invisible characters alone would hide the profile's quote on the site), nor one with no
 * room left ([BioPromo.BIO_MAX]); the next day's check, or saving the bio in the app, tries again. Stips++'s block, and
 * everything the person wrote, stay as they are.
 */
class BioMarkSync(
    context: Context,
    private val repository: StipsRepository,
    private val session: SessionStore,
    private val settings: SettingsStore,
) {
    private val prefs = context.getSharedPreferences("bio_mark", Context.MODE_PRIVATE)
    private val running = Mutex()

    /** Checks the bio when the day's check is due, or now with [force] (the switch was flipped). */
    suspend fun check(force: Boolean = false) {
        val userId = session.session.value.userId ?: return
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong(key(userId), 0L) < CHECK_MS) return
        if (running.isLocked && !force) return
        running.withLock {
            try {
                val page = repository.profilePage(userId)
                val wanted = settings.settings.value.showStipsPlus
                val next = next(page.bio, wanted)
                if (next != null) {
                    repository.updateBio(next)
                    repository.userBadges.record(userId, page.badges, stipsPlus = BioMark.recognized(next))
                    NetLog.event("bio", if (wanted) "Stips+ mark added" else "Stips+ mark removed")
                }
                prefs.edit().putLong(key(userId), now).apply()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                NetLog.event("bio", "mark not checked: ${e.code}")
            } catch (e: Exception) {
                NetLog.event("bio", "mark not checked: ${e.javaClass.simpleName}")
            }
        }
    }

    /** Signing out forgets when each account was checked. */
    fun clear() = prefs.edit().clear().apply()

    private fun key(userId: Long) = "checked_$userId"

    companion object {
        /** A day between checks of one account. */
        const val CHECK_MS = 24L * 60 * 60 * 1000

        /**
         * The bio to save so it has our mark when [wanted] (and has words and room) and none otherwise, or null when
         * [bio] is right as it is. Pure.
         */
        fun next(bio: String?, wanted: Boolean): String? {
            val has = BioMark.has(bio)
            if (!wanted) return if (has) BioMark.withoutMark(bio) else null
            if (has || BioMark.visible(bio).isBlank()) return null
            val marked = BioMark.withMark(bio)
            return marked.takeIf { it.length <= BioPromo.BIO_MAX }
        }
    }
}
