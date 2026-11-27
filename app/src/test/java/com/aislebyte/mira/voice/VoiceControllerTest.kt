package com.aislebyte.mira.voice

import com.aislebyte.core.*
import com.aislebyte.mira.diagnostics.SampleOutcome
import com.aislebyte.mira.diagnostics.SamplePlayback
import com.aislebyte.mira.diagnostics.playFixedSample
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceControllerTest {
    private class Input : LocalSpeechInput {
        var available = true; var ready = true; var starts = 0; var cancels = 0; var closes = 0
        val callbacks = mutableListOf<(VoiceInputEvent) -> Unit>()
        override fun serviceAvailable() = available
        override suspend fun supports(language: Language) = ready
        override fun start(language: Language, emit: (VoiceInputEvent) -> Unit): Boolean { starts++; callbacks += emit; return ready }
        override fun cancel() { cancels++ }
        override fun close() { closes++ }
    }
    private class Output : LocalSpeechOutput {
        var ready = true; var speaks = 0; var stops = 0; var closes = 0; var prepareGate: CompletableDeferred<Boolean>? = null
        val prepared = mutableListOf<Language>(); val texts = mutableListOf<String>(); val callbacks = mutableListOf<(VoiceOutputEvent) -> Unit>()
        var prepareDelayMs = 0L
        override suspend fun prepareEngine(language: Language): Boolean { prepared += language; delay(prepareDelayMs); return prepareGate?.let { withContext(NonCancellable) { it.await() } } ?: ready }
        override fun speak(text: String, utteranceId: String, emit: (VoiceOutputEvent) -> Unit): Boolean { speaks++; texts += text; callbacks += emit; return ready }
        override fun stop() { stops++ }
        override fun close() { closes++ }
    }
    @Test fun sampleRecordsFirstSignalsAndTheStageReachedAtTimeout() = runTest {
        for (stage in 0..3) {
            val output = Output()
            val reports = mutableListOf<SamplePlayback>()
            val job = launch { playFixedSample(output, Language.KO, { testScheduler.currentTime }, reports::add) }
            runCurrent()
            val emit = output.callbacks.single()
            advanceTimeBy(50)
            if (stage >= 1) emit(VoiceOutputEvent.AudioGenerated(12))
            advanceTimeBy(70)
            if (stage >= 2) {
                emit(VoiceOutputEvent.Started)
                emit(VoiceOutputEvent.AudioGenerated(8))
            }
            advanceTimeBy(80)
            if (stage == 3) emit(VoiceOutputEvent.Finished)
            advanceUntilIdle()
            job.join()
            val result = reports.last()
            assertEquals(if (stage == 3) SampleOutcome.Completed else SampleOutcome.TimedOut, result.outcome)
            assertEquals(if (stage >= 1) 50L else null, result.firstAudioMs)
            assertEquals(if (stage >= 2) 120L else null, result.startedMs)
            assertEquals(if (stage == 3) 200L else null, result.finishedMs)
            emit(VoiceOutputEvent.Finished)
            assertEquals(result, reports.last())
        }
    }

    private val active = VoiceEnvironment(foreground = true, loaded = true)
    private class Fixture(val controller: VoiceController, val input: Input, val output: Output)
    private fun TestScope.fixture(permission: () -> Boolean = { true }, current: (VoiceEnvironment) -> Boolean = { true }, readable: (String, String) -> Boolean = { _, _ -> true }): Fixture {
        val input = Input(); val output = Output()
        val controller = VoiceController(input, output, backgroundScope, permission, current, readable, { testScheduler.currentTime }, 1000, 1000)
        controller.sync(active)
        return Fixture(controller, input, output)
    }
    private fun TestScope.enable(f: Fixture) { f.controller.setEnabled(true); runCurrent(); assertTrue(f.controller.state.value.enabled) }

    @Test fun horrorDeliveryHoldsTheClosedMouthBetweenTheTwoOriginalSentences() = runTest {
        val line = "잠깐만. 웃음은 그쳤는데 입꼬리가 안 내려가."
        val f = fixture(readable = { id, text -> id == "accepted" && text == line })
        enable(f)
        f.controller.speak("accepted", line, SceneDelivery.HESITANT)
        assertEquals(listOf("잠깐만."), f.output.texts)
        val head = f.output.callbacks.single()
        head(VoiceOutputEvent.Started)
        head(VoiceOutputEvent.Finished)
        assertTrue(f.controller.state.value.performancePause)
        assertEquals(0f, f.controller.state.value.mouthOpen)
        advanceTimeBy(849); runCurrent()
        assertEquals(1, f.output.speaks)
        advanceTimeBy(1); runCurrent()
        assertEquals(listOf("잠깐만.", "웃음은 그쳤는데 입꼬리가 안 내려가."), f.output.texts)
        assertFalse(f.controller.state.value.performancePause)
        head(VoiceOutputEvent.Failed)
        val tail = f.output.callbacks.last()
        tail(VoiceOutputEvent.Started)
        assertEquals("accepted", f.controller.state.value.speakingMessageId)
        tail(VoiceOutputEvent.Finished)
        assertEquals(VoicePhase.IDLE, f.controller.state.value.phase)
    }

    @Test fun withdrawingOrStoppingDuringSilenceDiscardsTheSecondSentence() = runTest {
        for (withdraw in listOf(false, true)) {
            var allowed = true
            val f = fixture(readable = { _, _ -> allowed })
            enable(f)
            f.controller.speak("id", "One moment. My smile stayed.", SceneDelivery.BRIGHT)
            f.output.callbacks.single()(VoiceOutputEvent.Finished)
            if (withdraw) allowed = false else f.controller.stop()
            advanceTimeBy(500); runCurrent()
            assertEquals(listOf("One moment."), f.output.texts)
            assertFalse(f.controller.state.value.performancePause)
            assertEquals(VoicePhase.IDLE, f.controller.state.value.phase)
        }
    }

    @Test fun ordinaryAndSingleSentenceReadsRemainContinuous() = runTest {
        val f = fixture(); enable(f)
        f.controller.speak("id", "One. Two.")
        f.output.callbacks.last()(VoiceOutputEvent.Finished)
        f.controller.speak("id", "온도는 3.5도야.", SceneDelivery.DEADPAN)
        f.output.callbacks.last()(VoiceOutputEvent.Finished)
        assertEquals(listOf("One. Two.", "온도는 3.5도야."), f.output.texts)
        assertFalse(f.controller.state.value.performancePause)
    }

    @Test fun slowOfflineVoiceBecomesReadyWithinTheInitializationBudget() = runTest {
        val f = fixture()
        f.output.prepareDelayMs = 7000
        enable(f)
        advanceTimeBy(6001)
        assertTrue(f.controller.state.value.checking)
        advanceTimeBy(1000)
        runCurrent()
        assertTrue(f.controller.state.value.ttsReady)
        assertFalse(f.controller.state.value.ttsTimedOut)
    }

    @Test fun readinessTimeoutCanBeRetriedAndDiffersFromAnUnavailableVoice() = runTest {
        val f = fixture()
        f.output.prepareDelayMs = 11000
        enable(f)
        advanceTimeBy(10001)
        runCurrent()
        assertTrue(f.controller.state.value.ttsTimedOut)
        assertFalse(f.controller.state.value.ttsReady)
        f.output.prepareDelayMs = 0
        f.output.ready = false
        f.controller.refresh()
        runCurrent()
        assertFalse(f.controller.state.value.ttsTimedOut)
        assertFalse(f.controller.state.value.ttsReady)
        assertFalse(f.controller.state.value.checking)
        assertEquals(0, f.output.speaks)
    }

    @Test fun defaultsOffAndDoesNotStartSpeechOrMic() = runTest {
        val f = fixture(); f.controller.listen(); f.controller.speak("reply", "합성 답변")
        assertFalse(f.controller.state.value.enabled); assertEquals(0, f.input.starts); assertEquals(0, f.output.speaks)
    }
    @Test fun enablingOnlyChecksCapabilitiesAndNeverRecordsOrPlays() = runTest {
        val f = fixture(); enable(f)
        assertTrue(f.controller.state.value.sttReady); assertTrue(f.controller.state.value.ttsReady)
        assertEquals(0, f.input.starts); assertEquals(0, f.output.speaks); assertFalse(f.controller.state.value.autoRead)
    }
    @Test fun reopeningRestartsAnInterruptedReadinessCheck() = runTest {
        val f = fixture()
        val interrupted = CompletableDeferred<Boolean>()
        f.output.prepareGate = interrupted
        enable(f)
        assertTrue(f.controller.state.value.checking)

        f.controller.stop()
        assertFalse(f.controller.state.value.checking)
        f.output.prepareGate = null
        f.controller.ensureReadiness()
        runCurrent()
        interrupted.complete(false)
        runCurrent()

        assertTrue(f.controller.state.value.sttReady)
        assertTrue(f.controller.state.value.ttsReady)
        assertEquals(0, f.input.starts)
        assertEquals(0, f.output.speaks)
    }

    @Test fun reopeningDoesNotRepeatACompletedUnavailableCheck() = runTest {
        val f = fixture()
        f.input.ready = false
        f.output.ready = false
        enable(f)
        f.controller.stop()

        f.controller.ensureReadiness()
        runCurrent()

        assertEquals(listOf(Language.KO), f.output.prepared)
        assertFalse(f.controller.state.value.checking)
        assertFalse(f.controller.state.value.sttReady)
        assertFalse(f.controller.state.value.ttsReady)
    }

    @Test fun openingTheVoicePanelDoesNotInterruptPlayback() = runTest {
        val f = fixture()
        enable(f)
        f.controller.speak("reply", "답변")
        f.output.callbacks.last()(VoiceOutputEvent.Started)
        val stops = f.output.stops

        f.controller.ensureReadiness()
        runCurrent()

        assertEquals(VoicePhase.SPEAKING, f.controller.state.value.phase)
        assertEquals(stops, f.output.stops)
        assertEquals(listOf(Language.KO), f.output.prepared)
    }

    @Test fun permissionDenialCannotOpenTheMicrophone() = runTest {
        val f = fixture(permission = { false }); enable(f); f.controller.listen()
        assertEquals(0, f.input.starts); assertEquals(VoiceNotice.PERMISSION_REQUIRED, f.controller.state.value.notice)
    }
    @Test fun missingLocalServiceNeverUsesAnotherRecognizer() = runTest {
        val f = fixture(); f.input.available = false; enable(f); f.controller.listen()
        assertFalse(f.controller.state.value.sttReady); assertEquals(0, f.input.starts)
    }
    @Test fun finalTranscriptRequiresExplicitConsumptionAndIgnoresDuplicateResults() = runTest {
        val f = fixture(); enable(f); f.controller.listen(); assertEquals(1, f.input.starts)
        f.input.callbacks.single()(VoiceInputEvent.EndOfSpeech)
        assertEquals(VoicePhase.RECOGNIZING, f.controller.state.value.phase)
        f.input.callbacks.single()(VoiceInputEvent.Result("합성 발언"))
        assertEquals("합성 발언", f.controller.state.value.transcript)
        f.input.callbacks.single()(VoiceInputEvent.Result("중복 지연 발언"))
        assertEquals("합성 발언", f.controller.takeTranscript()); assertNull(f.controller.takeTranscript())
    }
    @Test fun oldRecognizerCannotOverwriteANewTurn() = runTest {
        val f = fixture(); enable(f); f.controller.listen(); val old = f.input.callbacks.last()
        f.controller.stop(); f.controller.listen(); old(VoiceInputEvent.Result("오래된 발언"))
        assertEquals(VoicePhase.LISTENING, f.controller.state.value.phase); assertNull(f.controller.state.value.transcript)
        f.input.callbacks.last()(VoiceInputEvent.Result("새 발언")); assertEquals("새 발언", f.controller.takeTranscript())
    }
    @Test fun importingSpeechPreservesTheDraftAndConsumesOnlyOnce() = runTest {
        val f = fixture(); enable(f); f.controller.listen()
        f.input.callbacks.last()(VoiceInputEvent.Result("음성으로 덧붙인 내용"))
        assertEquals("작성 중인 문장\n음성으로 덧붙인 내용", f.controller.takeTranscript("작성 중인 문장"))
        assertNull(f.controller.takeTranscript("작성 중인 문장"))
    }
    @Test fun aFullDraftDoesNotConsumeOrTruncateTheTranscript() = runTest {
        val f = fixture(); enable(f); f.controller.listen()
        f.input.callbacks.last()(VoiceInputEvent.Result("추가"))
        assertNull(f.controller.takeTranscript("가".repeat(999)))
        assertEquals("추가", f.controller.state.value.transcript)
        assertEquals("나".repeat(997) + "\n추가", f.controller.takeTranscript("나".repeat(997)))
    }
    @Test fun microphoneWithdrawalDuringRecognitionStopsAndDiscardsText() = runTest {
        var granted = true; val f = fixture(permission = { granted }); enable(f); f.controller.listen()
        granted = false; advanceTimeBy(100); runCurrent()
        assertEquals(VoicePhase.IDLE, f.controller.state.value.phase)
        f.input.callbacks.last()(VoiceInputEvent.Result("철회 뒤 발언")); assertNull(f.controller.state.value.transcript)
    }
    @Test fun currentRevisionGuardWorksBeforeTheUiSyncArrives() = runTest {
        var matches = true; val f = fixture(current = { matches }); enable(f); f.controller.listen()
        matches = false; f.input.callbacks.last()(VoiceInputEvent.Result("변경 전 발언"))
        assertNull(f.controller.state.value.transcript); assertEquals(VoicePhase.IDLE, f.controller.state.value.phase)
    }
    @Test fun backgroundStopsVoiceAndDoesNotRestartListeningOnReturn() = runTest {
        val f = fixture(); enable(f); f.controller.listen(); f.controller.sync(active.copy(foreground = false))
        assertEquals(VoicePhase.IDLE, f.controller.state.value.phase); assertNull(f.controller.state.value.transcript)
        f.controller.sync(active); runCurrent(); assertEquals(1, f.input.starts)
    }
    @Test fun recordingHasAHardTimeout() = runTest {
        val f = fixture(); enable(f); f.controller.listen(); advanceTimeBy(1001); runCurrent()
        assertEquals(VoicePhase.IDLE, f.controller.state.value.phase); assertEquals(VoiceNotice.TIMED_OUT, f.controller.state.value.notice)
    }
    @Test fun onlyStillCanonicalMiraTextCanBeRead() = runTest {
        val f = fixture(readable = { id, text -> id == "good" && text == "저장 원문" }); enable(f)
        f.controller.speak("bad", "변조 표시"); assertEquals(0, f.output.speaks)
        f.controller.speak("good", "저장 원문"); assertEquals(listOf("저장 원문"), f.output.texts)
    }
    @Test fun ttsPlaybackDrivesAndClosesTheMouth() = runTest {
        val f = fixture(); enable(f); f.controller.speak("reply", "합성 답변")
        assertEquals(0f, f.controller.state.value.mouthOpen)
        f.output.callbacks.last()(VoiceOutputEvent.Started); advanceTimeBy(120); runCurrent()
        assertEquals(VoicePhase.SPEAKING, f.controller.state.value.phase); assertTrue(f.controller.state.value.mouthOpen > 0f)
        f.output.callbacks.last()(VoiceOutputEvent.Range(0, 2)); f.output.callbacks.last()(VoiceOutputEvent.Finished)
        assertEquals(VoicePhase.IDLE, f.controller.state.value.phase); assertEquals(0f, f.controller.state.value.mouthOpen)
    }
    @Test fun staleTtsCallbacksCannotStopOrAnimateANewerUtterance() = runTest {
        val f = fixture(); enable(f); f.controller.speak("first", "첫째"); val old = f.output.callbacks.last()
        f.controller.speak("second", "둘째"); f.output.callbacks.last()(VoiceOutputEvent.Started)
        old(VoiceOutputEvent.Finished); old(VoiceOutputEvent.Range(0, 1))
        assertEquals("second", f.controller.state.value.speakingMessageId); assertEquals(VoicePhase.SPEAKING, f.controller.state.value.phase)
    }
    @Test fun languageChangeStopsSpeechAndRefreshesTheLocalVoice() = runTest {
        val f = fixture(); enable(f); f.controller.speak("reply", "합성 답변"); f.controller.sync(active.copy(language = Language.EN)); runCurrent()
        assertEquals(VoicePhase.IDLE, f.controller.state.value.phase); assertEquals(Language.EN, f.output.prepared.last())
    }
    @Test fun aLatePreparationCannotReenableWithdrawnVoiceConsent() = runTest {
        val f = fixture(); f.output.prepareGate = CompletableDeferred(); f.controller.setEnabled(true); runCurrent()
        f.controller.setEnabled(false); f.output.prepareGate!!.complete(true); runCurrent()
        assertFalse(f.controller.state.value.enabled); assertFalse(f.controller.state.value.ttsReady); assertFalse(f.controller.state.value.autoRead)
    }
    @Test fun audioPlaybackHasAHardTimeout() = runTest {
        val f = fixture(); enable(f); f.controller.speak("reply", "합성 답변"); f.output.callbacks.last()(VoiceOutputEvent.Started)
        advanceTimeBy(1001); runCurrent(); assertEquals(VoicePhase.IDLE, f.controller.state.value.phase)
        assertEquals(VoiceNotice.TIMED_OUT, f.controller.state.value.notice); assertEquals(0f, f.controller.state.value.mouthOpen)
    }
    @Test fun disabledConsentClearsDraftAndFutureAutoRead() = runTest {
        val f = fixture(); enable(f); f.controller.setAutoRead(true); f.controller.listen(); f.input.callbacks.last()(VoiceInputEvent.Result("합성 발언"))
        f.controller.setEnabled(false); assertNull(f.controller.state.value.transcript); assertFalse(f.controller.state.value.autoRead)
        f.controller.speak("reply", "답변"); assertEquals(0, f.output.speaks)
    }
    @Test fun oversizedSpeechIsRejectedWithoutSilentlyClippingEvidence() = runTest {
        val f = fixture(); enable(f); f.controller.listen(); f.input.callbacks.last()(VoiceInputEvent.Result("가".repeat(1001)))
        assertNull(f.controller.state.value.transcript); assertEquals(VoiceNotice.TOO_LONG, f.controller.state.value.notice)
        f.controller.speak("reply", "가".repeat(3001)); assertEquals(0, f.output.speaks)
    }
    @Test fun closedControllerCannotReconnectEngines() = runTest {
        val f = fixture(); enable(f); f.controller.close(); f.controller.setEnabled(true); f.controller.listen(); f.controller.speak("reply", "답변")
        assertEquals(1, f.input.closes); assertEquals(1, f.output.closes); assertEquals(0, f.input.starts); assertEquals(0, f.output.speaks)
    }
    @Test fun speakingStopsRecognitionAndListeningStopsPlayback() = runTest {
        val f = fixture(); enable(f); f.controller.listen(); f.controller.speak("reply", "답변")
        assertTrue(f.input.cancels > 0); val stopped = f.output.stops
        f.controller.listen(); assertTrue(f.output.stops > stopped); assertEquals(VoicePhase.LISTENING, f.controller.state.value.phase)
    }
    @Test fun allRevisionChangesDiscardDraftsAndActiveSpeech() = runTest {
        val revisions = listOf(Revision(conversation = 1), Revision(memory = 1), Revision(consent = 1), Revision(stage = 1), Revision(generation = 1))
        for (revision in revisions) {
            val f = fixture(); enable(f); f.controller.listen(); val old = f.input.callbacks.last()
            f.controller.sync(active.copy(revision = revision)); old(VoiceInputEvent.Result("무효화된 발언"))
            assertNull(f.controller.takeTranscript()); assertEquals(VoicePhase.IDLE, f.controller.state.value.phase)
            f.controller.speak("reply", "원문"); val spoken = f.output.callbacks.last()
            f.controller.sync(active); spoken(VoiceOutputEvent.Started)
            assertEquals(VoicePhase.IDLE, f.controller.state.value.phase); assertEquals(0f, f.controller.state.value.mouthOpen)
            f.controller.close()
        }
    }
    @Test fun removedCanonicalReplyStopsPlaybackWithoutWaitingForUiSync() = runTest {
        var canonical = true; val f = fixture(readable = { _, _ -> canonical }); enable(f)
        f.controller.speak("reply", "원문"); f.output.callbacks.last()(VoiceOutputEvent.Started)
        canonical = false; advanceTimeBy(100); runCurrent()
        assertEquals(VoicePhase.IDLE, f.controller.state.value.phase); assertEquals(VoiceNotice.STALE, f.controller.state.value.notice)
    }
    @Test fun permissionGrantRefreshesCapabilitiesButNeverStartsCapture() = runTest {
        var granted = false; val f = fixture(permission = { granted }); enable(f)
        assertFalse(f.controller.state.value.sttReady)
        granted = true; f.controller.refresh(); runCurrent()
        assertTrue(f.controller.state.value.sttReady); assertEquals(0, f.input.starts)
        f.controller.listen(); assertEquals(1, f.input.starts)
    }
}
