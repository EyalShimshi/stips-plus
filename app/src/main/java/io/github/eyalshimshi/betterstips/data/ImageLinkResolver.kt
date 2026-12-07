package io.github.eyalshimshi.betterstips.data

import io.github.eyalshimshi.betterstips.diag.NetLog
import io.github.eyalshimshi.betterstips.util.ImageLinks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Which picture an image link shows (#15). Image files need nothing; an imgbb page is read for the picture as it was
 * uploaded (#54: its head, about 6 KB with gzip), with its oEmbed answer (under 1 KB, but naming imgbb's medium copy)
 * when the page can't be read. Only when the person taps to see the picture, without cookies. Answers are kept for
 * the session.
 */
class ImageLinkResolver(private val client: OkHttpClient) {
    private val cache = object : LinkedHashMap<String, ImageLinks.Picture>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageLinks.Picture>?): Boolean = size > CACHE_SIZE
    }

    /** The picture behind [source], or null when it can't be read. Throws only for cancellation. */
    suspend fun resolve(source: ImageLinks.Source): ImageLinks.Picture? = when (source) {
        is ImageLinks.Source.Direct -> ImageLinks.Picture(source.imageUrl, null)
        is ImageLinks.Source.ImgbbPage -> synchronized(cache) { cache[source.id] }
            ?: fetch(source)?.also { picture -> synchronized(cache) { cache[source.id] = picture } }
    }

    private suspend fun fetch(page: ImageLinks.Source.ImgbbPage): ImageLinks.Picture? = withContext(Dispatchers.IO) {
        read(page.pageUrl, "text/html", ImageLinks.MAX_PAGE_BYTES, whole = false)?.let(ImageLinks::fromPage)
            ?: read(page.oembedUrl, "application/json", ImageLinks.MAX_OEMBED_BYTES, whole = true)?.let(ImageLinks::fromOembed)
    }

    /**
     * At most [max] bytes of [url]'s answer, so a huge one can't fill memory: all of it when [whole] (JSON), or else
     * its start (a page's head). Null when it can't be read.
     */
    private fun read(url: String, accept: String, max: Int, whole: Boolean): String? = try {
        val request = Request.Builder().url(url).header("Accept", accept).build()
        client.newCall(request).execute().use { response ->
            val body = response.body
            if (!response.isSuccessful || body == null) return@use null
            val source = body.source()
            source.request(max.toLong() + 1)
            when {
                source.buffer.size <= max -> source.buffer.readUtf8()
                whole -> null
                else -> source.buffer.readUtf8(max.toLong())
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        NetLog.event("images", "an imgbb page wasn't read: ${e.javaClass.simpleName}")
        null
    }

    private companion object {
        const val CACHE_SIZE = 50
    }
}
