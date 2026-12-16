package io.github.eyalshimshi.betterstips.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import io.github.eyalshimshi.betterstips.R
import io.github.eyalshimshi.betterstips.util.GifLinks
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material.icons.outlined.Image
import androidx.compose.ui.text.style.TextOverflow
import io.github.eyalshimshi.betterstips.ui.theme.LocalAppSettings

/**
 * A GIF or sticker another Stips app posted (v0.27, D-216), where its line and link were: moving, as wide as a photo in
 * a post (a sticker smaller, without a frame), in its own shape once it loads. A tap opens it full screen, where ⋮ has
 * its link. One that can't load shows a broken picture; its link opens in the browser from the viewer.
 */
@Composable
fun GifPicture(gif: GifLinks.Gif, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val loader = LocalAppContainer.current.imageLoader
    var viewing by rememberSaveable(gif.src) { mutableStateOf(false) }
    val label = gif.label ?: stringResource(if (gif.sticker) R.string.gif_sticker else R.string.gif_label)
    if (viewing) {
        ImageViewerDialog(
            fullUrl = gif.full,
            previewUrl = gif.src,
            caption = gif.label,
            onDismiss = { viewing = false },
            onOpenInBrowser = { openInBrowser(context, gif.link) },
            link = gif.link,
        )
    }
    // With pictures off (Settings → Look), nothing loads until it's tapped.
    if (!LocalAppSettings.current.showImages) {
        AssistChip(
            onClick = { viewing = true },
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
            modifier = modifier,
        )
        return
    }
    val request = remember(gif.src) { ImageRequest.Builder(context).data(gif.src).build() }
    val painter = rememberAsyncImagePainter(request, imageLoader = loader)
    val state = painter.state
    val size = painter.intrinsicSize
    val ratio = if (size.isSpecified && size.width > 0f && size.height > 0f) (size.width / size.height).coerceIn(MIN_RATIO, MAX_RATIO) else 1f
    val shape = RoundedCornerShape(if (gif.sticker) 8.dp else 16.dp)
    Box(
        modifier
            .padding(vertical = 2.dp)
            // A width of its own: chat bubbles size themselves by what's in them.
            .width(if (gif.sticker) STICKER_WIDTH else GIF_WIDTH)
            .aspectRatio(ratio)
            .clip(shape)
            .background(if (gif.sticker || state is AsyncImagePainter.State.Success) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(role = Role.Image, onClickLabel = stringResource(R.string.gif_open)) { viewing = true }
            .semantics { contentDescription = label },
    ) {
        Image(painter, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.matchParentSize())
        if (state is AsyncImagePainter.State.Error) {
            Icon(
                Icons.Outlined.BrokenImage,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(32.dp),
            )
        }
    }
}

private val GIF_WIDTH = 240.dp
private val STICKER_WIDTH = 120.dp
private const val MIN_RATIO = 0.4f
private const val MAX_RATIO = 2.5f
