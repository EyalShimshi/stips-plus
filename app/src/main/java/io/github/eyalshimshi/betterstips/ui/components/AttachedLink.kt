package io.github.eyalshimshi.betterstips.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.eyalshimshi.betterstips.util.Links
import io.github.eyalshimshi.betterstips.util.MediaLinks
import io.github.eyalshimshi.betterstips.util.Vocaroo

/**
 * A link attached to a question or an answer, always shown as the link (v0.26, the owner's ask). A tap opens it as
 * every link in the app does (AppRoot's link handler): a picture in the app's viewer (#15), a Stips link in the app, a
 * Vocaroo recording in its voice-note row, which sits right below the link, a YouTube or Spotify link in its app, with
 * its card below the link (v0.27), anything else in the browser. A title written for it shows with the link's real site
 * after it, so it can't pass for another site (#14).
 */
@Composable
fun AttachedLink(url: String, title: String?, style: TextStyle, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    val recording = remember(url) { Vocaroo.recording(url) }
    val media = remember(url) { MediaLinks.classify(url) }
    val host = remember(url) { Links.host(url) }
    Column(modifier) {
        Row(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { uriHandler.openUri(url) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                title ?: host,
                style = style,
                color = MaterialTheme.colorScheme.primary,
                textDecoration = TextDecoration.Underline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (title != null && !title.equals(host, ignoreCase = true)) {
                Spacer(Modifier.width(6.dp))
                Text(host, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        if (recording != null) VoiceNoteRow(recording)
        if (media != null) MediaLinkCard(media, Modifier.padding(top = 2.dp, bottom = 4.dp))
    }
}
