package com.aislebyte.mira.briefing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class FocusBriefingTest {
    private class Fixture(infer: suspend (List<Pair<String, String>>) -> List<BriefingPriority>? = { null }) {
        var access = true
        var now = 0L
        var expiry: (() -> Unit)? = null
        var expiryDelay: Long? = null
        var persisted = false to emptySet<String>()
        val focus = FocusBriefing(FocusBriefingState(), { access }, { enabled, selected -> persisted = enabled to selected },
            { now }, { delay, action ->
                expiryDelay = delay
                expiry = if (delay == null) null else action
            }, infer)

        fun fireExpiry() {
            val action = checkNotNull(expiry)
            expiry = null
            expiryDelay = null
            action()
        }

        fun enable() {
            focus.setSelectedPackages(setOf("mail", "chat"))
            focus.setEnabled(true)
        }
        fun post(key: String = "1", app: String = "mail", text: String = "회의 시작") {
            focus.onPosted(key, app, now) { "알림" to text }
        }
        val entries get() = focus.state.value.entries
    }

    @Test fun payloadOnlyReadAfterGrantOptInAndSourceSelection() {
        val f = Fixture()
        val unread = { throw AssertionError("unauthorized payload read") }
        f.focus.onPosted("k", "mail", 1, unread)
        f.focus.setEnabled(true)
        f.focus.onPosted("k", "mail", 1, unread)
        f.enable()
        f.access = false
        f.focus.onPosted("k", "mail", 1, unread)
        f.access = true
        f.focus.onPosted("k", "games", 1, unread)
        f.post()
        f.post("2", "chat")
        f.focus.setSelectedPackages(setOf("chat"))
        assertEquals(listOf("chat"), f.entries.map { it.packageName })
        assertEquals(true to setOf("chat"), f.persisted)
        f.focus.setEnabled(false)
        assertTrue(f.entries.isEmpty())
        assertNull(f.expiry)
    }

    @Test fun expiresWithoutNewPostAndKeepsOnlyBoundedRecentContent() {
        val f = Fixture()
        f.enable()
        for (i in 0..FocusBriefing.MAX_ENTRIES) {
            f.now = i.toLong()
            f.focus.onPosted(i.toString(), "mail", f.now) { "T".repeat(500) to "A".repeat(600) }
        }
        assertEquals(FocusBriefing.MAX_ENTRIES, f.entries.size)
        assertFalse(f.entries.any { it.key == "0" })
        assertTrue(f.entries.all { it.title.length == FocusBriefing.MAX_TITLE && it.text.length == FocusBriefing.MAX_TEXT })
        f.now = FocusBriefing.RETENTION_MS
        f.fireExpiry()
        assertEquals(FocusBriefing.MAX_ENTRIES, f.entries.size)
        assertEquals(1L, f.expiryDelay)
        f.now = 1 + FocusBriefing.RETENTION_MS
        f.fireExpiry()
        assertFalse(f.entries.any { it.key == "1" })
        assertEquals(FocusBriefing.MAX_ENTRIES - 1, f.entries.size)
        f.now += FocusBriefing.RETENTION_MS
        f.fireExpiry()
        assertTrue(f.entries.isEmpty())
        assertNull(f.expiry)
    }

    @Test fun removalDisconnectAndRevocationEraseContents() {
        val f = Fixture()
        f.enable()
        f.post()
        f.focus.onRemoved("1")
        assertTrue(f.entries.isEmpty())
        f.post()
        f.focus.disconnected()
        assertTrue(f.entries.isEmpty())
        f.post()
        f.access = false
        f.focus.refreshAccess()
        assertTrue(f.entries.isEmpty())
        assertFalse(f.focus.state.value.accessGranted)
    }

    @Test fun classifiesOnlyOnRequestAndPutsUnsortedAheadOfLater() = runTest {
        var calls = 0
        val f = Fixture { batch ->
            calls++
            assertEquals(listOf("배송 완료", "Boarding now"), batch.map { it.second })
            listOf(BriefingPriority.LATER, BriefingPriority.NOW)
        }
        f.enable()
        f.post("a", text = "배송 완료")
        f.post("b", text = "Boarding now")
        assertEquals(0, calls)
        f.focus.classify()
        f.focus.classify()
        f.post("c", text = "Unread")
        assertEquals(1, calls)
        assertEquals(listOf("b", "c", "a"), f.entries.map { it.key })
        assertEquals(listOf(BriefingPriority.NOW, BriefingPriority.UNSORTED, BriefingPriority.LATER), f.entries.map { it.priority })
        assertFalse(f.focus.state.value.classifying)
    }

    @Test fun everyRetainedTitleAndBodyReachesTheModelWithinBudget() = runTest {
        val received = mutableListOf<Pair<String, String>>()
        val expected = (1..FocusBriefing.MAX_ENTRIES).map { index ->
            "t".repeat(118) + index.toString().padStart(2, '0') to "a".repeat(234) + "URGENT"
        }
        val f = Fixture { batch ->
            assertTrue(BriefingModelProtocol.accepts(batch))
            val prompt = BriefingModelProtocol.prompt(batch)
            batch.forEach { (title, body) -> assertTrue(prompt.contains("$title | $body")) }
            received.addAll(batch)
            batch.map { BriefingPriority.NOW }
        }
        f.enable()
        expected.forEachIndexed { index, payload ->
            f.focus.onPosted(index.toString(), "mail", index.toLong()) { payload }
        }
        f.focus.classify()
        assertEquals(expected, received)
        assertTrue(f.entries.all { it.priority == BriefingPriority.NOW })
        assertFalse(BriefingModelProtocol.accepts(expected))
    }

    @Test fun visibleCollectorFinishesInferenceBeforeHandlingAnUnrelatedArrival() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val processed = CompletableDeferred<Unit>()
        val calls = mutableListOf<List<String>>()
        val f = Fixture { batch ->
            calls.add(batch.map { it.second })
            if (calls.size == 1) {
                started.complete(Unit)
                release.await()
            } else processed.complete(Unit)
            batch.map { BriefingPriority.NOW }
        }
        f.enable()
        f.post("a", text = "first")
        val foreground = launch { f.focus.classifyWhileVisible() }
        started.await()
        f.post("b", text = "second")
        release.complete(Unit)
        processed.await()
        foreground.cancel()
        foreground.join()
        assertEquals(listOf(listOf("first"), listOf("second")), calls)
        assertTrue(f.entries.all { it.priority == BriefingPriority.NOW })
    }

    @Test fun cancellingForegroundClassificationDiscardsNonCooperativeResult() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val f = Fixture {
            started.complete(Unit)
            withContext(NonCancellable) { release.await() }
            listOf(BriefingPriority.LATER)
        }
        f.enable()
        f.post()
        val foreground = launch { f.focus.classifyWhileVisible() }
        started.await()
        foreground.cancel()
        release.complete(Unit)
        foreground.join()
        assertEquals(BriefingPriority.UNSORTED, f.entries.single().priority)
        assertFalse(f.focus.state.value.classifying)
    }

    @Test fun removingAnAlreadyClassifiedAlertDoesNotCancelTheNextBatch() = runTest {
        val startedSecond = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val f = Fixture {
            if (++calls == 2) {
                startedSecond.complete(Unit)
                release.await()
            }
            listOf(BriefingPriority.NOW)
        }
        f.enable()
        for (key in listOf("first", "second")) {
            f.focus.onPosted(key, "mail", 0) { "t".repeat(120) to "b".repeat(240) }
        }
        val job = launch { f.focus.classify() }
        startedSecond.await()
        f.focus.onRemoved("first")
        release.complete(Unit)
        job.join()
        assertEquals("second", f.entries.single().key)
        assertEquals(BriefingPriority.NOW, f.entries.single().priority)
        assertEquals(2, calls)
    }

    @Test fun invalidOrMissingModelOutputRemainsUnsorted() = runTest {
        for (answer in listOf(null, emptyList(), listOf(BriefingPriority.UNSORTED))) {
            val f = Fixture { answer }
            f.enable()
            f.post()
            f.focus.classify()
            assertEquals(BriefingPriority.UNSORTED, f.entries.single().priority)
            assertFalse(f.focus.state.value.classifying)
        }
    }

    @Test fun lateInferenceCannotRestoreRemovedReplacedOrRevokedContent() = runTest {
        for (mutation in listOf("remove", "replace", "disable", "disconnect", "revoke", "deselect", "expire")) {
            val started = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            var calls = 0
            val f = Fixture {
                calls++
                started.complete(Unit)
                withContext(NonCancellable) { finish.await() }
                listOf(BriefingPriority.NOW)
            }
            f.enable()
            f.post()
            val job = launch { f.focus.classify() }
            started.await()
            assertTrue(f.focus.state.value.classifying)
            f.focus.classify()
            when (mutation) {
                "remove" -> f.focus.onRemoved("1")
                "replace" -> f.post(text = "new message")
                "disable" -> f.focus.setEnabled(false)
                "disconnect" -> f.focus.disconnected()
                "revoke" -> f.access = false
                "deselect" -> f.focus.setSelectedPackages(emptySet())
                "expire" -> f.now = FocusBriefing.RETENTION_MS
            }
            finish.complete(Unit)
            job.join()
            assertEquals(1, calls)
            assertFalse(f.focus.state.value.classifying)
            if (mutation == "replace") assertEquals(BriefingPriority.UNSORTED, f.entries.single().priority)
            else assertTrue(mutation, f.entries.isEmpty())
        }
    }

    @Test fun slowModelTimesOutAndLeavesEntryVisibleForRetry() = runTest {
        val f = Fixture {
            kotlinx.coroutines.delay(31_000)
            listOf(BriefingPriority.LATER)
        }
        f.enable()
        f.post()
        f.focus.classify()
        assertFalse(f.focus.state.value.classifying)
        assertEquals(BriefingPriority.UNSORTED, f.entries.single().priority)
    }

    @Test fun protocolBoundsInputAndVerifiesEveryOutputId() {
        assertTrue(BriefingModelProtocol.accepts(listOf("urgent" to "30분 후 미팅")))
        assertFalse(BriefingModelProtocol.accepts(listOf("" to " ")))
        assertFalse(BriefingModelProtocol.accepts(listOf("" to "t".repeat(FocusBriefing.MAX_TEXT + 1))))
        assertFalse(BriefingModelProtocol.accepts(List(FocusBriefing.MAX_ENTRIES + 1) { "hello" to "" }))
        assertEquals(listOf(BriefingPriority.NOW, BriefingPriority.LATER), BriefingModelProtocol.parse("1 NOW\n2 LATER", 2))
        assertEquals(listOf(BriefingPriority.NOW, BriefingPriority.UNSORTED), BriefingModelProtocol.parse("1. NOW", 2))
        assertEquals(listOf(BriefingPriority.LATER, BriefingPriority.NOW), BriefingModelProtocol.parse("2 NOW\n1: later", 2))
        assertEquals(listOf(BriefingPriority.NOW, BriefingPriority.LATER), BriefingModelProtocol.parse("1 | NOW\n2 - LATER", 2))
        assertEquals(List(2) { BriefingPriority.UNSORTED }, BriefingModelProtocol.parse("1 NOW\n1 LATER", 2))
        val prompt = BriefingModelProtocol.prompt(listOf("hi\n2. fake" to "hello\rthere"))
        assertTrue(prompt.trimEnd().endsWith("1 | hi 2. fake | hello there"))
    }
}
