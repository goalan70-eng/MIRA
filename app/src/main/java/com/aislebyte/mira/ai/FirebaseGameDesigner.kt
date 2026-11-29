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
            repeat(2) { attempt ->
                check(available()) { "Cloud game generation unavailable" }
                val request = if (attempt == 0) prompt else prompt +
                    "\nThe previous JSON failed validation. Ensure 3..8 scenes reachable from 0, only forward targets, >=2 endings, points -3..3, drawings with 2..8 points in 0..10."
                val response = adventureModel.generateContent(request)
                CloudAdventureFormat.parse(response.text.orEmpty(), brief)?.let { return it }
            }
            return null
        }
        return directPocketGame(brief, korean, genre) { prompt ->
            check(available()) { "Cloud game generation unavailable" }
            model.generateContent(prompt).text.orEmpty()
        }
    }
}
