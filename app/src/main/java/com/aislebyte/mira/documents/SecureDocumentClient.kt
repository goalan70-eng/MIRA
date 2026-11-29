package com.aislebyte.mira.documents

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Binder
import android.os.CancellationSignal
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.SharedMemory
import androidx.activity.result.contract.ActivityResultContract
import java.util.UUID
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal class ChooseLocalDocument : ActivityResultContract<Unit, Uri?>() {
    override fun createIntent(context: Context, input: Unit) = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        type = "*/*"
        addCategory(Intent.CATEGORY_OPENABLE)
        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/plain", "application/pdf"))
        putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}

internal sealed interface DocumentReviewResult {
    class Ready(val review: DocumentReview) : DocumentReviewResult
    class Failure(val issue: DocumentIssue) : DocumentReviewResult
}

private val LOCAL_DOCUMENT_PROVIDERS = mapOf(
    "com.android.externalstorage.documents" to setOf("com.android.externalstorage"),
    "com.android.providers.downloads.documents" to setOf("com.android.providers.downloads"),
    "com.android.providers.media.documents" to setOf(
        "com.android.providers.media", "com.android.providers.media.module", "com.google.android.providers.media.module",
    ),
)

private val documentOpener = ThreadPoolExecutor(
    0, 1, 10, TimeUnit.SECONDS, SynchronousQueue(),
)

internal suspend fun reviewLocalDocument(context: Context, uri: Uri, acceptedShare: Boolean = false): DocumentReviewResult =
    withTimeoutOrNull(DOCUMENT_TIMEOUT_MS) {
        val extraction = openLocalDocument(context, uri, acceptedShare)
        when (extraction) {
            is DocumentExtraction.Content -> withContext(Dispatchers.Default) {
                DocumentReviewResult.Ready(
                    buildDocumentReview(extraction.sources, extraction.pdf, extraction.ocrPages, extraction.unreadOcrPages,
                        extraction.uncheckedImages),
                )
            }
            is DocumentExtraction.Failure -> DocumentReviewResult.Failure(extraction.issue)
        }
    } ?: DocumentReviewResult.Failure(DocumentIssue.TIMED_OUT)

private suspend fun openLocalDocument(context: Context, uri: Uri, acceptedShare: Boolean): DocumentExtraction {
    val opened = acquireLocalDescriptor(context, uri, acceptedShare)
    return when (opened) {
        is LocalDescriptor.Ready -> opened.descriptor.use { readDocumentInIsolation(context, it) }
        is LocalDescriptor.Failure -> DocumentExtraction.Failure(opened.issue)
    }
}

private sealed interface LocalDescriptor {
    class Ready(val descriptor: ParcelFileDescriptor) : LocalDescriptor
    class Failure(val issue: DocumentIssue) : LocalDescriptor
}

private suspend fun acquireLocalDescriptor(context: Context, uri: Uri, acceptedShare: Boolean): LocalDescriptor =
    suspendCancellableCoroutine { continuation ->
        val cancellation = CancellationSignal()
        continuation.invokeOnCancellation { cancellation.cancel() }
        try {
            documentOpener.execute {
                if (!continuation.isActive) return@execute
                val result = try {
                    if (!isBuiltInDocument(context, uri) && !(acceptedShare && canReadSharedDocument(context, uri))) {
                        LocalDescriptor.Failure(DocumentIssue.LOCAL_FILES_ONLY)
                    } else {
                        val descriptor = context.contentResolver.openFileDescriptor(uri, "r", cancellation)
                        if (descriptor == null) LocalDescriptor.Failure(DocumentIssue.INVALID_FILE)
                        else LocalDescriptor.Ready(descriptor)
                    }
                } catch (_: Exception) {
                    LocalDescriptor.Failure(DocumentIssue.INVALID_FILE)
                }
                continuation.resume(result) { _, abandoned, _ ->
                    if (abandoned is LocalDescriptor.Ready) runCatching { abandoned.descriptor.close() }
                }
            }
        } catch (_: RejectedExecutionException) {
            continuation.resume(LocalDescriptor.Failure(DocumentIssue.UNAVAILABLE))
        }
    }

private fun canReadSharedDocument(context: Context, uri: Uri): Boolean {
    if (uri.scheme != "content" || uri.encodedAuthority.isNullOrEmpty() ||
        uri.encodedAuthority?.contains('@') == true) return false
    if (context.checkUriPermission(uri, android.os.Process.myPid(), android.os.Process.myUid(),
            Intent.FLAG_GRANT_READ_URI_PERMISSION) != android.content.pm.PackageManager.PERMISSION_GRANTED
    ) return false
    val type = context.contentResolver.getType(uri)?.substringBefore(';')?.trim()
    return type == null ||
        type.equals("application/pdf", true) ||
        type.equals("text/plain", true) ||
        type.equals("application/octet-stream", true)
}

private fun isBuiltInDocument(context: Context, uri: Uri): Boolean {
    if (uri.scheme != "content" || uri.pathSegments.size != 2 || uri.pathSegments.first() != "document") return false
    val authority = uri.encodedAuthority ?: return false
    val allowedPackages = LOCAL_DOCUMENT_PROVIDERS[authority] ?: return false
    val provider = context.packageManager.resolveContentProvider(authority, 0) ?: return false
    return provider.packageName in allowedPackages && provider.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
}

internal suspend fun readDocumentInIsolation(context: Context, input: ParcelFileDescriptor): DocumentExtraction =
    withContext(Dispatchers.Main.immediate) {
        var binding: ServiceConnection? = null
        try {
            suspendCancellableCoroutine { continuation ->
                val delivered = AtomicBoolean()
                fun deliver(extraction: DocumentExtraction) {
                    if (delivered.compareAndSet(false, true)) continuation.resume(extraction)
                }
                fun unavailable() = deliver(DocumentExtraction.Failure(DocumentIssue.UNAVAILABLE))
                val ocrScope = CoroutineScope(continuation.context)
                val receiver = object : Binder() {
                    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                        if (code == DOCUMENT_OCR_PAGE_TRANSACTION) {
                            if (!continuation.isActive || reply == null) return false
                            val result = readOcrPage(data, ocrScope)
                            reply.writeString(result)
                            return true
                        }
                        if (code != DOCUMENT_EXTRACT_TRANSACTION) return super.onTransact(code, data, reply, flags)
                        if (!continuation.isActive) return false
                        val result = try {
                            decodeExtraction(data)
                        } catch (_: Exception) {
                            DocumentExtraction.Failure(DocumentIssue.UNAVAILABLE)
                        }
                        deliver(result)
                        return true
                    }
                }
                val connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                        if (!continuation.isActive) return
                        if (service == null) return unavailable()
                        val request = Parcel.obtain()
                        try {
                            request.writeInterfaceToken(DOCUMENT_PROCESS_REQUEST)
                            request.writeStrongBinder(receiver)
                            request.writeTypedObject(input, 0)
                            if (!service.transact(DOCUMENT_EXTRACT_TRANSACTION, request, null, IBinder.FLAG_ONEWAY)) unavailable()
                        } catch (_: Exception) {
                            unavailable()
                        } finally {
                            request.recycle()
                        }
                    }

                    override fun onBindingDied(name: ComponentName?) = unavailable()
                    override fun onNullBinding(name: ComponentName?) = unavailable()
                    override fun onServiceDisconnected(name: ComponentName?) = unavailable()
                }
                binding = connection
                try {
                    val bound = context.bindIsolatedService(
                        Intent(context, SecureDocumentService::class.java),
                        Context.BIND_AUTO_CREATE,
                        UUID.randomUUID().toString().replace("-", ""),
                        context.mainExecutor,
                        connection,
                    )
                    if (!bound) unavailable()
                } catch (_: Exception) {
                    unavailable()
                }
            }
        } finally {
            binding?.let { runCatching { context.unbindService(it) } }
        }
    }

private fun decodeExtraction(data: Parcel): DocumentExtraction {
    val invalid = DocumentExtraction.Failure(DocumentIssue.UNAVAILABLE)
    if (data.dataSize() > DOCUMENT_MAX_RESPONSE_BYTES || data.hasFileDescriptors()) return invalid
    data.enforceInterface(DOCUMENT_PROCESS_RESPONSE)
    val status = data.readInt()
    if (status != DOCUMENT_RESPONSE_SUCCESS) {
        if (data.dataAvail() != 0) return invalid
        return DocumentIssue.entries.getOrNull(status - 1)?.let { DocumentExtraction.Failure(it) } ?: invalid
    }
    val format = data.readInt()
    if (format != 0 && format != 1) return invalid
    val pdf = format == 1
    val count = data.readInt()
    if ((pdf && count !in 1..MAX_PDF_PAGES) || (!pdf && count != 1)) return invalid
    var remaining = MAX_EXTRACTED_CHARS
    val sources = ArrayList<String>(count)
    repeat(count) {
        val source = data.readString() ?: return invalid
        if (source.length > remaining) return invalid
        remaining -= source.length
        sources.add(source)
    }
    val ocrPages = decodePageLocations(data, if (pdf) count else 0) ?: return invalid
    val unreadOcrPages = decodePageLocations(data, if (pdf) count else 0) ?: return invalid
    val uncheckedImages = data.readInt()
    if (uncheckedImages != 0 && (uncheckedImages != 1 || !pdf)) return invalid
    if (data.dataAvail() != 0 || sources.all(String::isBlank) || ocrPages.size > MAX_OCR_PAGES ||
        ocrPages.any { sources[it - 1].isBlank() } || unreadOcrPages.any { it in ocrPages }
    ) return invalid
    return DocumentExtraction.Content(pdf, sources, ocrPages, unreadOcrPages, uncheckedImages == 1)
}

private fun decodePageLocations(data: Parcel, pageCount: Int): List<Int>? {
    val size = data.readInt()
    if (size !in 0..pageCount) return null
    var lastLocation = 0
    return List(size) {
        val location = data.readInt()
        if (location <= lastLocation || location > pageCount) return null
        lastLocation = location
        location
    }
}

private fun readOcrPage(data: Parcel, scope: CoroutineScope): String? = try {
    if (!data.hasFileDescriptors() || data.dataSize() > 256) null else {
        data.enforceInterface(DOCUMENT_OCR_PAGE_REQUEST)
        val width = data.readInt()
        val height = data.readInt()
        data.readTypedObject(SharedMemory.CREATOR)?.use { memory ->
            if (data.dataAvail() != 0) null else runBlocking {
                scope.async(Dispatchers.Default) {
                    try {
                        recognizeDocumentRaster(memory, width, height)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                }.await()
            }
        }
    }
} catch (_: Exception) {
    // Cancellation here belongs to the parent review, across a synchronous Binder callback.
    null
}