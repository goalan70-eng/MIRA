package com.aislebyte.mira.photos

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.FaceDetectorYN
import org.opencv.objdetect.FaceRecognizerSF
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal data class ReferenceFace(val preview: Bitmap, internal val embedding: FloatArray)
internal data class PersonPhotoFaceBounds(val left: Float, val top: Float, val right: Float, val bottom: Float)
internal data class PersonPhotoMatch(
    val uri: Uri,
    val similarity: Double,
    val highlight: PersonPhotoFaceBounds?,
)
internal data class PersonPhotoSearch(val matches: List<PersonPhotoMatch>, val unreadable: Int)

/** Local inference over explicitly provided content URIs. Faces and embeddings live in memory. */
internal class LocalPersonPhotoMatcher(context: Context) {
    private val app = context.applicationContext

    suspend fun detect(uri: Uri): List<ReferenceFace> = modelLock.withLock {
        withContext(Dispatchers.IO) {
            val image = readImage(uri) ?: throw IOException("Unable to read reference photo")
            try {
                val result = mutableListOf<ReferenceFace>()
                try {
                    models().forEachFace(image) { face, embedding ->
                        ensureActive()
                        result += ReferenceFace(face.preview(image), embedding)
                    }
                    result
                } catch (failure: Throwable) {
                    result.forEach { it.preview.recycle() }
                    throw failure
                }
            } finally {
                image.recycle()
            }
        }
    }

    suspend fun search(
        reference: ReferenceFace,
        uris: List<Uri>,
        progress: (Int) -> Unit,
    ): PersonPhotoSearch {
        val matches = mutableListOf<PersonPhotoMatch>()
        var unreadable = 0
        for ((index, uri) in uris.distinct().withIndex()) {
            val comparison = modelLock.withLock {
                withContext(Dispatchers.IO) {
                    val image = readImage(uri) ?: return@withContext null
                    try {
                        var bestScore = -1.0
                        var bestFace: FaceBounds? = null
                        var faceCount = 0
                        models().forEachFace(image) { face, embedding ->
                            ensureActive()
                            faceCount++
                            val score = cosineFaceSimilarity(reference.embedding, embedding)
                            if (score != null && score > bestScore) {
                                bestScore = score
                                bestFace = face
                            }
                        }
                        PersonPhotoMatch(
                            uri,
                            bestScore,
                            bestFace?.takeIf { faceCount > 1 }?.normalized(image.width, image.height),
                        )
                    } finally {
                        image.recycle()
                    }
                }
            }
            if (comparison == null) unreadable++
            else if (comparison.similarity >= REVIEW_CANDIDATE_THRESHOLD) matches += comparison
            progress(index + 1)
        }
        return PersonPhotoSearch(matches.sortedByDescending { it.similarity }, unreadable)
    }

    private fun readImage(uri: Uri): Bitmap? {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
        return try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                val width = info.size.width
                val height = info.size.height
                val scale = minOf(1.0, MAX_IMAGE_EDGE.toDouble() / maxOf(width, height))
                decoder.setTargetSize(
                    (width * scale).roundToInt().coerceAtLeast(1),
                    (height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    // The models contain pretrained weights only and are shared to avoid duplicate native allocations.
    // Each detector's mutable input size and runtime are accessed under modelLock.
    private fun models(): NativeFaceModels =
        activeModels ?: NativeFaceModels.load(app).also { activeModels = it }

    private companion object {
        val modelLock = Mutex()
        var activeModels: NativeFaceModels? = null
    }
}

private const val MAX_IMAGE_EDGE = 1280
private const val MIN_FACE_EDGE = 32f
// More conservative than OpenCV Zoo's published 0.363 example threshold for review candidates.
private const val REVIEW_CANDIDATE_THRESHOLD = 0.50

private data class FaceBounds(val left: Float, val top: Float, val width: Float, val height: Float) {
    // Both search and review use ImageDecoder's oriented bitmap, at different display sizes.
    fun normalized(imageWidth: Int, imageHeight: Int): PersonPhotoFaceBounds = PersonPhotoFaceBounds(
        (left / imageWidth).coerceIn(0f, 1f),
        (top / imageHeight).coerceIn(0f, 1f),
        ((left + width) / imageWidth).coerceIn(0f, 1f),
        ((top + height) / imageHeight).coerceIn(0f, 1f),
    )

    fun preview(bitmap: Bitmap): Bitmap {
        val margin = minOf(width, height) * .10f
        val x = floor(left - margin).toInt().coerceIn(0, bitmap.width - 1)
        val y = floor(top - margin).toInt().coerceIn(0, bitmap.height - 1)
        val right = ceil(left + width + margin).toInt().coerceIn(x + 1, bitmap.width)
        val bottom = ceil(top + height + margin).toInt().coerceIn(y + 1, bitmap.height)
        val cropped = Bitmap.createBitmap(bitmap, x, y, right - x, bottom - y)
        return if (cropped === bitmap) checkNotNull(bitmap.copy(Bitmap.Config.ARGB_8888, false)) else cropped
    }
}

private class NativeFaceModels(
    private val detector: FaceDetectorYN,
    private val recognizer: FaceRecognizerSF,
) {
    fun forEachFace(bitmap: Bitmap, consume: (FaceBounds, FloatArray) -> Unit) {
        if (minOf(bitmap.width, bitmap.height) < MIN_FACE_EDGE) return
        val rgba = Mat()
        val bgr = Mat()
        val faces = Mat()
        val aligned = Mat()
        val feature = Mat()
        val compatible = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap
            else checkNotNull(bitmap.copy(Bitmap.Config.ARGB_8888, false))
        try {
            Utils.bitmapToMat(compatible, rgba)
            Imgproc.cvtColor(rgba, bgr, Imgproc.COLOR_RGBA2BGR)
            detector.setInputSize(Size(bgr.cols().toDouble(), bgr.rows().toDouble()))
            detector.detect(bgr, faces)
            val coordinates = FloatArray(15)
            for (index in 0 until faces.rows()) {
                if (faces.get(index, 0, coordinates) <= 0 || coordinates.any { !it.isFinite() }) continue
                val (left, top, width, height) = coordinates
                if (minOf(width, height) < MIN_FACE_EDGE ||
                    left >= bitmap.width || top >= bitmap.height || left + width <= 0f || top + height <= 0f
                ) continue

                val row = faces.row(index)
                try {
                    recognizer.alignCrop(bgr, row, aligned)
                    recognizer.feature(aligned, feature)
                    check(feature.depth() == CvType.CV_32F && feature.total() * feature.channels() == 128L) {
                        "Unexpected local face model output"
                    }
                    val embedding = FloatArray(128)
                    if (feature.get(0, 0, embedding) > 0 && embedding.all(Float::isFinite)) {
                        consume(FaceBounds(left, top, width, height), embedding)
                    }
                } finally {
                    row.release()
                }
            }
        } finally {
            listOf(feature, aligned, faces, bgr, rgba).forEach(Mat::release)
            if (compatible !== bitmap) compatible.recycle()
        }
    }

    companion object {
        fun load(context: Context): NativeFaceModels {
            try {
                check(OpenCVLoader.initLocal()) { "OpenCV initialization failed" }
                val config = MatOfByte()
                try {
                    val detection = modelBuffer(
                        context,
                        "face_detection_yunet_2023mar.onnx",
                        "8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4",
                    )
                    val detector = try {
                        FaceDetectorYN.create("onnx", detection, config, Size(320.0, 320.0), .86f, .3f, 64)
                    } finally {
                        detection.release()
                    }
                    val matching = modelBuffer(
                        context,
                        "face_recognition_sface_2021dec_int8.onnx",
                        "2b0e941e6f16cc048c20aee0c8e31f569118f65d702914540f7bfdc14048d78a",
                    )
                    return try {
                        NativeFaceModels(detector, FaceRecognizerSF.create("onnx", matching, config))
                    } finally {
                        matching.release()
                    }
                } finally {
                    config.release()
                }
            } catch (error: LinkageError) {
                throw IllegalStateException("OpenCV native runtime is unavailable", error)
            }
        }

        private fun modelBuffer(context: Context, name: String, digest: String): MatOfByte {
            val bytes = context.assets.open("person_photo_models/$name").use { it.readBytes() }
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
            check(hash == digest) { "Bundled face model integrity check failed" }
            return MatOfByte(*bytes)
        }
    }
}

internal fun cosineFaceSimilarity(left: FloatArray, right: FloatArray): Double? {
    if (left.size != right.size || left.isEmpty()) return null
    var dot = 0.0
    var leftNorm = 0.0
    var rightNorm = 0.0
    for (index in left.indices) {
        val a = left[index].toDouble()
        val b = right[index].toDouble()
        if (!a.isFinite() || !b.isFinite()) return null
        dot += a * b
        leftNorm += a * a
        rightNorm += b * b
    }
    if (leftNorm <= 0.0 || rightNorm <= 0.0) return null
    return (dot / sqrt(leftNorm * rightNorm)).coerceIn(-1.0, 1.0)
}
