package io.github.eyalshimshi.betterstips.data

import android.content.Context
import io.github.eyalshimshi.betterstips.util.StipsSearch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException

/**
 * Recent question searches (#51, v0.26), newest first, kept on this phone only: a file in Android's no-backup folder,
 * so a backup or a new phone never carries them. *Clear* forgets them.
 */
class SearchHistory(context: Context) {
    private val file = File(context.noBackupFilesDir, "search_history.txt")
    private val _recent = MutableStateFlow(read())
    val recent: StateFlow<List<String>> = _recent.asStateFlow()

    fun add(asked: String) {
        val next = StipsSearch.remember(_recent.value, asked)
        if (next == _recent.value) return
        _recent.value = next
        write(next)
    }

    /** Forgets one search: a long press on it, then *Delete*. */
    fun remove(entry: String) {
        val next = StipsSearch.forget(_recent.value, entry)
        if (next == _recent.value) return
        _recent.value = next
        if (next.isEmpty()) file.delete() else write(next)
    }

    fun clear() {
        _recent.value = emptyList()
        file.delete()
    }

    private fun read(): List<String> = try {
        if (file.exists()) {
            file.readLines().map(StipsSearch::query).filter { it.isNotEmpty() }.distinct().take(StipsSearch.MAX_RECENT)
        } else {
            emptyList()
        }
    } catch (e: IOException) {
        emptyList()
    }

    private fun write(list: List<String>) {
        try {
            file.writeText(list.joinToString("\n"))
        } catch (e: IOException) {
            // Only a convenience: the next search tries again.
        }
    }
}
