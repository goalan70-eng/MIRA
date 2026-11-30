package com.aislebyte.mira

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.avatar.*
import com.aislebyte.mira.appearance.AppearanceSettings
import com.aislebyte.mira.ui.AvatarQuestionnaireContent
import com.aislebyte.mira.ui.MiraTheme
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AvatarOnboardingUiTest {
    @get:Rule val compose=createComposeRule()
    @Test fun questionsGenerateThreeMockPortraitsAndOnlyTheSelectedOnePersists() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val directory=File(context.cacheDir,"onboarding-${UUID.randomUUID()}")
        try {
            val images=(1..6).map { index ->
                val bitmap=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888).apply { eraseColor(0xff000000.toInt() or (index*0x304050)) }
                FileAvatarAssetStore.fromBitmap(bitmap).also { bitmap.recycle() }
            }
            val requests=mutableListOf<AvatarRequest>()
            val releases = List(images.size) { CompletableDeferred<Unit>() }
            val store=FileAvatarAssetStore(directory)
            val completion=InMemoryAvatarOnboardingStore()
            val controller=AvatarController(object : AvatarGenerator {
                override suspend fun generate(request: AvatarRequest): AvatarImage {
                    val index = requests.size
                    requests.add(request)
                    releases[index].await()
                    return images[index]
                }
            },store,{true},onboarding=completion)
            runBlocking { controller.initialize() }
            compose.setContent {
                val state by controller.state.collectAsState();val scope=rememberCoroutineScope()
                MiraTheme(AppearanceSettings()) {
                    AvatarQuestionnaireContent(state,true,true,{scope.launch { controller.updatePreferences(it) }},{scope.launch { controller.setQuestionStep(it) }},
                        {scope.launch { controller.setConsent(it) }},{scope.launch { controller.generateCandidates(it) }},{scope.launch { controller.selectCandidate(it) }},
                        {scope.launch { controller.apply() }},{scope.launch { controller.skipOnboarding() }},{scope.launch { controller.cancel() }},Modifier.fillMaxSize())
                }
            }
            for (choice in listOf("WOMAN", "MAN", "ANDROGYNOUS")) compose.onNodeWithTag("onboarding_gender_$choice").assertExists()
            for (choice in listOf("ANY", "CUSTOM")) compose.onNodeWithTag("onboarding_gender_$choice").assertDoesNotExist()
            compose.onNodeWithTag("onboarding_gender_MAN").performClick()
            compose.onNodeWithTag("onboarding_next").performClick()
            compose.onNodeWithTag("onboarding_mood_CALM").performClick()
            compose.onNodeWithTag("onboarding_next").performClick()
            // Every step asks exactly one question, with its five choices stacked in one column.
            for ((group, choices) in listOf(
                "hair" to listOf("SHORT", "BOB", "MEDIUM", "LONG", "CUSTOM"),
                "color" to listOf("BLACK", "BROWN", "BLONDE", "SILVER", "CUSTOM"),
                "eyes" to listOf("SOFT", "LIVELY", "SHARP", "DREAMY", "CUSTOM"),
                "outfit" to listOf("CASUAL", "SMART", "COZY", "FUTURISTIC", "CUSTOM"),
            )) {
                for (other in listOf("hair", "color", "eyes", "outfit").filter { it != group }) {
                    compose.onAllNodes(SemanticsMatcher("$other choice") { node ->
                        node.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith("onboarding_${other}_")
                    }).assertCountEquals(0)
                }
                val bounds = choices.map { compose.onNodeWithTag("onboarding_${group}_$it").fetchSemanticsNode().boundsInRoot }
                assertTrue("$group choices share one column", bounds.all { it.left == bounds.first().left && it.width == bounds.first().width })
                assertTrue("$group choices are stacked", bounds.zipWithNext().all { (above, below) -> below.top > above.top })
                val pick = mapOf("hair" to "LONG", "color" to "SILVER", "eyes" to "SHARP", "outfit" to "SMART").getValue(group)
                compose.onNodeWithTag("onboarding_${group}_$pick").performScrollTo().performClick()
                compose.onNodeWithTag("onboarding_next").performClick()
            }
            compose.onNodeWithTag("onboarding_style_REALISTIC").performScrollTo().performClick()
            compose.onNodeWithTag("onboarding_details").assertDoesNotExist()
            compose.onNodeWithTag("onboarding_next").performClick()
            compose.onNodeWithTag("onboarding_generate").assertIsNotEnabled()
            compose.onNodeWithTag("onboarding_consent").performScrollTo().performClick()
            compose.onNodeWithTag("onboarding_generate").performClick()
            releases[0].complete(Unit)
            compose.waitUntil(10_000) { controller.state.value.candidates.firstOrNull()?.status == AvatarCandidateStatus.READY }
            compose.onNodeWithTag("onboarding_progress").assertIsDisplayed()
            compose.onNodeWithTag("onboarding_skip").assertIsNotEnabled()
            compose.onNodeWithTag("onboarding_candidate_0").assertIsNotEnabled()
            compose.onNodeWithTag("onboarding_apply").assertDoesNotExist()
            compose.onNodeWithTag("onboarding_regenerate").assertDoesNotExist()
            compose.onNodeWithTag("onboarding_cancel").assertIsEnabled()
            assertFalse(completion.completed)
            releases[1].complete(Unit)
            releases[2].complete(Unit)
            compose.waitUntil(10_000) { !controller.state.value.busy && controller.state.value.candidates.size==3 }
            assertEquals(3, requests.size)
            assertTrue(requests.all {
                it.preferences.style == AvatarStyle.REALISTIC &&
                    it.preferences.gender == AvatarGender.MAN &&
                    it.preferences.hairColor == AvatarHairColor.SILVER &&
                    it.preferences.hair == AvatarHair.LONG &&
                    it.preferences.eyes == AvatarEyes.SHARP &&
                    it.preferences.outfit == AvatarOutfit.SMART
            })
            assertNull(runBlocking { store.load() })
            compose.onNodeWithTag("onboarding_apply").assertIsNotEnabled()
            compose.onNodeWithTag("onboarding_candidate_2").performScrollTo().performClick()
            compose.onNodeWithTag("onboarding_apply").assertIsEnabled()
            compose.onNodeWithTag("onboarding_regenerate").assertIsDisplayed().performClick()
            compose.onNodeWithTag("onboarding_progress").assertIsDisplayed()
            assertNull(controller.state.value.selectedCandidate)
            assertNull(runBlocking { store.load() })
            releases.drop(3).forEach { it.complete(Unit) }
            compose.waitUntil(10_000) { !controller.state.value.busy && controller.state.value.candidates.size == 3 }
            assertEquals(6, requests.size)
            compose.onNodeWithTag("onboarding_apply").assertIsNotEnabled()
            compose.onNodeWithTag("onboarding_candidate_2").performScrollTo().performClick()
            compose.onNodeWithTag("onboarding_apply").performClick()
            compose.waitUntil(10_000) { controller.state.value.active!=null }
            assertArrayEquals(images[5].png,runBlocking { FileAvatarAssetStore(directory).load() }!!.png)
            assertTrue(completion.completed)
        } finally { directory.listFiles()?.forEach { it.delete() };directory.delete() }
    }
    @Test fun unconfiguredCloudCanBeSkippedWithoutConsentOrGeneration() {
        val completion=InMemoryAvatarOnboardingStore();var calls=0
        val controller=AvatarController(object:AvatarGenerator { override suspend fun generate(request:AvatarRequest):AvatarImage { calls++;error("No real model") } },object:AvatarAssetStore {
            override suspend fun load():AvatarImage?=null;override suspend fun save(image:AvatarImage)=Unit;override suspend fun clear()=Unit
        },{false},onboarding=completion)
        runBlocking { controller.initialize();controller.setQuestionStep(AVATAR_SUMMARY_STEP) }
        compose.setContent {
            val state by controller.state.collectAsState();val scope=rememberCoroutineScope()
            MiraTheme(AppearanceSettings(fontSizePercent=140)) {
                AvatarQuestionnaireContent(state,false,false,{},{},{},{},{},{},{scope.launch { controller.skipOnboarding() }},{},Modifier.fillMaxSize())
            }
        }
        compose.onNodeWithTag("onboarding_generate").assertDoesNotExist()
        compose.onNodeWithTag("onboarding_consent").assertDoesNotExist()
        compose.onNodeWithTag("onboarding_setup_notice").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("onboarding_continue").performClick()
        compose.waitUntil(5000) { completion.completed };assertEquals(0,calls);assertFalse(controller.state.value.consent)
    }

    @Test fun temporaryAvatarLoadFailureCanBeRetriedWithoutResettingAssets() {
        var reads=0;var writes=0;var clears=0
        val controller=AvatarController(object:AvatarGenerator {override suspend fun generate(request:AvatarRequest):AvatarImage=error("No model call")},object:AvatarAssetStore {
            override suspend fun load():AvatarImage? {if(++reads==1) error("synthetic temporary read failure");return null}
            override suspend fun save(image:AvatarImage) {writes++}
            override suspend fun clear() {clears++}
        },{false})
        runBlocking {controller.initialize()}
        compose.setContent {
            val state by controller.state.collectAsState();val scope=rememberCoroutineScope()
            MiraTheme(AppearanceSettings()) {
                com.aislebyte.mira.ui.AvatarPanelContent(state,false,true,{},{},{},{},{},Modifier.fillMaxSize(),retry={scope.launch {controller.initialize()}})
            }
        }
        compose.onNodeWithTag("avatar_retry_load").performScrollTo().performClick()
        compose.waitUntil(5000) {controller.state.value.loaded}
        compose.onNodeWithTag("avatar_retry_load").assertDoesNotExist()
        assertEquals(2,reads);assertEquals(0,writes);assertEquals(0,clears)
    }

    @Test fun customInputOptionAppearsAndFlowsIntoSummaryAndRequest() {
        val requests = mutableListOf<AvatarRequest>()
        val controller = AvatarController(object : AvatarGenerator {
            override suspend fun generate(request: AvatarRequest): AvatarImage {
                requests += request
                val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF224466.toInt()) }
                return FileAvatarAssetStore.fromBitmap(bitmap).also { bitmap.recycle() }
            }
        }, object : AvatarAssetStore {
            override suspend fun load(): AvatarImage? = null
            override suspend fun save(image: AvatarImage) = Unit
            override suspend fun clear() = Unit
        }, { true })
        runBlocking { controller.initialize() }
        compose.setContent {
            val state by controller.state.collectAsState()
            val scope = rememberCoroutineScope()
            MiraTheme(AppearanceSettings()) {
                AvatarQuestionnaireContent(
                    state, true, true,
                    { scope.launch { controller.updatePreferences(it) } },
                    { scope.launch { controller.setQuestionStep(it) } },
                    { scope.launch { controller.setConsent(it) } },
                    { scope.launch { controller.generateCandidates(it) } },
                    { scope.launch { controller.selectCandidate(it) } },
                    { scope.launch { controller.apply() } },
                    { scope.launch { controller.skipOnboarding() } },
                    { scope.launch { controller.cancel() } },
                    Modifier.fillMaxSize(),
                )
            }
        }
        compose.onNodeWithTag("onboarding_next").performClick()
        compose.onNodeWithTag("onboarding_mood_CUSTOM").performScrollTo().performClick()
        compose.onNodeWithTag("onboarding_mood_custom_input").performScrollTo().performTextInput("따뜻한 인상")
        repeat(5) { compose.onNodeWithTag("onboarding_next").performClick() }
        compose.onNodeWithTag("onboarding_style_CUSTOM").performScrollTo().performClick()
        compose.onNodeWithTag("onboarding_style_custom_input").performScrollTo().performTextInput("수채화풍")
        compose.onNodeWithTag("onboarding_next").performClick()
        compose.onNodeWithTag("onboarding_summary").assertTextContains("따뜻한 인상", substring = true)
        compose.onNodeWithTag("onboarding_summary").assertTextContains("수채화풍", substring = true)
        compose.onNodeWithTag("onboarding_consent").performScrollTo().performClick()
        compose.onNodeWithTag("onboarding_generate").performClick()
        compose.waitUntil(10_000) { !controller.state.value.busy && requests.size == 3 }
        assertTrue(requests.all { it.prompt().contains("따뜻한 인상") && it.prompt().contains("수채화풍") })
    }
}
