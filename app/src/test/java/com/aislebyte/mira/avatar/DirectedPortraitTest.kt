package com.aislebyte.mira.avatar

import com.aislebyte.core.ChatMode
import com.aislebyte.mira.horror.HorrorEffectsPolicy
import com.aislebyte.mira.horror.HorrorOptions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DirectedPortraitTest {
    private val source = AvatarImage(byteArrayOf(1), cloudGenerated = true)
    private val altered = AvatarImage(byteArrayOf(2))
    private val description = "The reflection leans outward while its shadow remains perfectly still."
    private class Store(private var source: AvatarImage?) : AvatarAssetStore, AvatarExpressionStore {
        var pack = mapOf(AvatarExpression.SMILE to AvatarImage(byteArrayOf(3)))
        override suspend fun load() = source
        override suspend fun save(image: AvatarImage) { source = image }
        override suspend fun clear() { source = null }
        override suspend fun loadExpressions(reference: AvatarImage) = pack
        override suspend fun saveExpressions(reference: AvatarImage, images: Map<AvatarExpression, AvatarImage>) { pack = images }
    }

    private fun controller(store: Store, invent: suspend () -> String, render: suspend (AvatarImage, PortraitIdea) -> AvatarImage) =
        AvatarController(object : AvatarGenerator {
            override suspend fun generate(request: AvatarRequest): AvatarImage = error("unrelated generator")
        }, store, { true }, expressionStore = store, portraitDirector = object : HorrorPortraitDirector {
            override suspend fun invent() = invent()
            override suspend fun render(reference: AvatarImage, idea: PortraitIdea) = render(reference, idea)
        })

    @Test fun inventedDirectionReachesImageModelAndOnlyReplacesHorrorSlot() = runTest {
        val store = Store(source)
        val smile = store.pack.getValue(AvatarExpression.SMILE)
        var drafts = 0
        val c = controller(store, { drafts++; description }) { reference, idea ->
            assertSame(source, reference)
            assertTrue(idea.imagePrompt().endsWith(description))
            altered
        }
        c.initialize()
        c.prepareDirectedPortrait(source)
        assertEquals(0, drafts)
        c.setConsent(true)
        c.prepareDirectedPortrait(source)
        assertEquals(1, drafts)
        assertSame(altered, store.pack[AvatarExpression.HORROR_NEUTRAL])
        assertSame(smile, store.pack[AvatarExpression.SMILE])
        assertSame(source, c.state.value.active)
    }

    @Test fun everyBriefAsksForImpossibleFacesWithoutGoreOrPlayerData() {
        val briefs = (0 until PortraitIdea.mechanismCount).map(PortraitIdea::brief)
        assertEquals(briefs.size, briefs.toSet().size)
        for (brief in briefs) {
            assertTrue(brief.startsWith(PortraitIdea.BRIEF))
            assertTrue(brief.contains("physically impossible"))
            assertTrue(brief.contains("Forbidden: injury, wounds, blood, gore"))
        }
        assertEquals(PortraitIdea.brief(0), PortraitIdea.brief(PortraitIdea.mechanismCount))
    }

    @Test fun detailedDirectionsAreAcceptedWithinABoundAndKeepTheImageLimits() {
        val detailed = "The hollow mold holds two tiny faces. ".repeat(30).trim()
        assertTrue(detailed.length in 1_000..1_400)
        val prompt = requireNotNull(PortraitIdea.parse(detailed)).imagePrompt()
        assertTrue(prompt.contains("No injuries, wounds, blood, gore"))
        assertTrue(prompt.endsWith(detailed))
        assertNull(PortraitIdea.parse("a".repeat(1_401)))
        assertNull(PortraitIdea.parse("The face <system> turns inward toward the viewer."))
    }

    @Test fun privateOrLegacyPortraitCannotStartEitherCall() = runTest {
        val privateImage = AvatarImage(byteArrayOf(9))
        val c = controller(Store(privateImage), { error("private ideation") }) { _, _ -> error("private render") }
        c.initialize(); c.setConsent(true); c.prepareDirectedPortrait(privateImage)
        assertEquals(AvatarNotice.NONE, c.state.value.notice)
    }

    @Test fun renderingFailureKeepsTheCurrentPackAndExplainsWhichStepFailed() = runTest {
        val store = Store(source)
        val previous = store.pack
        var renders = 0
        val c = controller(store, { description }) { _, _ -> renders++; error("no image") }
        c.initialize()
        c.setConsent(true)
        c.prepareDirectedPortrait(source)
        assertEquals(1, renders)
        assertSame(previous, store.pack)
        assertSame(source, c.state.value.active)
        assertEquals(AvatarNotice.DIRECTED_IMAGE_FAILED, c.state.value.notice)
    }

    @Test fun withdrawalDuringIdeationStopsRendering() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var renders = 0
        val c = controller(Store(source), { started.complete(Unit); release.await(); description }) { _, _ -> renders++; altered }
        c.initialize(); c.setConsent(true)
        val job = launch { c.prepareDirectedPortrait(source) }
        started.await(); c.setConsent(false); release.complete(Unit); job.join()
        assertEquals(0, renders)
        assertFalse(c.state.value.directing)
    }

    @Test fun cancelledRenderAndInvalidDraftDoNotReplaceThePack() = runTest {
        val store = Store(source)
        val old = store.pack
        var text = "too short"
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val c = controller(store, { text }) { _, _ -> started.complete(Unit); release.await(); altered }
        c.initialize(); c.setConsent(true); c.prepareDirectedPortrait(source)
        assertEquals(AvatarNotice.DIRECTION_FAILED, c.state.value.notice)
        text = description
        val job = launch { c.prepareDirectedPortrait(source) }
        started.await(); job.cancelAndJoin()
        assertSame(old, store.pack)
        assertSame(source, c.state.value.active)
        assertFalse(c.state.value.directing)
        assertEquals(AvatarNotice.CANCELLED, c.state.value.notice)
    }

    @Test fun leavingScreensDoesNotStopARequestedPortrait() = runTest {
        val store = Store(source)
        val release = CompletableDeferred<Unit>()
        val c = controller(store, { description }) { _, _ -> release.await(); altered }
        c.initialize(); c.setConsent(true)
        val runner = DirectedPortraitRunner(backgroundScope) {}
        runner.start(c, source); runCurrent()
        // Every cancellation that navigation, backgrounding or a room change performs.
        c.cancel(); c.cancel(preserveCompleted = true); c.setQuestionStep(1)
        c.updatePreferences(AvatarPreferences(style = AvatarStyle.ANIME)); runCurrent()
        assertTrue(c.state.value.directing)
        assertSame(c, runner.controller)
        release.complete(Unit); runCurrent()
        assertSame(altered, store.pack[AvatarExpression.HORROR_NEUTRAL])
        assertFalse(c.state.value.directing)
        assertFalse(runner.active.value)
        assertNull(runner.controller)
    }

    @Test fun runnerStartsOnceAndCancelStopsTheModelCall() = runTest {
        val store = Store(source)
        val old = store.pack
        var renders = 0
        var stopped = false
        var keptAlive = 0
        val c = controller(store, { description }) { _, _ ->
            renders++
            try { awaitCancellation() } finally { stopped = true }
        }
        c.initialize(); c.setConsent(true)
        val runner = DirectedPortraitRunner(backgroundScope) { keptAlive++ }
        runner.start(c, source); runner.start(c, source); runCurrent()
        assertEquals(1, renders); assertEquals(1, keptAlive)
        runner.cancel(); runCurrent()
        assertTrue(stopped)
        assertFalse(runner.active.value)
        assertFalse(c.state.value.directing)
        assertEquals(AvatarNotice.CANCELLED, c.state.value.notice)
        assertSame(old, store.pack)
    }

    @Test fun withdrawingConsentOrResettingStopsTheModelCall() = runTest {
        for (withdraw in listOf<suspend (AvatarController) -> Unit>({ it.setConsent(false) }, { it.reset() }, { it.skipOnboarding() })) {
            val store = Store(source)
            val old = store.pack
            var stopped = false
            val c = controller(store, { description }) { _, _ -> try { awaitCancellation() } finally { stopped = true } }
            c.initialize(); c.setConsent(true)
            val runner = DirectedPortraitRunner(backgroundScope) {}
            runner.start(c, source); runCurrent()
            withdraw(c); runCurrent()
            assertTrue(stopped)
            assertFalse(runner.active.value)
            assertSame(old, store.pack)
        }
    }

    @Test fun singlePortraitIsKeptForTheHomeIconWithoutBlockingALaterBatch() = runTest {
        val library = Library()
        val c = batchController(Store(source), library, { error("single request") }, single = { description }) { altered }
        c.initialize(); c.setConsent(true)
        c.prepareDirectedPortrait(source)
        assertSame(altered, library.directed)
        assertTrue(library.images.isEmpty())
        assertTrue(c.canPrepareHorrorCandidates(source))
    }

    @Test fun scenesTakeTurnsThroughEveryStoredPortraitAndStartAgain() = runTest {
        val store = Store(source)
        val candidates = List(HORROR_CANDIDATES) { AvatarImage(byteArrayOf((20 + it).toByte())) }
        val library = Library(candidates)
        library.directed = altered
        val c = batchController(store, library, { error("no request") }) { error("no render") }
        c.initialize()
        val shown = List(HORROR_CANDIDATES + 2) {
            c.advanceHorror()
            c.state.value.expressions.getValue(AvatarExpression.HORROR_NEUTRAL)
        }
        assertEquals(candidates + altered + candidates.first(), shown)
        c.selectHorrorCandidate(3)
        c.advanceHorror()
        assertSame(candidates[4], store.pack[AvatarExpression.HORROR_NEUTRAL])
    }

    @Test fun aSingleStoredPortraitStaysAndNoneLeavesTheSlotAlone() = runTest {
        val store = Store(source)
        val untouched = store.pack
        val library = Library()
        val c = batchController(store, library, { error("no request") }) { error("no render") }
        c.initialize()
        c.advanceHorror()
        assertSame(untouched, store.pack)
        library.directed = altered
        c.advanceHorror()
        val once = store.pack
        c.advanceHorror()
        assertSame(once, store.pack)
        assertSame(altered, once[AvatarExpression.HORROR_NEUTRAL])
    }

    private class Library(var images: List<AvatarImage> = emptyList()) : HorrorCandidateStore {
        var directed: AvatarImage? = null
        override suspend fun loadDirected(reference: AvatarImage) = directed
        override suspend fun saveDirected(reference: AvatarImage, image: AvatarImage) { directed = image }
        override suspend fun loadCandidates(reference: AvatarImage) = images
        override suspend fun saveCandidates(reference: AvatarImage, images: List<AvatarImage>) { this.images = images }
    }

    private fun batchController(store: Store, library: Library, invent: suspend (Int) -> String,
                                single: suspend () -> String = { error("a batch names its composition") },
                                render: suspend () -> AvatarImage) =
        AvatarController(object : AvatarGenerator {
            override suspend fun generate(request: AvatarRequest): AvatarImage = error("unrelated generator")
        }, store, { true }, expressionStore = store, candidateStore = library,
            portraitDirector = object : HorrorPortraitDirector {
                override suspend fun invent(): String = single()
                override suspend fun invent(mechanism: Int) = invent(mechanism)
                override suspend fun render(reference: AvatarImage, idea: PortraitIdea) = render()
            })

    @Test fun batchMakesFiveDifferentCandidatesOnceAndFillsTheHorrorSlotWithTheFirst() = runTest {
        val store = Store(source)
        val library = Library()
        val mechanisms = mutableListOf<Int>()
        var renders = 0
        val c = batchController(store, library, { mechanisms += it.mod(PortraitIdea.mechanismCount); description }) {
            AvatarImage(byteArrayOf((10 + renders++).toByte()))
        }
        c.initialize(); c.setConsent(true)
        c.prepareHorrorCandidates(source)
        c.prepareHorrorCandidates(source)
        c.allowCandidateRetry()
        c.prepareHorrorCandidates(source)
        assertEquals(HORROR_CANDIDATES, renders)
        assertEquals(HORROR_CANDIDATES, mechanisms.toSet().size)
        assertEquals(HORROR_CANDIDATES, library.images.size)
        assertSame(library.images.first(), store.pack[AvatarExpression.HORROR_NEUTRAL])
        assertEquals(AvatarNotice.NONE, c.state.value.notice)
        assertFalse(c.state.value.directing)
        assertNull(c.state.value.batchFinished)
        c.selectHorrorCandidate(3)
        assertSame(library.images[3], store.pack[AvatarExpression.HORROR_NEUTRAL])
        c.selectHorrorCandidate(HORROR_CANDIDATES)
        assertSame(library.images[3], c.state.value.expressions[AvatarExpression.HORROR_NEUTRAL])
    }

    @Test fun batchNeedsConsentAndACloudPortrait() = runTest {
        val privateImage = AvatarImage(byteArrayOf(9))
        val refused = batchController(Store(privateImage), Library(), { error("private ideation") }) { error("private render") }
        refused.initialize(); refused.setConsent(true); refused.prepareHorrorCandidates(privateImage)
        val unconsented = batchController(Store(source), Library(), { error("not consented") }) { error("not consented") }
        unconsented.initialize(); unconsented.prepareHorrorCandidates(source)
        assertFalse(unconsented.state.value.directing)
        assertEquals(AvatarNotice.NONE, refused.state.value.notice)
    }

    @Test fun quotaFailureStopsTheBatchWithoutRetrying() = runTest {
        var drafts = 0
        val c = batchController(Store(source), Library(),
            { drafts++; throw AvatarGenerationException(AvatarNotice.QUOTA_EXCEEDED) }) { error("no render") }
        c.initialize(); c.setConsent(true); c.prepareHorrorCandidates(source)
        // Two calls may already be in flight; no further ones start.
        assertTrue("$drafts calls", drafts in 1..2)
        assertEquals(AvatarNotice.QUOTA_EXCEEDED, c.state.value.notice)
        assertFalse(c.state.value.directing)
    }

    @Test fun concurrentGenericFailureCannotOverwriteBatchStoppingQuotaNotice() = runTest {
        val releaseFirst = CompletableDeferred<Unit>()
        val releaseSecond = CompletableDeferred<Unit>()
        var drafts = 0
        val c = batchController(Store(source), Library(), {
            when (++drafts) {
                1 -> { releaseFirst.await(); throw AvatarGenerationException(AvatarNotice.QUOTA_EXCEEDED) }
                2 -> { releaseSecond.await(); error("late generic failure") }
                else -> error("must not start after quota stop")
            }
        }) { error("no render") }
        c.initialize(); c.setConsent(true)
        val job = launch { c.prepareHorrorCandidates(source) }
        runCurrent()
        assertEquals(2, drafts)
        releaseFirst.complete(Unit)
        runCurrent()
        releaseSecond.complete(Unit)
        job.join()
        assertEquals(2, drafts)
        assertEquals(AvatarNotice.QUOTA_EXCEEDED, c.state.value.notice)
        assertFalse(c.state.value.directing)
    }

    @Test fun withdrawingConsentStopsTheBatchAndKeepsFinishedCandidates() = runTest {
        val library = Library()
        var renders = 0
        val c = batchController(Store(source), library, { description }) {
            if (renders++ == 0) altered else awaitCancellation()
        }
        c.initialize(); c.setConsent(true)
        val runner = DirectedPortraitRunner(backgroundScope) {}
        runner.start(c, source, batch = true); runCurrent()
        assertEquals(1, library.images.size)
        c.setConsent(false); runCurrent()
        assertFalse(runner.active.value)
        assertFalse(c.state.value.directing)
        assertEquals(1, library.images.size)
        assertTrue("$renders renders", renders <= 3)
    }

    @Test fun automaticCandidatesNeedTheExplicitOptionGlitchModeAndAnImageEffect() {
        val on = HorrorOptions(autoPortraits = true, closeUp = true)
        fun allowed(options: HorrorOptions = on, loaded: Boolean = true, demo: Boolean = false,
                    mode: ChatMode = ChatMode.GLITCH, horror: Boolean = true) =
            HorrorEffectsPolicy.autoPortraits(options, loaded, demo, mode, horror)
        assertTrue(allowed())
        assertTrue(allowed(HorrorOptions(autoPortraits = true, outsideFace = true)))
        assertFalse(allowed(HorrorOptions(closeUp = true, outsideFace = true)))
        assertFalse(allowed(HorrorOptions(autoPortraits = true)))
        assertFalse(allowed(loaded = false))
        assertFalse(allowed(demo = true))
        assertFalse(allowed(mode = ChatMode.NORMAL))
        assertFalse(allowed(horror = false))
    }

    @Test fun refusedRequestLeavesNothingRunning() = runTest {
        val c = controller(Store(source), { error("not consented") }) { _, _ -> error("not consented") }
        c.initialize()
        val runner = DirectedPortraitRunner(backgroundScope) {}
        runner.start(c, source); runCurrent()
        assertFalse(runner.active.value)
        assertNull(runner.controller)
    }
}
