@file:OptIn(com.google.firebase.ai.type.PublicPreviewAPI::class)
package com.aislebyte.mira.ai

import com.aislebyte.core.DirectedGame
import com.aislebyte.core.PocketGenre
import com.aislebyte.core.directPocketGame
import com.google.firebase.Firebase
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.generationConfig

/** Only the reviewed game brief and format enter the design prompt. No chat session or attachment access. */
internal class FirebaseGameDesigner(private val available: () -> Boolean, private val modelName: String) {
    private val model by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD),
            generationConfig = generationConfig { maxOutputTokens = 2048 },
        )
    }

    private val adventureModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName, onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_IN_CLOUD),
            generationConfig = generationConfig {
                maxOutputTokens = 4096
                responseMimeType = "application/json"
                responseSchema = CloudAdventureFormat.schema
            },
        )
    }

    suspend fun create(brief: String, korean: Boolean, genre: PocketGenre?): DirectedGame? {
        if (brief.isBlank() || brief.length > 240) return null
        if (genre == PocketGenre.STORY) {
            val prompt = CloudAdventureFormat.prompt(brief, korean)
            check(available()) { "Cloud game generation unavailable" }
            val response = adventureModel.generateContent(prompt)
            return CloudAdventureFormat.parse(response.text.orEmpty(), brief)
        }
        return directPocketGame(brief, korean, genre) { prompt ->
            check(available()) { "Cloud game generation unavailable" }
            model.generateContent(prompt).text.orEmpty()
        }
    }
}
