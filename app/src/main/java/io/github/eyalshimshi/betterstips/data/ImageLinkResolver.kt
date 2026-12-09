package io.github.eyalshimshi.betterstips.data

import io.github.eyalshimshi.betterstips.diag.NetLog
import io.github.eyalshimshi.betterstips.util.ImageLinks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI

/**
 * Which picture an image link shows (#15). Image files need nothing; an imgbb page is read for the picture as it was
 * uploaded (#54: its head, about 6 KB with gzip), with its oEmbed answer (under 1 KB, but naming imgbb's medium copy)
 * when the page can't be read. A Pinterest pin (v0.27) is asked of Pinterest's oEmbed (about 550 bytes), whose 236 px
 * picture leads to the original, or else a large copy; a pin.it link is followed to its pin first. Only when the person
 * taps to see the picture, without cookies. Answers are kept for the session.
 */
class ImageLinkResolver(private val client: OkHttpClient) {
    private val cache = object : LinkedHashMap<String, ImageLinks.Picture>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageLinks.Picture>?): Boolean = size > CACHE_SIZE
    }

    /** For pin.it (v0.27): each redirect read by hand, so the pin's page (about 1.5 MB) is never downloaded. */
    private val noRedirects: OkHttpClient by lazy { client.newBuilder().followRedirects(false).followSslRedirects(false).build() }

    /** The picture behind [source], or null when it can't be read. Throws only for cancellation. */
    suspend fun resolve(source: ImageLinks.Source): ImageLinks.Picture? = when (source) {
        is ImageLinks.Source.Direct -> ImageLinks.Picture(source.imageUrl, null)
        is ImageLinks.Source.ImgbbPage -> cachedOr(source.id) { fetch(source) }
        is ImageLinks.Source.PinterestPin -> cachedOr("pin:" + source.id) { pin(source) }
        is ImageLinks.Source.PinterestShort -> cachedOr("pin.it:" + source.code) { follow(source)?.let { pin(it) } }
    }

    private suspend fun cachedOr(key: String, load: suspend () -> ImageLinks.Picture?): ImageLinks.Picture? =
        synchronized(cache) { cache[key] } ?: load()?.also { picture -> synchronized(cache) { cache[key] = picture } }

    private suspend fun fetch(page: ImageLinks.Source.ImgbbPage): ImageLinks.Picture? = withContext(Dispatchers.IO) {
        read(page.pageUrl, "text/html", ImageLinks.MAX_PAGE_BYTES, whole = false)?.let(ImageLinks::fromPage)
            ?: read(page.oembedUrl, "application/json", ImageLinks.MAX_OEMBED_BYTES, whole = true)?.let(ImageLinks::fromOembed)
    }

    /** A pin's picture (v0.27): the original when Pinterest has it under a name a HEAD request finds, else the 736 px copy. */
    private suspend fun pin(pin: ImageLinks.Source.PinterestPin): ImageLinks.Picture? = withContext(Dispatchers.IO) {
        val sizes = read(pin.oembedUrl, "application/json", ImageLinks.MAX_OEMBED_BYTES, whole = true)
            ?.let(ImageLinks::fromPinterestOembed)
            ?: return@withContext null
        ImageLinks.Picture(sizes.originals.firstOrNull(::exists) ?: sizes.large, sizes.small)
    }

    /**
     * The pin a pin.it link leads to (v0.27): its redirects (pin.it, then Pinterest's link shortener) followed one at a
     * time while they stay on Pinterest, until one names a pin. Null when none does within [MAX_HOPS].
     */
    private suspend fun follow(short: ImageLinks.Source.PinterestShort): ImageLinks.Source.PinterestPin? = withContext(Dispatchers.IO) {
        var url = short.shortUrl
        repeat(MAX_HOPS) {
            val location = try {
                noRedirects.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (response.isRedirect) response.header("Location") else null
                }
            } catch (e: Exception) {
                NetLog.event("images", "a pin.it link wasn't followed: ${e.javaClass.simpleName}")
                null
            } ?: return@withContext null
            val next = try {
                URI(url).resolve(location.trim()).toString()
            } catch (e: Exception) {
                return@withContext null
            }
            (ImageLinks.classify(next) as? ImageLinks.Source.PinterestPin)?.let { return@withContext it }
            if (!ImageLinks.isPinterestAddress(next)) return@withContext null
            url = next
        }
        null
    }

    /** Whether there's a file at [url]: a HEAD request, so nothing is downloaded. */
    private fun exists(url: String): Boolean = try {
        client.newCall(Request.Builder().url(url).head().build()).execute().use { it.isSuccessful }
    } catch (e: Exception) {
        false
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
        NetLog.event("images", "a picture link's page wasn't read: ${e.javaClass.simpleName}")
        null
    }

    private companion object {
        const val CACHE_SIZE = 50

        /** pin.it answers 308 to Pinterest's link shortener, which answers 302 to the pin (Dec 2026); a few more may come. */
        const val MAX_HOPS = 4
    }
}
