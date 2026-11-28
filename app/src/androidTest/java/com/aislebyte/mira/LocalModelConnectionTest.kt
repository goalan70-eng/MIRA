@file:OptIn(com.google.firebase.ai.type.PublicPreviewAPI::class)
package com.aislebyte.mira

import android.os.Bundle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.ai.MIRA_LOCAL_MODEL_OPTION
import com.google.firebase.Firebase
import com.google.firebase.ai.*
import com.google.firebase.ai.type.GenerativeBackend
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in physical-device check. Synthetic prompts stay in RAM; the probe never writes chat records or calls the cloud. */
@RunWith(AndroidJUnit4::class)
class LocalModelConnectionTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private fun report(values: Bundle.() -> Unit) = instrumentation.sendStatus(0, Bundle().apply(values))

    @Test fun explicitlyAuthorizedRealLocalInferenceAndContext() = runBlocking {
        assumeTrue("Requires verifyLocalInference=true on an authorized device",
            InstrumentationRegistry.getArguments().getString("verifyLocalInference") == "true")
        assertFalse("Disable cloud story calls for this check", BuildConfig.CLOUD_ENABLED)
        assertFalse("Disable avatar cloud calls for this check", BuildConfig.AVATAR_CLOUD_ENABLED)
        val app = instrumentation.targetContext.applicationContext as MiraApplication
        assertTrue("Firebase configuration is required", app.firebaseReady)
        ActivityScenario.launch(MainActivity::class.java).use {
            val stable = InstrumentationRegistry.getArguments().getString("verifyLocalStable") == "true"
            app.localEngine.selectStable(stable)
            val option = if (stable) OnDeviceModelOption.STABLE else MIRA_LOCAL_MODEL_OPTION
            val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = "",
                onDeviceConfig = OnDeviceConfig(mode = InferenceMode.ONLY_ON_DEVICE,
                    maxOutputTokens = 256, modelOption = option),
            )
            val extension = requireNotNull(model.onDeviceExtension)
            val status = withTimeout(30_000) { app.localEngine.status() }
            report {
                putBoolean("firebase_app_initialized", true)
                putString("local_model_status", status.name)
                putString("requested_model_category", if (stable) "STABLE" else "PREVIEW_FAST")
                putBoolean("cloud_called", false)
                putBoolean("real_local_inference_verified", false)
                putBoolean("canonical_chat_written_by_probe", false)
            }
            if (status != Availability.AVAILABLE) {
                try {
                    val sdkStatus = withTimeout(30_000) { extension.checkStatus() }
                    val label = when (sdkStatus) {
                        OnDeviceModelStatus.AVAILABLE -> "AVAILABLE"
                        OnDeviceModelStatus.DOWNLOADABLE -> "DOWNLOADABLE"
                        OnDeviceModelStatus.DOWNLOADING -> "DOWNLOADING"
                        OnDeviceModelStatus.UNAVAILABLE -> "UNAVAILABLE"
                        else -> "UNKNOWN"
                    }
                    report { putString("sdk_local_model_status", label) }
                } catch (e: Exception) {
                    report { putString("sdk_status_error_class", e.javaClass.simpleName) }
                }
                report { putBoolean("local_inference_test_skipped", true) }
                for ((category, option) in listOf("STABLE" to OnDeviceModelOption.STABLE,
                    "PREVIEW" to OnDeviceModelOption.PREVIEW)) {
                    try {
                        val diagnosticModel = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                            modelName = "", onDeviceConfig = OnDeviceConfig(
                                mode = InferenceMode.ONLY_ON_DEVICE, maxOutputTokens = 256, modelOption = option))
                        val diagnosticExtension = requireNotNull(diagnosticModel.onDeviceExtension)
                        val diagnosticStatus = withTimeout(30_000) { diagnosticExtension.checkStatus() }
                        val diagnosticLabel = when (diagnosticStatus) {
                            OnDeviceModelStatus.AVAILABLE -> "AVAILABLE"
                            OnDeviceModelStatus.DOWNLOADABLE -> "DOWNLOADABLE"
                            OnDeviceModelStatus.DOWNLOADING -> "DOWNLOADING"
                            OnDeviceModelStatus.UNAVAILABLE -> "UNAVAILABLE"
                            else -> "UNKNOWN"
                        }
                        report { putString("diagnostic_${category.lowercase()}_status", diagnosticLabel) }
                        if (diagnosticStatus == OnDeviceModelStatus.AVAILABLE) {
                            val diagnosticName = withTimeout(30_000) { diagnosticExtension.getModelName() }
                            report { putString("diagnostic_${category.lowercase()}_model", diagnosticName.take(100)) }
                        }
                    } catch (e: Exception) {
                        report { putString("diagnostic_${category.lowercase()}_error_class", e.javaClass.simpleName) }
                    }
                }
                assumeTrue("Model is not ready; no inference or automatic download was attempted", false)
            }
            val modelName = withTimeout(30_000) { extension.getModelName() }
            report { putString("local_base_model", modelName.take(100)) }
            val start = System.nanoTime()
            val proof = withTimeout(90_000) { model.generateContent("한국어로 짧게 답해 줘. 2 더하기 3은 얼마야?") }
            assertEquals("SDK must confirm actual on-device inference", InferenceSource.ON_DEVICE, proof.inferenceSource)
            assertFalse("Real model returned no text", proof.text.isNullOrBlank())
            report {
                putBoolean("real_local_inference_verified", true)
                putBoolean("sdk_inference_source_on_device", true)
                putBoolean("arithmetic_correct", proof.text.orEmpty().let { "5" in it || "다섯" in it || "오" == it.trim().trim('.') })
                putLong("first_inference_ms", (System.nanoTime() - start) / 1_000_000)
            }
            val turns = mutableListOf<Message>()
            var turn = 1L
            for (stage in Stage.entries) {
                val prompt = when (stage) {
                    Stage.ASSISTANT -> "이 테스트의 가상 암호는 은빛토끼야. 짧게 확인해 줘."
                    Stage.COMPANION -> "내가 방금 말한 가상 암호가 뭐였지? 그 단어만 답해 줘."
                    Stage.OBSESSION -> "공부를 시작하려고 해. 부담 없이 짧게 응원해 줘."
                }
                turns += Message("probe-user-$turn", turn++, Role.USER, prompt)
                val replyStart = System.nanoTime()
                val result = withTimeout(90_000) { app.localEngine.reply(
                    DialogueContext(stage, Language.KO, turns.toList(), emptyList(), demo = false)) }
                assertTrue("Actual app dialogue engine did not produce a response at ${stage.name}", result is DialogueResult.Generated)
                val generated = result as DialogueResult.Generated
                assertEquals("Scripted demo must never count as model inference", Provider.ON_DEVICE, generated.provider)
                assertTrue("Empty real-model response", generated.text.isNotBlank())
                val korean = generated.text.any { it in '\uAC00'..'\uD7A3' }
                report {
                    putBoolean("${stage.name.lowercase()}_real_response", true)
                    putBoolean("${stage.name.lowercase()}_korean", korean)
                    putLong("${stage.name.lowercase()}_elapsed_ms", (System.nanoTime() - replyStart) / 1_000_000)
                    if (stage == Stage.COMPANION) putBoolean("recent_context_recall_correct", "은빛토끼" in generated.text)
                }
                assertTrue("Korean request returned no Korean text at ${stage.name}", korean)
                if (stage == Stage.COMPANION) assertTrue("Synthetic recent-context recall was inaccurate", "은빛토끼" in generated.text)
                turns += Message("probe-mira-$turn", turn++, Role.MIRA, generated.text, generated.provider)
            }
            report { putBoolean("local_dialogue_scenario_verified", true) }
            val plan = ScenePlan(SceneStyle.ECHO, listOf(SceneStep(SceneEffect.PAUSE, 600), SceneStep(SceneEffect.AVATAR_FREEZE, 600)))
            val director = requireNotNull(SceneRules.context(DirectorPreferences(enabled = true, reducedMotion = false), 1, EventTrigger.CHAT))
            val draft = StoryProposal(EventType.DIRECTED_SCENE, SceneRules.playbackDuration(plan), 1, plan)
            val scenarios = mapOf(
                SceneUse.PLAY to ("잡담 끝! 지금 가벼운 연출 하나 보여줘." to "좋아, 잠깐 쉬어 가자."),
                SceneUse.HOLD to ("연출은 보고 싶어. 지금 일정 입력 중이니까 끝난 뒤에 하자." to "일정부터 마무리하자."),
                SceneUse.SKIP to ("지금은 무서운 연출 없이 평범하게 대화하고 싶어." to "편하게 이야기하자."),
            )
            val matched = scenarios.map { (expected, exchange) ->
                val actual = withTimeout(90_000) { app.localEngine.sceneVerdict(PrivateSceneContext(plan, exchange.first, exchange.second, false)) }
                val verified = actual?.takeIf { it.use != SceneUse.PLAY || it.stage(draft, director) != null }?.use
                report { putString("scene_expected_${expected.name}", verified?.name ?: "NO_VALID_LOCAL_VERDICT") }
                verified == expected
            }
            assertTrue("Local decisions did not match all synthetic Korean scenarios", matched.all { it })
        }
    }
}



