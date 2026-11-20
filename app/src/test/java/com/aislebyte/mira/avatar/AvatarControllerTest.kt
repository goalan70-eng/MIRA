package com.aislebyte.mira.avatar

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class AvatarControllerTest {
    private val old = AvatarImage(byteArrayOf(1))
    private val generated = AvatarImage(byteArrayOf(2))
    private class Store(var image: AvatarImage? = null) : AvatarAssetStore {
        var fail = false
        override suspend fun load() = image
        override suspend fun save(image: AvatarImage) { check(!fail); this.image = image }
        override suspend fun clear() { check(!fail); image = null }
    }
    private fun request() = AvatarRequest(AvatarPreferences(mood = AvatarMood.CALM, hair = AvatarHair.BOB, hairColor = AvatarHairColor.SILVER))
    private fun controller(store: Store, enabled: Boolean = true, timeout: Long = 1000, generator: suspend (AvatarRequest) -> AvatarImage = { generated }) =
        AvatarController(object : AvatarGenerator { override suspend fun generate(request: AvatarRequest) = generator(request) }, store, { enabled }, timeout)

    @Test fun portraitPromptIncludesOnlySelectedAppearanceOptions() {
        val prompt = request().prompt()
        assertTrue(prompt.contains("fictional adult"))
        assertTrue(prompt.contains("calm"))
        assertTrue(prompt.contains("hair:bob silver"))
        assertTrue(prompt.contains("soft digital illustration"))
        assertFalse(prompt.contains("conversation"))
        assertFalse(prompt.contains("memory"))
    }
    @Test fun cloudBuildAndPermissionAreIndependentAndNeverCallWithoutBoth() = runBlocking {
        var calls = 0; val store = Store(old)
        val disabled = controller(store, enabled = false) { calls++; generated }
        disabled.initialize(); disabled.setConsent(true); disabled.generate(request())
        assertEquals(0, calls); assertEquals(AvatarNotice.SETUP_REQUIRED, disabled.state.value.notice)
        val enabled = controller(store) { calls++; generated }
        enabled.initialize(); enabled.generate(request())
        assertEquals(0, calls); assertEquals(AvatarNotice.CONSENT_REQUIRED, enabled.state.value.notice)
        enabled.setConsent(true); enabled.generate(request()); assertEquals(1, calls)
    }
    @Test fun generationOnlyPreviewsUntilTheUserApplies() = runBlocking {
        val store = Store(old); val controller = controller(store)
        controller.initialize(); controller.setConsent(true); controller.generate(request())
        assertSame(old, store.image); assertSame(old, controller.state.value.active)
        assertSame(generated, controller.state.value.preview)
        controller.apply(); assertSame(generated, store.image); assertSame(generated, controller.state.value.active)
        assertNull(controller.state.value.preview)
    }
    @Test fun failedApplicationPreservesTheExistingAvatarAndCanRetry() = runBlocking {
        val store = Store(old); val controller = controller(store)
        controller.initialize(); controller.setConsent(true); controller.generate(request())
        store.fail = true; controller.apply()
        assertSame(old, store.image); assertSame(old, controller.state.value.active)
        assertEquals(AvatarNotice.STORAGE_FAILED, controller.state.value.notice)
        store.fail = false; controller.apply(); assertSame(generated, store.image)
    }
    @Test(timeout = 3000) fun withdrawingPermissionDiscardsAnUncooperativeLateResponse() = runBlocking {
        val started = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>(); val store = Store(old)
        val controller = controller(store) { withContext(NonCancellable) { started.complete(Unit); release.await() }; generated }
        controller.initialize(); controller.setConsent(true)
        val job = launch { controller.generate(request()) }; started.await()
        controller.setConsent(false); release.complete(Unit); job.join()
        assertNull(controller.state.value.preview); assertFalse(controller.state.value.busy); assertSame(old, store.image)
        controller.apply(); assertSame(old, store.image)
    }
    @Test(timeout = 3000) fun duplicateGenerationCannotStartASecondRequest() = runBlocking {
        var calls = 0; val started = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val controller = controller(Store()) { calls++; started.complete(Unit); release.await(); generated }
        controller.initialize(); controller.setConsent(true)
        val first = launch { controller.generate(request()) }; started.await()
        controller.generate(request()); assertEquals(1, calls)
        release.complete(Unit); first.join(); assertSame(generated, controller.state.value.preview)
    }
    @Test(timeout = 3000) fun resetInvalidatesLateResultsAndReturnsToVector() = runBlocking {
        val store = Store(old); val started = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val controller = controller(store) { started.complete(Unit); release.await(); generated }
        controller.initialize(); controller.setConsent(true)
        val job = launch { controller.generate(request()) }; started.await()
        controller.reset(); release.complete(Unit); job.join()
        assertNull(store.image); assertNull(controller.state.value.active); assertNull(controller.state.value.preview)
    }
    @Test(timeout = 3000) fun cancelledRequestRecoversWithoutReplacingTheActiveAvatar() = runBlocking {
        val started = CompletableDeferred<Unit>(); val store = Store(old)
        val controller = controller(store) { started.complete(Unit); awaitCancellation() }
        controller.initialize(); controller.setConsent(true)
        val job = launch { controller.generate(request()) }; started.await(); job.cancelAndJoin()
        assertFalse(controller.state.value.busy); assertNull(controller.state.value.preview); assertSame(old, store.image)
    }
    @Test fun timeoutAndGenerationFailureKeepTheExistingImage() = runBlocking {
        val store = Store(old)
        val timed = controller(store, timeout = 10) { awaitCancellation() }
        timed.initialize(); timed.setConsent(true); timed.generate(request())
        assertEquals(AvatarNotice.TIMED_OUT, timed.state.value.notice); assertFalse(timed.state.value.busy)
        val failed = controller(store) { error("synthetic provider failure") }
        failed.initialize(); failed.setConsent(true); failed.generate(request())
        assertEquals(AvatarNotice.GENERATION_FAILED, failed.state.value.notice); assertSame(old, store.image)
    }

    @Test fun backgroundPreservesFinishedSinglePreviewUntilApplyOrExplicitCancel() = runBlocking {
        val store = Store(old)
        val controller = controller(store)
        controller.initialize()
        controller.setConsent(true)
        controller.generate(request())
        controller.cancel(preserveCompleted = true)
        assertSame(generated, controller.state.value.preview)
        assertSame(old, store.image)
        controller.apply()
        assertSame(generated, store.image)
        controller.generate(request())
        controller.cancel()
        assertNull(controller.state.value.preview)
    }

    @Test fun changingCloudConsentKeepsAnImportedFaceReadyToApply() = runBlocking {
        val assets = Store(old)
        val controller = controller(assets)
        controller.initialize()
        controller.importPhoto { LocalAvatarPreview(generated, true) }
        controller.setConsent(true)
        assertSame(generated, controller.state.value.localPreview?.image)
        controller.setConsent(false)
        assertSame(generated, controller.state.value.localPreview?.image)
        controller.apply()
        assertSame(generated, assets.image)
    }

    @Test fun importedFaceGetsLocalExpressionsWithCloudDisabledAndWithoutConsent() = runBlocking {
        val assets = Store(old)
        val edits = mutableListOf<Pair<AvatarImage, AvatarExpression>>()
        var saved = emptyMap<AvatarExpression, AvatarImage>()
        var thinkingFails = true
        val expressions = object : AvatarExpressionStore {
            override suspend fun loadExpressions(reference: AvatarImage) = saved
            override suspend fun saveExpressions(reference: AvatarImage, images: Map<AvatarExpression, AvatarImage>) {
                assertSame(generated, reference)
                saved = images
            }
        }
        val controller = AvatarController(
            object : AvatarGenerator { override suspend fun generate(request: AvatarRequest): AvatarImage = error("Unexpected cloud call") },
            assets, { false },
            expressionGenerator = AvatarExpressionGenerator { reference, expression ->
                edits += reference to expression
                if (thinkingFails && expression == AvatarExpression.THINKING) error("Synthetic blocked variant")
                old
            },
            expressionStore = expressions,
        )
        controller.initialize()
        controller.importPhoto { LocalAvatarPreview(generated, true) }
        assertSame(generated, controller.state.value.localPreview?.image)
        assertFalse(controller.state.value.consent)
        assertFalse(controller.cloudAvailable)
        assertTrue(controller.expressionAvailable)
        controller.generateExpressions(generated) // Only an applied avatar can be edited.
        assertTrue(edits.isEmpty())
        assertSame(old, assets.image)
        controller.cancel(preserveCompleted = true)
        controller.apply()
        assertSame(generated, assets.image)
        assertNull(controller.state.value.localPreview)
        assertTrue(edits.isEmpty())
        controller.generateExpressions(old) // A confirmation tied to a previous avatar is stale.
        assertTrue(edits.isEmpty())
        val initialTargets = controller.state.value.expressionTargets
        controller.generateExpressions(generated, initialTargets)
        assertEquals(listOf("SMILE", "NEUTRAL", "THINKING", "HORROR_NEUTRAL"), edits.map { it.second.name })
        assertTrue(edits.all { it.first === generated })
        assertEquals(setOf("SMILE", "NEUTRAL", "HORROR_NEUTRAL"), saved.keys.map { it.name }.toSet())
        assertEquals(saved, controller.state.value.expressions)
        assertSame(generated, assets.image)
        assertFalse(controller.state.value.busy)

        assertEquals(AvatarNotice.GENERATION_FAILED, controller.state.value.expressionNotice)
        edits.clear()
        thinkingFails = false
        controller.generateExpressions(generated, initialTargets)
        assertTrue(edits.isEmpty()) // The earlier confirmation no longer matches the missing expressions.

        controller.generateExpressions(generated, controller.state.value.expressionTargets)
        assertEquals(listOf(AvatarExpression.THINKING), edits.map { it.second })
        assertEquals(4, controller.state.value.expressions.size)
        assertEquals(AvatarNotice.NONE, controller.state.value.expressionNotice)

        edits.clear()
        controller.generateExpressions(generated)
        assertEquals(listOf("SMILE", "NEUTRAL", "THINKING", "HORROR_NEUTRAL"), edits.map { it.second.name })
    }

    @Test(timeout = 3000) fun interruptedExpressionBatchKeepsSavedVariantsAfterReopen() = runBlocking {
        val startedSecond = CompletableDeferred<Unit>()
        val assets = Store(old)
        var saved = emptyMap<AvatarExpression, AvatarImage>()
        val expressions = object : AvatarExpressionStore {
            override suspend fun loadExpressions(reference: AvatarImage) = saved
            override suspend fun saveExpressions(reference: AvatarImage, images: Map<AvatarExpression, AvatarImage>) {
                assertSame(old, reference)
                saved = images
            }
        }
        val baseGenerator = object : AvatarGenerator {
            override suspend fun generate(request: AvatarRequest): AvatarImage = error("Unexpected cloud call")
        }
        val controller = AvatarController(baseGenerator, assets, { true },
            expressionGenerator = AvatarExpressionGenerator { _, expression ->
                if (expression != AvatarExpression.SMILE) {
                    startedSecond.complete(Unit)
                    awaitCancellation()
                }
                generated
            },
            expressionStore = expressions,
        )
        controller.initialize()
        val job = launch { controller.generateExpressions(old) }
        startedSecond.await()
        controller.cancel(preserveCompleted = true)
        job.cancelAndJoin()

        val expected = mapOf(AvatarExpression.SMILE to generated)
        assertEquals(expected, controller.state.value.expressions)
        assertFalse(controller.state.value.busy)
        assertSame(old, assets.image)
        val reopened = AvatarController(baseGenerator, assets, { true }, expressionStore = expressions)
        reopened.initialize()
        assertEquals(expected, reopened.state.value.expressions)
    }

    @Test(timeout = 3000) fun cancellationDuringExpressionSaveKeepsDiskAndStateConsistent() = runBlocking {
        val startedWrite = CompletableDeferred<Unit>()
        val releaseWrite = CompletableDeferred<Unit>()
        val assets = Store(old)
        var saved = emptyMap<AvatarExpression, AvatarImage>()
        var calls = 0
        val expressions = object : AvatarExpressionStore {
            override suspend fun loadExpressions(reference: AvatarImage) = saved
            override suspend fun saveExpressions(reference: AvatarImage, images: Map<AvatarExpression, AvatarImage>) {
                startedWrite.complete(Unit)
                releaseWrite.await()
                saved = images
            }
        }
        val controller = AvatarController(
            object : AvatarGenerator { override suspend fun generate(request: AvatarRequest): AvatarImage = error("Unexpected cloud call") },
            assets, { true }, expressionGenerator = AvatarExpressionGenerator { _, _ ->
                calls++
                generated
            }, expressionStore = expressions,
        )
        controller.initialize()
        val job = launch { controller.generateExpressions(old) }
        startedWrite.await()
        job.cancel()
        releaseWrite.complete(Unit)
        job.join()

        assertEquals(mapOf(AvatarExpression.SMILE to generated), saved)
        assertEquals(saved, controller.state.value.expressions)
        assertEquals(1, calls)
        assertFalse(controller.state.value.busy)
    }

    @Test fun failedExpressionWriteKeepsEarlierCommitsAndStopsRemainingVariants() = runBlocking {
        val assets = Store(old)
        val calls = mutableListOf<AvatarExpression>()
        var saved = emptyMap<AvatarExpression, AvatarImage>()
        val expressions = object : AvatarExpressionStore {
            override suspend fun loadExpressions(reference: AvatarImage) = saved
            override suspend fun saveExpressions(reference: AvatarImage, images: Map<AvatarExpression, AvatarImage>) {
                if (AvatarExpression.NEUTRAL in images) error("Synthetic storage failure")
                saved = images
            }
        }
        val controller = AvatarController(
            object : AvatarGenerator { override suspend fun generate(request: AvatarRequest): AvatarImage = error("Unexpected cloud call") },
            assets, { true }, expressionGenerator = AvatarExpressionGenerator { _, expression ->
                calls += expression
                generated
            }, expressionStore = expressions,
        )
        controller.initialize()
        controller.generateExpressions(old)

        assertEquals(listOf(AvatarExpression.SMILE, AvatarExpression.NEUTRAL), calls)
        assertEquals(mapOf(AvatarExpression.SMILE to generated), saved)
        assertEquals(saved, controller.state.value.expressions)
        assertEquals(AvatarNotice.STORAGE_FAILED, controller.state.value.expressionNotice)
        assertFalse(controller.state.value.busy)
    }

    @Test(timeout = 3000) fun resettingDuringExpressionRequestPreventsMoreCallsAndStaleSave() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val assets = Store(old)
        var calls = 0
        var saves = 0
        val expressions = object : AvatarExpressionStore {
            override suspend fun loadExpressions(reference: AvatarImage) = emptyMap<AvatarExpression, AvatarImage>()
            override suspend fun saveExpressions(reference: AvatarImage, images: Map<AvatarExpression, AvatarImage>) { saves++ }
        }
        val controller = AvatarController(
            object : AvatarGenerator { override suspend fun generate(request: AvatarRequest) = generated },
            assets, { true }, expressionGenerator = AvatarExpressionGenerator { _, _ ->
                calls++
                started.complete(Unit)
                release.await()
                generated
            }, expressionStore = expressions,
        )
        controller.initialize()
        val request = launch { controller.generateExpressions(old) }
        started.await()
        controller.reset()
        release.complete(Unit)
        request.join()
        assertEquals(1, calls)
        assertEquals(0, saves)
        assertNull(controller.state.value.active)
        assertTrue(controller.state.value.expressions.isEmpty())
        assertFalse(controller.state.value.busy)
    }

}
