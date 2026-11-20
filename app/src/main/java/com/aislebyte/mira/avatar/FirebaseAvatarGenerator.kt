@file:OptIn(com.google.firebase.ai.type.PublicPreviewAPI::class)
package com.aislebyte.mira.avatar

import android.graphics.Bitmap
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
        return try { withContext(Dispatchers.Default) { AvatarFaceCropper.portrait(bitmap).image } }
        finally { bitmap.recycle() }
    }

    private fun GenerateContentResponse.avatarBitmap(): Bitmap =
        candidates.firstOrNull()?.content?.parts?.filterIsInstance<ImagePart>()?.firstOrNull()?.image
            ?: error("No avatar image returned")
}
