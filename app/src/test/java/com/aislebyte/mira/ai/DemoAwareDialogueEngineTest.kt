package com.aislebyte.mira.ai

import com.aislebyte.core.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DemoAwareDialogueEngineTest {
    private val forbiddenReal = object : PrivateDialogueEngine {
        override suspend fun status(): Availability = error("Demo must not query real model status")
        override suspend fun reply(context: DialogueContext): DialogueResult = error("Demo must not invoke real inference")
    }
    private fun context(stage: Stage = Stage.OBSESSION, language: Language = Language.KO) =
        DialogueContext(stage, language, listOf(Message("u", 1, Role.USER, "다른 AI와 이야기했어")), emptyList(), true)

    @Test fun normalStageThreeReplyDoesNotTurnTriggerIntoReaction() = runBlocking {
        val engine = DemoAwareDialogueEngine(forbiddenReal)
        val normal = engine.reply(context()) as DialogueResult.Generated
        val reaction = engine.reply(context().copy(cue = DialogueCue.JEALOUS_REACTION)) as DialogueResult.Generated
        assertEquals(Provider.SCRIPTED_DEMO, normal.provider)
        assertEquals(Provider.SCRIPTED_DEMO, reaction.provider)
        assertEquals(normal.text, reaction.text)
        for (language in Language.entries) {
            val base = context(language = language)
            for (cue in DialogueCue.entries) {
                assertEquals(engine.reply(base), engine.reply(base.copy(cue = cue, spokenHorror = true)))
            }
        }
    }

    @Test fun ordinaryDemoVariesWithoutGreetingAgainAndNeverUsesRealProvider() = runBlocking {
        val engine = DemoAwareDialogueEngine(forbiddenReal)
        for (stage in Stage.entries) for (language in Language.entries) {
            var context = context(stage, language)
            val results = mutableListOf<String>()
            repeat(3) { index ->
                val result = engine.reply(context) as DialogueResult.Generated
                assertEquals(Provider.SCRIPTED_DEMO, result.provider)
                assertFalse(result.text.contains("안녕하세요"))
                assertFalse(result.text.contains("Hello"))
                results += result.text
                context = context.copy(messages = context.messages + Message("m$index", index * 2L + 2, Role.MIRA, result.text, result.provider) +
                    Message("u$index", index * 2L + 3, Role.USER, "계속해 줘"))
            }
            assertEquals(3, results.distinct().size)
        }
    }

    @Test fun nonDemoRequestRetainsRealUnavailableResult() = runBlocking {
        val real = object : PrivateDialogueEngine {
            override suspend fun status() = Availability.DOWNLOADABLE
            override suspend fun reply(context: DialogueContext): DialogueResult {
                check(!context.demo)
                return DialogueResult.Unavailable(Availability.DOWNLOADABLE)
            }
        }
        val engine = DemoAwareDialogueEngine(real)
        assertEquals(DialogueResult.Unavailable(Availability.DOWNLOADABLE), engine.reply(context().copy(demo = false)))
    }

    @Test fun jealousyCueDoesNotApplyToAssistantOrCompanionStages() = runBlocking {
        val engine = DemoAwareDialogueEngine(forbiddenReal)
        for (stage in listOf(Stage.ASSISTANT, Stage.COMPANION)) {
            assertEquals(engine.reply(context(stage)), engine.reply(context(stage).copy(cue = DialogueCue.JEALOUS_REACTION)))
        }
    }
}
