package io.github.eyalshimshi.betterstips.ui.chats

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.eyalshimshi.betterstips.ui.components.ImageSharing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "Export chat" (v0.27): the chat as a text file ([io.github.eyalshimshi.betterstips.util.ChatExport]) in the folder
 * the FileProvider shares, sent with Android's share sheet as WhatsApp sends its exports.
 */
internal object ChatExportFile {
    /** Writes [text] as [fileName]; its address for another app, or null when it couldn't be written. */
    suspend fun write(context: Context, fileName: String, text: String): Uri? = withContext(Dispatchers.IO) {
        try {
            val file = File(ImageSharing.sharedDir(context), fileName)
            file.writeText(text, Charsets.UTF_8)
            FileProvider.getUriForFile(context, ImageSharing.authority(context), file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** Android's share sheet with the file; false when it couldn't open. */
    fun share(context: Context, uri: Uri, subject: String): Boolean = try {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, null))
        true
    } catch (e: RuntimeException) {
        false
    }
}
