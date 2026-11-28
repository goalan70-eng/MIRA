package com.aislebyte.mira.avatar

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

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
        assertFalse(c.state.value.busy)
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
        started.await(); c.cancel(); release.complete(Unit); job.join()
        assertSame(old, store.pack)
        assertSame(source, c.state.value.active)
    }
}
