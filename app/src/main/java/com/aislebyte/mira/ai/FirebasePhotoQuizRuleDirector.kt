@file:OptIn(com.google.firebase.ai.type.PublicPreviewAPI::class)
package com.aislebyte.mira.ai

import com.aislebyte.mira.photos.PhotoQuizRules
import com.google.firebase.Firebase
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig

/** A one-way rule offer. The same request is sent before every round that opts in. */
internal class FirebasePhotoQuizRuleDirector(private val available: () -> Boolean, modelName: String) {
    private val model by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD),
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = Schema.enumeration(PhotoQuizRules.wireChoices)
            },
        )
    }

    suspend fun propose(): PhotoQuizRules? {
        if (!available()) return null
        val response = model.generateContent(
            "Pick a rule for a fictional travel photo quiz. DATE favors dates, PLACE favors places, " +
                "MIXED combines both when possible. Choose 2 to 4 options. Return one allowed rule.",
        )
        return PhotoQuizRules.parse(response.text)
    }
}
