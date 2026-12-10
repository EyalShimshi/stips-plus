package io.github.eyalshimshi.betterstips.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.eyalshimshi.betterstips.R
import io.github.eyalshimshi.betterstips.data.MediaPreviews
import io.github.eyalshimshi.betterstips.ui.theme.LocalAppSettings
import io.github.eyalshimshi.betterstips.util.MediaLinks

/**
 * The card for a YouTube or Spotify link (v0.27): the video's or the song's picture and title, and the channel, from the
 * site's oEmbed answer, read as the card comes on screen. In chat bubbles, under attached links, and right below a
 * link's line in a text ([LinkEmbed]). A tap opens the link in the site's app (AppRoot's link handler). [content] is
 * the color of the words around it (a chat bubble's); [onLongClick] is the bubble's menu there.
 */
@Composable
fun MediaLinkCard(
    media: MediaLinks.Media,
    modifier: Modifier = Modifier,
    content: Color = MaterialTheme.colorScheme.onSurface,
    onLongClick: (() -> Unit)? = null,
) {
    val container = LocalAppContainer.current
    val uriHandler = LocalUriHandler.current
    val showImages = LocalAppSettings.current.showImages
    var preview by remember(media) { mutableStateOf(container.mediaPreviews.cached(media)) }
    LaunchedEffect(media) {
        if (preview == null) preview = container.mediaPreviews.load(media)
    }
    val card = (preview as? MediaPreviews.Preview.Found)?.card
    val youTube = media as? MediaLinks.Media.YouTube
    val picture = if (showImages) card?.thumbnailUrl ?: youTube?.thumbnailUrl else null
    val kind = mediaKind(media)
    val provider = media.provider.label
    val details = when {
        card == null -> provider
        youTube != null -> listOfNotNull(card.author, provider).joinToString(" · ")
        else -> "$kind · $provider"
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(content.copy(alpha = 0.07f))
            .combinedClickable(
                onClickLabel = stringResource(R.string.media_open, provider),
                onClick = { uriHandler.openUri(media.link) },
                onLongClick = onLongClick,
            )
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                // A video's picture in its own shape; a song's, an album's or a podcast's is square.
                .size(width = if (youTube != null) 80.dp else 45.dp, height = 45.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(content.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            if (picture != null) {
                AsyncImage(
                    model = picture,
                    contentDescription = null,
                    imageLoader = container.imageLoader,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (youTube != null) Icons.Filled.PlayArrow else Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                card?.title ?: kind,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                details,
                style = MaterialTheme.typography.labelMedium,
                color = content.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** "Video", "Song", "Podcast"…: what the link leads to, before its title is known and beside Spotify's. */
@Composable
private fun mediaKind(media: MediaLinks.Media): String = stringResource(
    when (media) {
        is MediaLinks.Media.YouTube -> if (media.short) R.string.media_youtube_short else R.string.media_youtube_video
        is MediaLinks.Media.Spotify -> when (media.kind) {
            MediaLinks.SpotifyKind.Track -> R.string.media_spotify_track
            MediaLinks.SpotifyKind.Album -> R.string.media_spotify_album
            MediaLinks.SpotifyKind.Playlist -> R.string.media_spotify_playlist
            MediaLinks.SpotifyKind.Episode -> R.string.media_spotify_episode
            MediaLinks.SpotifyKind.Show -> R.string.media_spotify_show
            MediaLinks.SpotifyKind.Artist -> R.string.media_spotify_artist
        }
    },
)
