package io.github.eyalshimshi.betterstips.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI
import java.net.URLEncoder

/**
 * YouTube and Spotify links (v0.27): a card with the video's or the song's picture and title, in chat bubbles, under
 * links attached to questions and answers, and right below a link's line in a text (D-207). The card's words come from
 * each site's oEmbed answer, a few hundred bytes of JSON read without cookies once the card is on screen; a tap opens
 * the link in the site's app when the phone has it. Pure.
 */
object MediaLinks {
    enum class Provider(val label: String) { YouTube("YouTube"), Spotify("Spotify") }

    /** What a Spotify link leads to, by its address's first part. */
    enum class SpotifyKind(val path: String) {
        Track("track"),
        Album("album"),
        Playlist("playlist"),
        Episode("episode"),
        Show("show"),
        Artist("artist"),
    }

    sealed interface Media {
        /** The link as written: what a tap opens. */
        val link: String
        val provider: Provider

        /** The plain form of the link, which the oEmbed answer is asked about. */
        val canonical: String
        val oembedUrl: String

        /** A YouTube video, or a Short ([short]); [id] is its 11-letter id. */
        data class YouTube(val id: String, override val link: String, val short: Boolean = false) : Media {
            override val provider get() = Provider.YouTube
            override val canonical get() = "https://www.youtube.com/watch?v=$id"
            override val oembedUrl get() = "https://www.youtube.com/oembed?format=json&url=" + URLEncoder.encode(canonical, "UTF-8")

            /** YouTube's picture for the video, the one its oEmbed answer names, known without asking. */
            val thumbnailUrl get() = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
        }

        data class Spotify(val kind: SpotifyKind, val id: String, override val link: String) : Media {
            override val provider get() = Provider.Spotify
            override val canonical get() = "https://open.spotify.com/${kind.path}/$id"
            override val oembedUrl get() = "https://open.spotify.com/oembed?url=" + URLEncoder.encode(canonical, "UTF-8")
        }
    }

    /** What the card shows: the [title], who made it when the site says ([author], YouTube's channel), and its picture. */
    data class Card(val title: String, val author: String?, val thumbnailUrl: String?)

    /** The most of an oEmbed answer worth reading: YouTube's and Spotify's are under 1 KB. */
    const val MAX_OEMBED_BYTES = 16 * 1024

    private const val MAX_LINK = 2048
    private const val MAX_TITLE = 300
    private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{11}")
    private val SPOTIFY_ID = Regex("[A-Za-z0-9]{22}")
    private val YOUTUBE_HOSTS = setOf(
        "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtube-nocookie.com", "www.youtube-nocookie.com",
    )
    private val SHORT_HOSTS = setOf("youtu.be", "www.youtu.be")

    /** YouTube's addresses that name a video in their second part ("/shorts/<id>"). */
    private val VIDEO_PATHS = setOf("shorts", "live", "embed", "v")

    private val json = Json { ignoreUnknownKeys = true }

    /** What [link] is, when it's a YouTube video or a Spotify song, album, playlist, podcast or artist; null otherwise. */
    fun classify(link: String?): Media? {
        val trimmed = link?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > MAX_LINK) return null
        val uri = webUri(trimmed) ?: return null
        val host = uri.host.lowercase().removeSuffix(".")
        val parts = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        return when (host) {
            in SHORT_HOSTS -> parts.singleOrNull()?.takeIf(YOUTUBE_ID::matches)?.let { Media.YouTube(it, trimmed) }
            in YOUTUBE_HOSTS -> when {
                parts == listOf("watch") -> query(uri, "v")?.takeIf(YOUTUBE_ID::matches)?.let { Media.YouTube(it, trimmed) }
                parts.size == 2 && parts[0] in VIDEO_PATHS ->
                    parts[1].takeIf(YOUTUBE_ID::matches)?.let { Media.YouTube(it, trimmed, short = parts[0] == "shorts") }
                else -> null
            }
            "open.spotify.com" -> {
                // An address in another language starts with it ("/intl-he/track/…").
                val path = if (parts.firstOrNull()?.startsWith("intl-") == true) parts.drop(1) else parts
                val kind = SpotifyKind.entries.firstOrNull { it.path == path.firstOrNull() }
                if (kind != null && path.size == 2 && SPOTIFY_ID.matches(path[1])) Media.Spotify(kind, path[1], trimmed) else null
            }
            else -> null
        }
    }

    /** The first YouTube or Spotify link in [text], for its card; null when there's none. */
    fun first(text: String): Media? = Links.find(text).firstNotNullOfOrNull { classify(text.substring(it)) }

    /** The most cards one text shows (v0.27), as with voice notes: a list of links shouldn't turn into a wall of cards. */
    const val MAX_PER_TEXT = 3

    /**
     * The YouTube and Spotify links in [text] with where they are (v0.27): each video or song once, at its first link
     * (a Short and its watch address are one), at most [MAX_PER_TEXT]. [LinkEmbeds.pieces] puts each one's card right
     * below the line with its link.
     */
    fun linked(text: String): List<Pair<IntRange, Media>> =
        Links.find(text).mapNotNull { range -> classify(text.substring(range))?.let { range to it } }
            .distinctBy { it.second.canonical }
            .take(MAX_PER_TEXT)

    /**
     * The card in [media]'s oEmbed answer: its title, author and picture. The picture is taken only from the site's own
     * picture servers, over https; a YouTube video has its known one anyway. Null without a title.
     */
    fun fromOembed(media: Media, text: String): Card? {
        if (text.length > MAX_OEMBED_BYTES) return null
        val root = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (e: IllegalArgumentException) {
            // SerializationException is one.
            null
        } ?: return null
        val title = root.string("title")?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_TITLE) ?: return null
        val author = root.string("author_name")?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_TITLE)
        val thumbnail = root.string("thumbnail_url")?.trim()?.takeIf { isPicture(media, it) }
        return Card(title, author, thumbnail ?: (media as? Media.YouTube)?.thumbnailUrl)
    }

    /** An https picture on [media]'s site's own picture servers. */
    fun isPicture(media: Media, url: String): Boolean {
        val uri = webUri(url) ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host.lowercase()
        return when (media) {
            is Media.YouTube -> host == "i.ytimg.com" || host == "img.youtube.com"
            is Media.Spotify -> host == "i.scdn.co" || host == "mosaic.scdn.co" || host.endsWith(".spotifycdn.com")
        }
    }

    private fun query(uri: URI, name: String): String? = uri.rawQuery?.split('&')?.firstNotNullOfOrNull { pair ->
        val parts = pair.split('=', limit = 2)
        if (parts.size == 2 && parts[0] == name) parts[1] else null
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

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
