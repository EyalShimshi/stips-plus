package io.github.eyalshimshi.betterstips.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * New options someone who updated hasn't seen yet (v0.27, D-217): a dot by each, and on every step that leads to it,
 * from the Profile tab down (Profile → Settings → its page → the option), until its page is opened. A new install has
 * none: its intro shows the options. Each option is decided once, the first time this version runs; on this phone only.
 */
class FeatureNews(context: Context) {
    /** The options a dot can be about, each with the settings page that has it. */
    enum class Item(val key: String) {
        /** Likes and dislikes apart (D-213), in Settings → Questions and answers. */
        SplitVotes("split_votes"),
    }

    private val prefs = context.getSharedPreferences("feature_news", Context.MODE_PRIVATE)
    private val _unseen = MutableStateFlow<Set<Item>>(emptySet())

    /** What's new and not seen yet. */
    val unseen: StateFlow<Set<Item>> = _unseen.asStateFlow()

    init {
        val known = prefs.getStringSet(KEY_KNOWN, null).orEmpty()
        val waiting = prefs.getStringSet(KEY_WAITING, null).orEmpty().toMutableSet()
        val fresh = Item.entries.filter { it.key !in known }
        if (fresh.isNotEmpty()) {
            if (!firstInstall(context)) waiting += fresh.map { it.key }
            prefs.edit()
                .putStringSet(KEY_KNOWN, known + fresh.map { it.key })
                .putStringSet(KEY_WAITING, waiting)
                .apply()
        }
        _unseen.value = Item.entries.filter { it.key in waiting }.toSet()
    }

    /** [item]'s page was opened: its dots go. */
    fun seen(item: Item) {
        if (item !in _unseen.value) return
        _unseen.value = _unseen.value - item
        prefs.edit().putStringSet(KEY_WAITING, _unseen.value.map { it.key }.toSet()).apply()
    }

    private companion object {
        const val KEY_KNOWN = "known"
        const val KEY_WAITING = "waiting"

        /** The version first installed is running (not an update): its intro shows what's new. */
        @Suppress("DEPRECATION")
        fun firstInstall(context: Context): Boolean = try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.firstInstallTime == info.lastUpdateTime
        } catch (e: Exception) {
            false
        }
    }
}
