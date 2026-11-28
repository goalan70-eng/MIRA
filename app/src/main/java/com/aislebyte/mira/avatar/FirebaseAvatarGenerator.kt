@file:OptIn(com.google.firebase.ai.type.PublicPreviewAPI::class)
package com.aislebyte.mira.avatar

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.firebase.ai.type.FinishReason
import com.google.firebase.ai.type.content
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class FirebaseHorrorPortraitDirector(
    private val configured: () -> Boolean, modelName: String, private val images: FirebaseAvatarGenerator,
) : HorrorPortraitDirector {
    private val writer by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName, onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD),
            generationConfig = generationConfig { temperature = 1f; maxOutputTokens = 384 },
        )
    }

    override suspend fun invent(): String {
        check(configured())
        val result = writer.generateContent(PortraitIdea.BRIEF)
        check(result.candidates.firstOrNull()?.finishReason == FinishReason.STOP)
        return result.text.orEmpty()
    }

    override suspend fun render(reference: AvatarImage, idea: PortraitIdea): AvatarImage {
        check(configured())
        return images.editFictionalPortrait(reference, idea)
    }
}

/** Generates fictional portraits from fixed appearance choices. */
class FirebaseAvatarGenerator(private val configured: () -> Boolean, modelName: String) : AvatarGenerator {
    private val model by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD),
            generationConfig = generationConfig { responseModalities = listOf(ResponseModality.IMAGE) },
        )
    }
    override suspend fun generate(request: AvatarRequest): AvatarImage {
        check(configured())
        val bitmap = model.generateContent(request.prompt()).avatarBitmap()
        return try { withContext(Dispatchers.Default) { AvatarFaceCropper.portrait(bitmap).image.copy(cloudGenerated = true) } }
        finally { bitmap.recycle() }
    }

    internal suspend fun editFictionalPortrait(reference: AvatarImage, idea: PortraitIdea): AvatarImage {
        check(configured() && reference.cloudGenerated)
        val source = withContext(Dispatchers.Default) {
            requireNotNull(BitmapFactory.decodeByteArray(reference.png, 0, reference.png.size))
        }
        val output = try {
            model.generateContent(content { image(source); text(idea.imagePrompt()) }).avatarBitmap()
        } finally { source.recycle() }
        return try { withContext(Dispatchers.Default) { FileAvatarAssetStore.fromBitmap(output) } }
        finally { output.recycle() }
    }

    private fun GenerateContentResponse.avatarBitmap(): Bitmap =
        candidates.firstOrNull()?.content?.parts?.filterIsInstance<ImagePart>()?.firstOrNull()?.image
            ?: error("No avatar image returned")
}
