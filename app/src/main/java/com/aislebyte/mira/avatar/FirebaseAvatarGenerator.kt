@file:OptIn(com.google.firebase.ai.type.PublicPreviewAPI::class)
package com.aislebyte.mira.avatar

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.firebase.Firebase
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.APINotConfiguredException
import com.google.firebase.ai.type.ContentBlockedException
import com.google.firebase.ai.type.FinishReason
import com.google.firebase.ai.type.FirebaseAIException
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.InvalidAPIKeyException
import com.google.firebase.ai.type.InvalidLocationException
import com.google.firebase.ai.type.PermissionMissingException
import com.google.firebase.ai.type.PromptBlockedException
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.ServiceConnectionHandshakeFailedException
import com.google.firebase.ai.type.ServiceDisabledException
import com.google.firebase.ai.type.UnsupportedUserLocationException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

internal fun classifyFirebaseMessage(message: String?): AvatarNotice {
    val detail = message.orEmpty().lowercase()
    return when {
        "quota" in detail || "resource_exhausted" in detail || "429" in detail || "billing" in detail ->
            AvatarNotice.QUOTA_EXCEEDED
        "app check" in detail || "appcheck" in detail || "401" in detail || "403" in detail ||
            "unauthenticated" in detail || "permission_denied" in detail || "permission denied" in detail ->
            AvatarNotice.AUTH_FAILED
        "safety" in detail || "blocked" in detail || "prohibited" in detail ->
            AvatarNotice.BLOCKED
        "not found" in detail || "404" in detail || "not configured" in detail ||
            "disabled" in detail || "unsupported" in detail ->
            AvatarNotice.SETUP_REQUIRED
        else -> AvatarNotice.GENERATION_FAILED
    }
}

internal fun classifyAvatarFailure(error: Throwable): AvatarNotice = when (error) {
    is AvatarGenerationException -> error.notice
    is QuotaExceededException -> AvatarNotice.QUOTA_EXCEEDED
    is RequestTimeoutException -> AvatarNotice.TIMED_OUT
    is PromptBlockedException, is ResponseStoppedException, is ContentBlockedException -> AvatarNotice.BLOCKED
    is PermissionMissingException, is ServiceConnectionHandshakeFailedException -> AvatarNotice.AUTH_FAILED
    is InvalidAPIKeyException, is APINotConfiguredException, is ServiceDisabledException,
    is UnsupportedUserLocationException, is InvalidLocationException -> AvatarNotice.SETUP_REQUIRED
    is IOException -> AvatarNotice.OFFLINE
    is FirebaseAIException -> {
        if (error.cause is IOException) AvatarNotice.OFFLINE else classifyFirebaseMessage(error.message)
    }
    else -> if (error.cause is IOException) AvatarNotice.OFFLINE else AvatarNotice.GENERATION_FAILED
}

internal class FirebaseHorrorPortraitDirector(
    private val configured: () -> Boolean,
    modelName: String,
    private val images: FirebaseAvatarGenerator,
    private val connected: () -> Boolean = { true },
) : HorrorPortraitDirector {
    private val writer by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName, onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD),
            generationConfig = generationConfig { temperature = 1f; maxOutputTokens = 2_048 },
        )
    }

    override suspend fun invent(): String = invent(kotlin.random.Random.nextInt(PortraitIdea.mechanismCount))

    override suspend fun invent(mechanism: Int): String {
        if (!configured()) throw AvatarGenerationException(AvatarNotice.SETUP_REQUIRED)
        if (!connected()) throw AvatarGenerationException(AvatarNotice.OFFLINE)
        val result = try {
            writer.generateContent(PortraitIdea.brief(mechanism))
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            val classified = classifyAvatarFailure(e)
            if (classified != AvatarNotice.GENERATION_FAILED) throw AvatarGenerationException(classified, e)
            throw e
        }
        check(result.candidates.firstOrNull()?.finishReason == FinishReason.STOP)
        return result.text.orEmpty()
    }

    override suspend fun render(reference: AvatarImage, idea: PortraitIdea): AvatarImage {
        if (!configured()) throw AvatarGenerationException(AvatarNotice.SETUP_REQUIRED)
        if (!connected()) throw AvatarGenerationException(AvatarNotice.OFFLINE)
        return images.editFictionalPortrait(reference, idea)
    }
}

/** Generates fictional portraits from fixed appearance choices. */
class FirebaseAvatarGenerator(
    private val configured: () -> Boolean,
    modelName: String,
    private val connected: () -> Boolean = { true },
) : AvatarGenerator {
    private val model by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD),
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.TEXT, ResponseModality.IMAGE)
            },
        )
    }
    override suspend fun generate(request: AvatarRequest): AvatarImage {
        if (!configured()) throw AvatarGenerationException(AvatarNotice.SETUP_REQUIRED)
        if (!connected()) throw AvatarGenerationException(AvatarNotice.OFFLINE)
        val bitmap = try {
            model.generateContent(request.prompt()).avatarBitmap()
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            throw AvatarGenerationException(classifyAvatarFailure(e), e)
        }
        return try { withContext(Dispatchers.Default) { AvatarFaceCropper.portrait(bitmap).image.copy(cloudGenerated = true) } }
        finally { bitmap.recycle() }
    }

    internal suspend fun editFictionalPortrait(reference: AvatarImage, idea: PortraitIdea): AvatarImage {
        if (!configured() || !reference.cloudGenerated) throw AvatarGenerationException(AvatarNotice.SETUP_REQUIRED)
        if (!connected()) throw AvatarGenerationException(AvatarNotice.OFFLINE)
        val source = withContext(Dispatchers.Default) {
            requireNotNull(BitmapFactory.decodeByteArray(reference.png, 0, reference.png.size))
        }
        val output = try {
            model.generateContent(content { image(source); text(idea.imagePrompt()) }).avatarBitmap()
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            throw AvatarGenerationException(classifyAvatarFailure(e), e)
        } finally { source.recycle() }
        return try { withContext(Dispatchers.Default) { FileAvatarAssetStore.fromBitmap(output) } }
        finally { output.recycle() }
    }

    private fun GenerateContentResponse.avatarBitmap(): Bitmap {
        if (promptFeedback?.blockReason != null) throw AvatarGenerationException(AvatarNotice.BLOCKED)
        val parts = candidates.asSequence().flatMap { it.content.parts.asSequence() }.toList()
        val images = parts.filterIsInstance<ImagePart>()
        val direct = (images.firstOrNull { !it.isThought } ?: images.firstOrNull())?.image
        if (direct != null) return direct
        val inline = parts.filterIsInstance<InlineDataPart>()
            .firstOrNull { it.mimeType.startsWith("image/", ignoreCase = true) }
            ?.let { BitmapFactory.decodeByteArray(it.inlineData, 0, it.inlineData.size) }
        if (inline != null) return inline
        val blocked = candidates.any { candidate ->
            val reason = candidate.finishReason
            reason == FinishReason.SAFETY || reason == FinishReason.RECITATION ||
                reason == FinishReason.BLOCKLIST || reason == FinishReason.PROHIBITED_CONTENT ||
                reason == FinishReason.SPII || reason == FinishReason.IMAGE_SAFETY
        }
        throw AvatarGenerationException(if (blocked) AvatarNotice.BLOCKED else AvatarNotice.GENERATION_FAILED)
    }
}
