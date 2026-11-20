package com.aislebyte.mira

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.mira.sharing.SharedKind
import com.aislebyte.mira.sharing.readSharedFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharedMediaIntakeTest {
    private val uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload%2Freport.pdf")

    @Test fun readsASingleGrantedPdfOrImageFromEitherStandardShareField() {
        val pdf = incoming("application/pdf")
        assertEquals(SharedKind.DOCUMENT, readSharedFile(pdf) { it == uri }?.kind)
        val image = incoming("image/png").apply {
            removeExtra(Intent.EXTRA_STREAM)
            clipData = ClipData.newRawUri("image", uri)
        }
        assertEquals(uri, readSharedFile(image) { true }?.uri)
        assertEquals(SharedKind.PHOTO, readSharedFile(image) { true }?.kind)
    }

    @Test fun refusesAttachmentsWithoutGrantAmbiguousUrisAndUnsupportedContent() {
        assertNull(readSharedFile(incoming("application/pdf")) { false })
        assertNull(readSharedFile(incoming("application/pdf").apply { flags = 0 }) { true })
        assertNull(readSharedFile(incoming("application/pdf").apply { action = Intent.ACTION_SEND_MULTIPLE }) { true })
        assertNull(readSharedFile(incoming("text/html")) { true })
        assertNull(readSharedFile(incoming("image/png").apply { putExtra(Intent.EXTRA_STREAM, Uri.parse("file:///data/local/secret.png")) }) { true })
        assertNull(readSharedFile(incoming("application/pdf").apply {
            clipData = ClipData.newRawUri("different", Uri.parse("content://media/external/images/media/42"))
        }) { true })
    }

    private fun incoming(mime: String) = Intent(Intent.ACTION_SEND).setType(mime)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
