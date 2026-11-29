package com.aislebyte.mira.documents

import android.app.Service
import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import android.system.OsConstants
import androidx.annotation.RequiresApi
import java.io.EOFException
import java.util.concurrent.atomic.AtomicBoolean

internal enum class DocumentIssue {
    UNAVAILABLE,
    LOCAL_FILES_ONLY,
    INVALID_FILE,
    UNSUPPORTED_TEXT,
    UNSUPPORTED_PDF_VERSION,
    ENCRYPTED_PDF,
    NO_TEXT,
    FILE_LIMIT,
    PAGE_LIMIT,
    TEXT_LIMIT,
    TIMED_OUT,
    OCR_UNAVAILABLE,
}

internal sealed interface DocumentExtraction {
    class Content(
        val pdf: Boolean,
        val sources: List<String>,
        val ocrPages: List<Int> = emptyList(),
        val unreadOcrPages: List<Int> = emptyList(),
        /** The PDF holds images and some digital-text page was accepted without recognizing them. */
        val uncheckedImages: Boolean = false,
    ) : DocumentExtraction
    class Failure(val issue: DocumentIssue) : DocumentExtraction
}

internal const val DOCUMENT_PROCESS_REQUEST = "com.aislebyte.mira.documents.extract"
internal const val DOCUMENT_PROCESS_RESPONSE = "com.aislebyte.mira.documents.extracted"
internal const val DOCUMENT_EXTRACT_TRANSACTION = IBinder.FIRST_CALL_TRANSACTION
internal const val DOCUMENT_MAX_RESPONSE_BYTES = 2 * MAX_EXTRACTED_CHARS + 2048
internal const val DOCUMENT_RESPONSE_SUCCESS = 0

/** One request per isolated instance, with a read-only input descriptor and no URI or provider access. */
class SecureDocumentService : Service() {
    private val accepted = AtomicBoolean()
    private val watchdog = Handler(Looper.getMainLooper())
    private val terminate = Runnable { Process.killProcess(Process.myPid()) }

    override fun onCreate() {
        super.onCreate()
        if (Process.isIsolated()) watchdog.postDelayed(terminate, DOCUMENT_TIMEOUT_MS)
    }

    override fun onBind(intent: Intent?): IBinder? = binder.takeIf { Process.isIsolated() }

    override fun onUnbind(intent: Intent?): Boolean {
        if (Process.isIsolated()) terminate.run()
        return false
    }

    override fun onDestroy() {
        watchdog.removeCallbacks(terminate)
        if (Process.isIsolated()) terminate.run()
        super.onDestroy()
    }

    private val binder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != DOCUMENT_EXTRACT_TRANSACTION) return super.onTransact(code, data, reply, flags)
            data.enforceInterface(DOCUMENT_PROCESS_REQUEST)
            if (!accepted.compareAndSet(false, true)) return false
            val resultReceiver = data.readStrongBinder() ?: return false
            val descriptor = data.readTypedObject(ParcelFileDescriptor.CREATOR) ?: return false
            val extraction = try {
                descriptor.use {
                    if (data.dataAvail() == 0) extractDocument(it) { page -> page.ocrVia(resultReceiver) }
                    else DocumentExtraction.Failure(DocumentIssue.INVALID_FILE)
                }
            } catch (_: Exception) {
                DocumentExtraction.Failure(DocumentIssue.INVALID_FILE)
            }
            sendExtraction(resultReceiver, extraction)
            return true
        }
    }

    private fun sendExtraction(receiver: IBinder, extraction: DocumentExtraction) {
        val response = Parcel.obtain()
        try {
            response.writeInterfaceToken(DOCUMENT_PROCESS_RESPONSE)
            when (extraction) {
                is DocumentExtraction.Failure -> response.writeInt(extraction.issue.ordinal + 1)
                is DocumentExtraction.Content -> {
                    response.writeInt(DOCUMENT_RESPONSE_SUCCESS)
                    response.writeInt(if (extraction.pdf) 1 else 0)
                    response.writeStringList(extraction.sources)
                    response.writeIntArray(extraction.ocrPages.toIntArray())
                    response.writeIntArray(extraction.unreadOcrPages.toIntArray())
                    response.writeInt(if (extraction.uncheckedImages) 1 else 0)
                }
            }
            receiver.transact(DOCUMENT_EXTRACT_TRANSACTION, response, null, IBinder.FLAG_ONEWAY)
        } catch (_: Exception) {
            // The review UI may already have been dismissed.
        } finally {
            response.recycle()
        }
    }
}

private fun extractDocument(
    input: ParcelFileDescriptor,
    recognizePage: (PdfRenderer.Page) -> String?,
): DocumentExtraction {
    val fd = input.fileDescriptor
    val stat = Os.fstat(fd)
    val mode = Os.fcntlInt(fd, OsConstants.F_GETFL, 0) and OsConstants.O_ACCMODE
    if (mode != OsConstants.O_RDONLY || !OsConstants.S_ISREG(stat.st_mode)) {
        return DocumentExtraction.Failure(DocumentIssue.LOCAL_FILES_ONLY)
    }
    if (stat.st_size > MAX_DOCUMENT_BYTES) return DocumentExtraction.Failure(DocumentIssue.FILE_LIMIT)
    if (stat.st_size <= 0L) return DocumentExtraction.Failure(DocumentIssue.NO_TEXT)
    val header = ByteArray(minOf(stat.st_size, PDF_HEADER.size.toLong()).toInt())
    val pdf = try {
        readDocumentBytes(input, header)
        header.contentEquals(PDF_HEADER)
    } finally {
        header.fill(0)
    }
    if (pdf && Build.VERSION.SDK_INT < 35) {
        return DocumentExtraction.Failure(DocumentIssue.UNSUPPORTED_PDF_VERSION)
    }
    if (!pdf && stat.st_size > MAX_PLAIN_BYTES) return DocumentExtraction.Failure(DocumentIssue.FILE_LIMIT)
    val bytes = ByteArray(stat.st_size.toInt())
    return try {
        readDocumentBytes(input, bytes)
        if (Os.fstat(fd).st_size != stat.st_size) {
            DocumentExtraction.Failure(DocumentIssue.INVALID_FILE)
        } else if (pdf && Build.VERSION.SDK_INT >= 35) {
            if (hasPdfEncryptionMarker(bytes)) DocumentExtraction.Failure(DocumentIssue.ENCRYPTED_PDF)
            else extractPdf(bytes, recognizePage)
        } else {
            val text = decodePlainDocument(bytes)
                ?: return DocumentExtraction.Failure(DocumentIssue.UNSUPPORTED_TEXT)
            when {
                text.isBlank() -> DocumentExtraction.Failure(DocumentIssue.NO_TEXT)
                text.length > MAX_EXTRACTED_CHARS -> DocumentExtraction.Failure(DocumentIssue.TEXT_LIMIT)
                else -> DocumentExtraction.Content(pdf = false, sources = listOf(text))
            }
        }
    } finally {
        bytes.fill(0)
    }
}

private val PDF_HEADER = "%PDF-".encodeToByteArray()
private const val PDF_ENCRYPT_NAME = "Encrypt"

private fun readDocumentBytes(input: ParcelFileDescriptor, bytes: ByteArray) {
    var offset = 0
    while (offset < bytes.size) {
        val count = Os.pread(input.fileDescriptor, bytes, offset, bytes.size - offset, offset.toLong())
        if (count <= 0) throw EOFException()
        offset += count
    }
}

/** Inspect dictionary names, skipping comments, literal strings and stream bodies. */
internal fun hasPdfEncryptionMarker(bytes: ByteArray): Boolean {
    fun charAt(i: Int) = bytes.getOrNull(i)?.toInt()?.toChar()
    fun delimiter(ch: Char?) = ch == null || ch in "\u0000\t\n\u000c\r ()<>[]{}/%"
    fun tokenAt(i: Int, token: String): Boolean =
        delimiter(charAt(i - 1)) && token.indices.all { charAt(i + it) == token[it] } &&
            delimiter(charAt(i + token.length))

    var i = 0
    var dictionaries = 0
    while (i < bytes.size) {
        when (charAt(i++)) {
            '%' -> while (i < bytes.size && charAt(i) != '\r' && charAt(i) != '\n') i++
            '(' -> {
                var depth = 1
                while (i < bytes.size && depth > 0) {
                    when (charAt(i++)) {
                        '\\' -> i++
                        '(' -> depth++
                        ')' -> depth--
                    }
                }
            }
            '<' -> if (charAt(i) == '<') {
                i++
                dictionaries++
            } else {
                while (i < bytes.size && charAt(i) != '>') i++
                if (i < bytes.size) i++
            }
            '>' -> if (charAt(i) == '>') {
                i++
                dictionaries = (dictionaries - 1).coerceAtLeast(0)
            }
            's' -> if (tokenAt(i - 1, "stream") && charAt(i - 2) != '/') {
                i += "stream".length - 1
                while (i < bytes.size && !(bytes[i] == 'e'.code.toByte() && tokenAt(i, "endstream"))) i++
                if (i < bytes.size) i += "endstream".length
            }
            '/' -> if (dictionaries > 0) {
                var matched = 0
                while (matched < PDF_ENCRYPT_NAME.length && i < bytes.size) {
                    val actual = if (charAt(i) == '#') {
                        val high = charAt(i + 1)?.digitToIntOrNull(16) ?: break
                        val low = charAt(i + 2)?.digitToIntOrNull(16) ?: break
                        i += 3
                        (high * 16 + low).toChar()
                    } else {
                        if (delimiter(charAt(i))) break
                        charAt(i++)
                    }
                    if (actual != PDF_ENCRYPT_NAME[matched]) break
                    matched++
                }
                if (matched == PDF_ENCRYPT_NAME.length && delimiter(charAt(i))) return true
            }
        }
    }
    return false
}

private const val PDF_WHITESPACE = "\u0000\t\n\u000c\r "

/**
 * [PdfRenderer.Page.getImageContents] omits images without alternative text, so look for image
 * objects directly. They are streams, which PDF never packs into compressed object streams.
 * Bytes are compared in place so no second copy of the private document is created.
 */
internal fun hasPdfImageObject(bytes: ByteArray): Boolean {
    fun charAt(i: Int) = bytes.getOrNull(i)?.toInt()?.toChar()
    fun tokenAt(i: Int, token: String) = token.indices.all { charAt(i + it) == token[it] }
    for (start in bytes.indices) {
        if (!tokenAt(start, "/Subtype")) continue
        var next = start + "/Subtype".length
        while (charAt(next)?.let { it in PDF_WHITESPACE } == true) next++
        if (tokenAt(next, "/Image") && charAt(next + "/Image".length)?.isLetter() != true) return true
    }
    return false
}

private val PAGE_NUMBER = Regex("""(?i)\s*[-–—]?\s*(?:page\s*)?\d+(?:\s*(?:/|of)\s*\d+)?(?:\s*쪽)?\s*[-–—]?\s*""")

@RequiresApi(35)
private fun extractPdf(
    bytes: ByteArray,
    recognizePage: (PdfRenderer.Page) -> String?,
): DocumentExtraction {
    // Snapshot the bounded input in anonymous RAM so PdfRenderer sees a fixed, seekable file.
    val memory = Os.memfd_create("mira-document", OsConstants.MFD_CLOEXEC)
    try {
        val documentHasImages = hasPdfImageObject(bytes)
        var offset = 0
        while (offset < bytes.size) {
            val count = Os.pwrite(memory, bytes, offset, bytes.size - offset, offset.toLong())
            if (count <= 0) return DocumentExtraction.Failure(DocumentIssue.INVALID_FILE)
            offset += count
        }
        bytes.fill(0)
        val rendererInput = ParcelFileDescriptor.dup(memory)
        val renderer = try {
            PdfRenderer(rendererInput)
        } catch (_: SecurityException) {
            rendererInput.close()
            return DocumentExtraction.Failure(DocumentIssue.ENCRYPTED_PDF)
        } catch (failure: Exception) {
            rendererInput.close()
            throw failure
        }
        return renderer.use {
            val count = it.pageCount
            if (count > MAX_PDF_PAGES) return DocumentExtraction.Failure(DocumentIssue.PAGE_LIMIT)
            var remaining = MAX_EXTRACTED_CHARS
            val pages = ArrayList<String>(count)
            val ocrPages = mutableListOf<Int>()
            val unreadOcrPages = mutableListOf<Int>()
            var ocrAttempts = 0
            var uncheckedImages = false
            for (index in 0 until count) {
                val text = it.openPage(index).use { page ->
                    val embedded = buildString {
                        for (block in page.textContents) {
                            val segment = block.text
                            val separator = if (isNotEmpty()) 1 else 0
                            if (segment.length + separator > remaining - length) {
                                return DocumentExtraction.Failure(DocumentIssue.TEXT_LIMIT)
                            }
                            if (separator == 1) append('\n')
                            append(segment)
                        }
                    }
                    val hasDigitalBody = embedded.isNotBlank() && !PAGE_NUMBER.matches(embedded)
                    if (hasDigitalBody && page.imageContents.isEmpty()) {
                        // Which page holds an untagged image is unknown, so report it for the document.
                        if (documentHasImages) uncheckedImages = true
                        return@use embedded
                    }
                    val allowOcr = if (hasDigitalBody) ocrAttempts < MAX_OCR_PAGES / 2 else ocrAttempts < MAX_OCR_PAGES
                    val recognized = if (allowOcr) {
                        ocrAttempts++
                        try {
                            recognizePage(page)
                        } catch (_: Exception) {
                            null
                        }
                    } else {
                        null
                    }
                    val originalLines = embedded.lineSequence().map(String::trim).toSet()
                    val extra = recognized.orEmpty().lineSequence().map(String::trim)
                        .filter { it.isNotEmpty() && it !in originalLines }.joinToString("\n")
                    // Every page here has content only OCR can read, so a skipped or failed attempt is
                    // reported even when the page also has digital text.
                    if (recognized == null) unreadOcrPages += index + 1
                    else if (extra.isNotEmpty()) ocrPages += index + 1
                    when {
                        extra.isEmpty() -> embedded
                        embedded.isBlank() -> extra
                        else -> "$embedded\n$extra"
                    }
                }
                if (text.length > remaining) return DocumentExtraction.Failure(DocumentIssue.TEXT_LIMIT)
                remaining -= text.length
                pages.add(text)
            }
            if (pages.all(String::isBlank)) {
                DocumentExtraction.Failure(
                    if (unreadOcrPages.isEmpty()) DocumentIssue.NO_TEXT else DocumentIssue.OCR_UNAVAILABLE,
                )
            } else {
                DocumentExtraction.Content(pdf = true, pages, ocrPages, unreadOcrPages, uncheckedImages)
            }
        }
    } finally {
        Os.close(memory)
    }
}