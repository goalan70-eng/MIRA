package com.aislebyte.mira.sharing

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BadParcelableException
import android.os.Process
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.ViewModel
import java.util.Locale

internal enum class SharedKind { PHOTO, DOCUMENT }
internal data class SharedFile(val uri: Uri, val kind: SharedKind)
internal class SharedMediaOffer(val file: SharedFile?, val text: String? = null, val invalidText: Boolean = false)

internal class SharedMediaInbox : ViewModel() {
    var offer by mutableStateOf<SharedMediaOffer?>(null)
        private set

    fun receive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        val plainText = readSharedParagraph(intent) { uri ->
            uri.scheme == "content" && try {
                context.contentResolver.getType(uri)?.startsWith("image/", true) == true
            } catch (_: RuntimeException) { false }
        }
        if (plainText != null) {
            offer = if (PrivateRewrite.accepts(plainText)) SharedMediaOffer(null, text = plainText)
                else SharedMediaOffer(null, invalidText = true)
            return
        }
        offer = SharedMediaOffer(readSharedFile(intent) { uri ->
            context.checkUriPermission(
                uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION,
            ) == PackageManager.PERMISSION_GRANTED
        })
    }

    fun dismiss(expected: SharedMediaOffer) {
        if (offer === expected) offer = null
    }
}

internal fun readSharedParagraph(intent: Intent, isThumbnail: (Uri) -> Boolean = { false }): String? {
    if (intent.action != Intent.ACTION_SEND || !intent.type?.substringBefore(';')?.trim().equals("text/plain", true)) return null
    return try {
        val clip = intent.clipData
        if (clip != null && !(1..4).contains(clip.itemCount)) return null
        val items = if (clip == null) emptyList() else (0 until clip.itemCount).map { clip.getItemAt(it) }
        if (items.any { it.intent != null }) return null
        val stream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        val uris = (items.mapNotNull { it.uri } + listOfNotNull(stream)).distinct()
        if (uris.size > 1 || uris.any { !isThumbnail(it) }) return null
        val item = items.firstOrNull { it.text != null }
        val extra = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
        val text = extra ?: item?.text ?: return null
        if (text.length > PrivateRewrite.MAX_CHARS) return "" // Reject the whole input before copying it.
        if (items.any { it.text?.let { value -> !text.contentEquals(value) } == true }) return null
        text.toString()
    } catch (_: BadParcelableException) {
        null
    } catch (_: ClassCastException) {
        null
    }
}

internal fun readSharedFile(intent: Intent, canRead: (Uri) -> Boolean): SharedFile? {
    if (intent.action != Intent.ACTION_SEND || intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) return null
    val type = intent.type?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) ?: return null
    val kind = when {
        type == "application/pdf" || type == "text/plain" -> SharedKind.DOCUMENT
        type.startsWith("image/") && type.length > "image/".length -> SharedKind.PHOTO
        else -> return null
    }
    return try {
        val clip = intent.clipData
        if (clip != null && clip.itemCount != 1) return null
        val fromClip = clip?.getItemAt(0)?.uri
        val fromExtra = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        if (fromClip != null && fromExtra != null && fromClip != fromExtra) return null
        val uri = fromExtra ?: fromClip ?: return null
        if (uri.scheme != "content" || uri.encodedAuthority.isNullOrEmpty() ||
            uri.encodedAuthority?.contains('@') == true || !canRead(uri)
        ) return null
        SharedFile(uri, kind)
    } catch (_: BadParcelableException) {
        null
    } catch (_: ClassCastException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
