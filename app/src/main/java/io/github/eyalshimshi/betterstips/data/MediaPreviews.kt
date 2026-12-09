package io.github.eyalshimshi.betterstips.data

import io.github.eyalshimshi.betterstips.diag.NetLog
import io.github.eyalshimshi.betterstips.util.MediaLinks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * What the cards for YouTube and Spotify links show (v0.27): the site's oEmbed answer (title, channel, picture), read
 * once a card is on screen, without cookies, one at a time, and kept for the app session. Nothing goes to Stips.
 */
class MediaPreviews(private val client: OkHttpClient) {
    sealed interface Preview {
        data class Found(val card: MediaLinks.Card) : Preview

        /** The site has nothing to show there (a private or deleted video): the card shows the link without a title. */
        data object Missing : Preview
    }

    private val cache = object : LinkedHashMap<String, Preview>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Preview>?): Boolean = size > CACHE_SIZE
    }
    private val lock = Mutex()

    fun cached(media: MediaLinks.Media): Preview? = synchronized(cache) { cache[media.canonical] }

    /** Asks the site when [media] isn't known yet; null when it couldn't now (offline), so the card asks again next time. */
    suspend fun load(media: MediaLinks.Media): Preview? {
        cached(media)?.let { return it }
        return lock.withLock {
            cached(media)?.let { return@withLock it }
            fetch(media)?.also { preview -> synchronized(cache) { cache[media.canonical] = preview } }
        }
    }

    private suspend fun fetch(media: MediaLinks.Media): Preview? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(media.oembedUrl).header("Accept", "application/json").build()
            client.newCall(request).execute().use { response ->
                when {
                    // Too many questions now: the card asks again later.
                    response.code == 429 -> null
                    // Private, deleted, or never was (a made-up YouTube id answers 400, measured).
                    response.code in 400..499 -> Preview.Missing
                    !response.isSuccessful -> null
                    else -> {
                        val source = response.body?.source() ?: return@use null
                        source.request(MediaLinks.MAX_OEMBED_BYTES + 1L)
                        if (source.buffer.size > MediaLinks.MAX_OEMBED_BYTES) return@use Preview.Missing
                        MediaLinks.fromOembed(media, source.buffer.readUtf8())?.let { Preview.Found(it) } ?: Preview.Missing
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            NetLog.event("links", "a ${media.provider.label} card wasn't read: ${e.javaClass.simpleName}")
            null
        }
    }

    private companion object {
        const val CACHE_SIZE = 100
    }
}
