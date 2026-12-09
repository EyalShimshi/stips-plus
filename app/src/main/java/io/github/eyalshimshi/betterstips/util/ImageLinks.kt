package io.github.eyalshimshi.betterstips.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI
import java.net.URLEncoder

/**
 * Picture links Stips+ can show itself (#15). Stips can't hold pictures, so people upload them to imgbb (ibb.co) and
 * attach the link; this knows imgbb's pages and the image files of imgbb, Imgur and Postimages, and since v0.27
 * Pinterest's pins, pin.it short links and picture files. Everything else stays a link for the browser. Pure.
 */
object ImageLinks {
    /** Where a picture link leads: straight to the file, or to a page that names it. */
    sealed interface Source {
        /** The link as written, for the browser. */
        val link: String

        data class Direct(override val link: String, val imageUrl: String) : Source

        data class ImgbbPage(override val link: String, val id: String) : Source {
            /** The page itself, whose `og:image` is the picture as it was uploaded (#54). */
            val pageUrl: String get() = "https://ibb.co/$id"

            /**
             * imgbb's oEmbed answer for the page: a few hundred bytes of JSON. Its `url` is imgbb's medium copy (295 px
             * wide for a 1440 px screenshot, measured), so it's only for when the page can't be read.
             */
            val oembedUrl: String get() = "https://ibb.co/$id/oembed.json"
        }

        /** A Pinterest pin (v0.27): Pinterest's oEmbed answer (about 550 bytes) names its picture; the pin's page isn't read. */
        data class PinterestPin(override val link: String, val id: String) : Source {
            val pinUrl: String get() = "https://www.pinterest.com/pin/$id/"
            val oembedUrl: String get() = "https://www.pinterest.com/oembed.json?url=" + URLEncoder.encode(pinUrl, "UTF-8")
        }

        /** A pin.it short link (v0.27): its redirects lead to the pin, and are followed without reading the pages. */
        data class PinterestShort(override val link: String, val code: String) : Source {
            val shortUrl: String get() = "https://pin.it/$code"
        }
    }

    /** A picture's file and, when known, a small version that can show first. */
    data class Picture(val imageUrl: String, val thumbnailUrl: String?)

    /**
     * A pin's picture in Pinterest's sizes (v0.27), from the 236 px one its oEmbed answer names: the same path under
     * "736x" is a large JPEG, and under "originals" the picture as it was uploaded.
     */
    data class PinSizes(val small: String, val large: String, val original: String) {
        /** Where the original may be: Pinterest keeps it as its own type, which the 236 px copy's name doesn't say. */
        val originals: List<String> get() = listOf(original, original.substringBeforeLast('.') + ".png").distinct()
    }

    /** The most of imgbb's oEmbed answer worth reading (it is under 1 KB). */
    const val MAX_OEMBED_BYTES = 16 * 1024

    /** The most of an imgbb page read: its head names the picture within the first 3 KB of about 22 (Dec 2026). */
    const val MAX_PAGE_BYTES = 64 * 1024

    private const val MAX_LINK = 2048
    private const val PIN_IMAGES = "i.pinimg.com"
    private val DIRECT_HOSTS = setOf("i.ibb.co", "i.imgur.com", "i.postimg.cc", PIN_IMAGES)
    private val PAGE_HOSTS = setOf("ibb.co", "www.ibb.co")
    private val EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
    private val PAGE_ID = Regex("[A-Za-z0-9]{4,16}")
    private val PIN_ID = Regex("[A-Za-z0-9_-]{5,40}")
    private val PIN_CODE = Regex("[A-Za-z0-9]{4,16}")

    /** Pinterest's sites: pinterest.com with its countries' subdomains (il.pinterest.com), and its countries' own. */
    private val PINTEREST_DOMAINS = setOf(
        "pinterest.com", "pinterest.co.uk", "pinterest.ca", "pinterest.de", "pinterest.fr", "pinterest.es", "pinterest.it",
        "pinterest.com.au", "pinterest.jp", "pinterest.co.kr", "pinterest.com.mx", "pinterest.ch", "pinterest.at",
        "pinterest.nz", "pinterest.ie", "pinterest.pt", "pinterest.cl", "pinterest.ph", "pinterest.se", "pinterest.dk",
        "pinterest.ru",
    )

    /** imgbb's own pages, which look like picture pages but aren't. */
    private val NOT_PICTURES = setOf(
        "about", "account", "album", "albums", "api", "contact", "explore", "followers", "following", "images",
        "liked", "login", "logout", "page", "pages", "plugin", "privacy", "search", "settings", "signup", "tos", "upload",
    )

    private val json = Json { ignoreUnknownKeys = true }

    /** What [link] is, when it is a picture Stips+ can show; null for every other link. */
    fun classify(link: String?): Source? {
        val trimmed = link?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > MAX_LINK) return null
        val uri = webUri(trimmed) ?: return null
        val host = uri.host.lowercase().removeSuffix(".")
        val path = uri.rawPath.orEmpty()
        return when (host) {
            in DIRECT_HOSTS -> if (isImagePath(path)) Source.Direct(trimmed, "https://$host$path") else null
            in PAGE_HOSTS -> {
                val id = path.trim('/').split('/').singleOrNull()
                if (id != null && PAGE_ID.matches(id) && id.lowercase() !in NOT_PICTURES) Source.ImgbbPage(trimmed, id) else null
            }
            "pin.it" -> path.trim('/').split('/').singleOrNull()?.takeIf(PIN_CODE::matches)?.let { Source.PinterestShort(trimmed, it) }
            else -> if (isPinterestHost(host)) pinId(path)?.let { Source.PinterestPin(trimmed, it) } else null
        }
    }

    fun isImageLink(link: String?): Boolean = classify(link) != null

    /** An https address on Pinterest's own sites, the only ones a pin.it link's redirects are followed to (v0.27). */
    fun isPinterestAddress(url: String): Boolean {
        val uri = webUri(url.trim()) ?: return false
        val host = uri.host.lowercase().removeSuffix(".")
        return uri.scheme.equals("https", ignoreCase = true) && (host == "pin.it" || isPinterestHost(host))
    }

    /** pinterest.com, a country's own Pinterest, or one subdomain of either (www, il, api…). */
    private fun isPinterestHost(host: String): Boolean = host in PINTEREST_DOMAINS || host.substringAfter('.') in PINTEREST_DOMAINS

    /** The pin's id in a pin's address: "/pin/<id>/", also "/pin/<words>--<id>/" and "/pin/<id>/sent/". */
    private fun pinId(path: String): String? {
        val parts = path.split('/').filter { it.isNotEmpty() }
        if (parts.size < 2 || parts[0] != "pin") return null
        return parts[1].substringAfterLast("--").takeIf(PIN_ID::matches)
    }

    /** A pin's picture sizes from Pinterest's oEmbed answer (v0.27): only from an https image file on i.pinimg.com. */
    fun fromPinterestOembed(text: String): PinSizes? {
        if (text.length > MAX_OEMBED_BYTES) return null
        val root = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (e: IllegalArgumentException) {
            null
        } ?: return null
        val uri = root.string("thumbnail_url")?.trim()?.let(::webUri) ?: return null
        val path = uri.rawPath.orEmpty()
        if (!uri.scheme.equals("https", ignoreCase = true) || !uri.host.equals(PIN_IMAGES, ignoreCase = true) || !isImagePath(path)) return null
        val parts = path.split('/').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val rest = parts.drop(1).joinToString("/")
        return PinSizes(small = "https://$PIN_IMAGES/${parts.joinToString("/")}", large = "https://$PIN_IMAGES/736x/$rest", original = "https://$PIN_IMAGES/originals/$rest")
    }

    /** The picture in imgbb's oEmbed answer; only an https image file on i.ibb.co is taken from it. */
    fun fromOembed(text: String): Picture? {
        if (text.length > MAX_OEMBED_BYTES) return null
        val root = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (e: IllegalArgumentException) {
            // SerializationException is one.
            null
        } ?: return null
        val url = root.string("url")?.takeIf(::isImgbbFile) ?: return null
        return Picture(url, root.string("thumbnail_url")?.takeIf(::isImgbbFile))
    }

    private val ogImageTag = Regex("""<meta\s[^>]*property\s*=\s*["']og:image["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val imageSrcTag = Regex("""<link\s[^>]*rel\s*=\s*["']image_src["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val contentAttribute = Regex("""\bcontent\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val hrefAttribute = Regex("""\bhref\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    /**
     * The picture as it was uploaded, from an imgbb page (#54): its `og:image`, or else its `image_src` link, the same
     * file as its Download button. Only an https image file on i.ibb.co is taken.
     */
    fun fromPage(html: String): Picture? {
        val head = html.take(MAX_PAGE_BYTES)
        val found = ogImageTag.find(head)?.let { contentAttribute.find(it.value)?.groupValues?.get(1) }
            ?: imageSrcTag.find(head)?.let { hrefAttribute.find(it.value)?.groupValues?.get(1) }
        val url = found?.replace("&amp;", "&")?.trim()?.takeIf(::isImgbbFile) ?: return null
        return Picture(url, null)
    }

    /** An https image file on imgbb's image host. */
    fun isImgbbFile(url: String): Boolean {
        val uri = webUri(url.trim()) ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals("i.ibb.co", ignoreCase = true) &&
            isImagePath(uri.rawPath.orEmpty())
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun isImagePath(path: String): Boolean {
        val name = path.substringAfterLast('/')
        val extension = name.substringAfterLast('.', "").lowercase()
        return extension in EXTENSIONS && name.length > extension.length + 1
    }

    /** A web address with a plain host: no user name in it, no unusual port. */
    private fun webUri(link: String): URI? {
        val uri = try {
            URI(link)
        } catch (e: Exception) {
            return null
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return null
        if (uri.host.isNullOrEmpty() || uri.rawUserInfo != null) return null
        if (uri.port != -1 && uri.port != 80 && uri.port != 443) return null
        return uri
    }
}
