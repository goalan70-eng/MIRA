package com.aislebyte.mira.avatar

import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.*
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class AvatarOnboardingTest {
    private val old = AvatarImage(byteArrayOf(99))
    private val preferences = AvatarPreferences(gender=AvatarGender.MAN,mood=AvatarMood.CALM,hair=AvatarHair.LONG,hairColor=AvatarHairColor.SILVER,eyes=AvatarEyes.SHARP,outfit=AvatarOutfit.SMART)
    private class Store(var image: AvatarImage? = null) : AvatarAssetStore {
        var saves=0
        var fail=false
        override suspend fun load()=image
        override suspend fun save(image: AvatarImage) { check(!fail);this.image=image;saves++ }
        override suspend fun clear() { check(!fail);image=null }
    }
    private fun controller(store: Store=Store(), completion:AvatarOnboardingStore=InMemoryAvatarOnboardingStore(), available:()->Boolean={true}, timeout:Long=1000, generate:suspend(AvatarRequest)->AvatarImage={ AvatarImage(byteArrayOf(1)) }) =
        AvatarController(object:AvatarGenerator { override suspend fun generate(request:AvatarRequest)=generate(request) },store,available,timeout,completion)

    @Test fun preferencesProduceThreeDistinctBoundedAppearanceOnlyRequests() {
        val requests=preferences.requests()
        assertEquals(listOf(AvatarVariation.ROUNDED_DAYLIGHT, AvatarVariation.OVAL_STUDIO, AvatarVariation.ANGULAR_EVENING), requests.map { it.variation })
        assertEquals(3, requests.map(AvatarRequest::prompt).distinct().size)
        requests.forEach {
            assertEquals(preferences, it.preferences)
            val prompt = it.prompt()
            assertTrue(prompt.contains("masculine"))
            assertTrue(prompt.contains("silver"))
            assertTrue(prompt.contains("fictional adult"))
            assertFalse(prompt.contains("memory"))
        }
    }
    @Test fun everyAnswerCanBeChosenWithoutCreatingOversizedRequests() {
        AvatarGender.entries.forEach { gender -> AvatarMood.entries.forEach { mood -> AvatarStyle.entries.forEach { style ->
            AvatarPreferences(gender=gender,mood=mood,style=style).requests().forEach {
                assertTrue(it.prompt().length < 700)
                assertEquals(style, it.preferences.style)
            }
        } } }
    }

    @Test fun lookHasThreeFixedChoicesAndOtherGroupsHaveFiveWithCustomInput() {
        assertEquals(listOf(AvatarGender.WOMAN, AvatarGender.MAN, AvatarGender.ANDROGYNOUS), onboardingGenderChoices)
        val groups: List<List<Enum<*>>> = listOf(
            onboardingMoodChoices,
            onboardingHairChoices,
            onboardingHairColorChoices,
            onboardingEyesChoices,
            onboardingOutfitChoices,
            onboardingStyleChoices,
        )
        groups.forEach { group ->
            assertEquals(5, group.size)
            assertEquals(group.size, group.distinct().size)
            assertEquals("CUSTOM", group.last().name)
            assertTrue(group.none { it.name == "ANY" })
        }
        val maxText = "a".repeat(60)
        val customPrefs = AvatarPreferences(
            gender = AvatarGender.CUSTOM,
            mood = AvatarMood.CUSTOM,
            hair = AvatarHair.CUSTOM,
            hairColor = AvatarHairColor.CUSTOM,
            eyes = AvatarEyes.CUSTOM,
            outfit = AvatarOutfit.CUSTOM,
            style = AvatarStyle.CUSTOM,
            customGender = "warm\nadult",
            customMood = "calm poetic",
            customHair = "wavy bob",
            customHairColor = "deep navy",
            customEyes = "starry",
            customOutfit = "knit coat",
            customStyle = maxText,
        )
        customPrefs.requests().forEach { req ->
            val prompt = req.prompt()
            assertTrue(prompt.length < 700)
            assertTrue(prompt.contains("warm adult"))
            assertTrue(prompt.contains("wavy bob"))
            assertTrue(prompt.contains("deep navy"))
            assertFalse(prompt.contains("\n"))
        }
    }
    @Test fun firstLaunchAsksOnceAndSkippingPersistsWithoutSavingAnImage()=runTest(timeout = 3.seconds) {
        val store=Store();val completion=InMemoryAvatarOnboardingStore();var calls=0
        val subject=controller(store,completion) { calls++;old }
        subject.initialize();assertTrue(subject.state.value.needsOnboarding)
        subject.skipOnboarding();assertFalse(subject.state.value.needsOnboarding)
        val reopened=controller(store,completion);reopened.initialize()
        assertFalse(reopened.state.value.needsOnboarding);assertNull(store.image);assertEquals(0,calls)
    }
    @Test fun existingCustomizedAvatarIsNeverReplacedByFirstLaunch()=runTest(timeout = 3.seconds) {
        val store=Store(old);val subject=controller(store)
        subject.initialize();assertFalse(subject.state.value.needsOnboarding);assertSame(old,subject.state.value.active);assertEquals(0,store.saves)
    }
    @Test fun threeCandidateGenerationRequiresSeparateConsentAndCloudSetup()=runTest(timeout = 3.seconds) {
        var calls=0;val blocked=controller(available={false}) { calls++;old }
        blocked.initialize();blocked.setConsent(true);blocked.generateCandidates(preferences)
        assertEquals(AvatarNotice.SETUP_REQUIRED,blocked.state.value.notice)
        val subject=controller { calls++;old };subject.initialize();subject.generateCandidates(preferences)
        assertEquals(AvatarNotice.CONSENT_REQUIRED,subject.state.value.notice);assertEquals(0,calls)
    }
    @Test fun onlyTheChosenCandidateIsStoredAndReopenedWithoutGeneratingAgain()=runTest(timeout = 3.seconds) {
        val store=Store(old);val completion=InMemoryAvatarOnboardingStore();var calls=0
        val subject=controller(store,completion) { AvatarImage(byteArrayOf((++calls).toByte())) }
        subject.initialize();subject.setConsent(true);subject.generateCandidates(preferences)
        assertEquals(3,calls);assertEquals(3,subject.state.value.candidates.count { it.status==AvatarCandidateStatus.READY })
        assertSame(old,store.image);assertNull(subject.state.value.preview)
        subject.apply();assertEquals(0,store.saves)
        subject.selectCandidate(2);subject.apply()
        assertArrayEquals(byteArrayOf(3),store.image!!.png);assertEquals(1,store.saves)
        assertTrue(completion.completed);assertTrue(subject.state.value.candidates.isEmpty())
        val reopened=controller(store,completion) { error("No automatic generation") };reopened.initialize()
        assertArrayEquals(byteArrayOf(3),reopened.state.value.active!!.png);assertFalse(reopened.state.value.needsOnboarding)
    }
    @Test fun oneFailedCandidateDoesNotRetryOrPreventSelectingASuccessfulOne()=runTest(timeout = 3.seconds) {
        var calls=0;val store=Store();val subject=controller(store) { if (++calls==2) error("synthetic rejection");AvatarImage(byteArrayOf(calls.toByte())) }
        subject.initialize();subject.setConsent(true);subject.generateCandidates(preferences)
        assertEquals(3,calls);assertEquals(2,subject.state.value.candidates.count { it.image!=null })
        subject.selectCandidate(1);assertNull(subject.state.value.preview)
        subject.selectCandidate(0);subject.apply();assertArrayEquals(byteArrayOf(1),store.image!!.png)
    }
    @Test fun cancellationAndConsentWithdrawalDiscardLateBatchResultsAndStopFurtherCalls()=runTest(timeout = 3.seconds) {
        for (withdraw in listOf(false,true)) {
            var calls=0;val started=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
            val subject=controller { calls++;withContext(NonCancellable) { started.complete(Unit);release.await() };old }
            subject.initialize();subject.setConsent(true)
            val job=launch { subject.generateCandidates(preferences) };started.await()
            if (withdraw) subject.setConsent(false) else subject.cancel()
            release.complete(Unit);job.join()
            assertEquals(1,calls);assertTrue(subject.state.value.candidates.isEmpty());assertNull(subject.state.value.preview);assertFalse(subject.state.value.busy)
        }
    }
    @Test fun repeatedGenerateCannotCreateMoreThanThreePaidRequests()=runTest(timeout = 3.seconds) {
        var calls=0;val started=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
        val subject=controller { calls++;if (calls==1) {started.complete(Unit);release.await()};old }
        subject.initialize();subject.setConsent(true)
        val first=launch { subject.generateCandidates(preferences) };started.await()
        subject.generateCandidates(preferences);subject.generate(AvatarRequest(AvatarPreferences(style = AvatarStyle.ANIME)))
        assertEquals(1,calls);release.complete(Unit);first.join();assertEquals(3,calls)
    }
    @Test fun changingAnswersInvalidatesAlreadyGeneratedAndLateCandidates()=runTest(timeout = 3.seconds) {
        val started=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();var calls=0
        val subject=controller { calls++;withContext(NonCancellable) { started.complete(Unit);release.await() };old }
        subject.initialize();subject.setConsent(true)
        val job=launch { subject.generateCandidates(preferences) };started.await()
        val changed=preferences.copy(mood=AvatarMood.BRIGHT)
        subject.updatePreferences(changed);release.complete(Unit);job.join()
        assertEquals(changed,subject.state.value.preferences);assertTrue(subject.state.value.candidates.isEmpty());assertEquals(1,calls)
    }
    @Test fun cloudRevocationDuringGenerationStopsRemainingRequests()=runTest(timeout = 3.seconds) {
        var enabled=true;var calls=0
        val subject=controller(available={enabled}) { calls++;enabled=false;old }
        subject.initialize();subject.setConsent(true);subject.generateCandidates(preferences)
        assertEquals(1,calls);assertEquals(AvatarNotice.SETUP_REQUIRED,subject.state.value.notice)
        assertTrue(subject.state.value.candidates.isEmpty())
    }
    @Test fun timeoutRecoversAfterExactlyThreeAttemptsAndDoesNotOverwriteTheActiveAvatar()=runTest(timeout = 3.seconds) {
        val store=Store(old);var calls=0;val subject=controller(store,timeout=10) { calls++;awaitCancellation() }
        subject.initialize();subject.setConsent(true);subject.generateCandidates(preferences)
        assertEquals(3,calls);assertFalse(subject.state.value.busy);assertSame(old,store.image)
        assertTrue(subject.state.value.candidates.all { it.status==AvatarCandidateStatus.FAILED })
    }
    @Test fun skippingDuringGenerationStopsFurtherCallsAndKeepsTheExistingAvatar()=runTest(timeout = 3.seconds) {
        var calls=0;val started=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val store=Store(old)
        val subject=controller(store) { calls++;withContext(NonCancellable){started.complete(Unit);release.await()};old }
        subject.initialize();subject.setConsent(true)
        val job=launch { subject.generateCandidates(preferences) };started.await();subject.skipOnboarding()
        release.complete(Unit);job.join()
        assertFalse(subject.state.value.needsOnboarding);assertTrue(subject.state.value.candidates.isEmpty());assertSame(old,store.image);assertEquals(1,calls)
    }
    @Test fun failedStorageDoesNotFinishOnboardingOrReplaceTheCurrentAvatar()=runTest(timeout = 3.seconds) {
        val store=Store();val subject=controller(store)
        subject.initialize();subject.setConsent(true);subject.generateCandidates(preferences);subject.selectCandidate(1)
        store.fail=true;subject.apply()
        assertTrue(subject.state.value.needsOnboarding);assertNull(subject.state.value.active);assertEquals(AvatarNotice.STORAGE_FAILED,subject.state.value.notice)
        store.fail=false;subject.apply();assertFalse(subject.state.value.needsOnboarding)
    }
    @Test fun returningToDefaultAfterApplyingDoesNotRepeatFirstLaunchQuestions()=runTest(timeout = 3.seconds) {
        val store=Store();val completion=InMemoryAvatarOnboardingStore();val subject=controller(store,completion)
        subject.initialize();subject.setConsent(true);subject.generateCandidates(preferences);subject.selectCandidate(0);subject.apply();subject.reset()
        val reopened=controller(store,completion);reopened.initialize();assertFalse(reopened.state.value.needsOnboarding);assertNull(reopened.state.value.active)
    }

    @Test fun brokenCompletionPreferencesCannotHideAnExistingSelectedPortrait()=runTest(timeout=3.seconds) {
        val broken=object:AvatarOnboardingStore { override suspend fun read():Boolean=error("synthetic settings failure");override suspend fun write(completed:Boolean)=Unit }
        val subject=controller(Store(old),broken);subject.initialize()
        assertTrue(subject.state.value.loaded);assertSame(old,subject.state.value.active);assertFalse(subject.state.value.needsOnboarding)
    }
    @Test fun skippingWithFailedCompletionStorageKeepsTheQuestionnaireAvailable()=runTest(timeout=3.seconds) {
        val broken=object:AvatarOnboardingStore { override suspend fun read()=false;override suspend fun write(completed:Boolean):Unit=error("synthetic settings failure") }
        val subject=controller(completion=broken);subject.initialize();subject.skipOnboarding()
        assertTrue(subject.state.value.needsOnboarding);assertEquals(AvatarNotice.STORAGE_FAILED,subject.state.value.notice)
    }

    @Test fun cancellingAnIdleQuestionnaireDoesNotClaimThatGenerationWasStopped()=runTest(timeout=3.seconds) {
        val subject=controller();subject.initialize();subject.cancel()
        assertEquals(AvatarNotice.NONE,subject.state.value.notice);assertTrue(subject.state.value.needsOnboarding)
    }
    @Test fun backgroundCancellationKeepsCompletedCandidatesAndTheSelectionInMemory()=runTest(timeout=3.seconds) {
        var calls=0;val store=Store();val subject=controller(store) { AvatarImage(byteArrayOf((++calls).toByte())) }
        subject.initialize();subject.setConsent(true);subject.generateCandidates(preferences);subject.selectCandidate(2)
        subject.cancel(preserveCompleted=true)
        assertEquals(3,subject.state.value.candidates.size);assertEquals(2,subject.state.value.selectedCandidate)
        assertEquals(AvatarNotice.NONE,subject.state.value.notice);subject.apply();assertArrayEquals(byteArrayOf(3),store.image!!.png)
        assertEquals(3,calls)
    }
    @Test fun backgroundCancellationKeepsReadyPartialCandidatesButInvalidatesTheInflightResponse()=runTest(timeout=3.seconds) {
        var calls=0;val started=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>();val store=Store()
        val subject=controller(store) { calls++;if(calls==2) withContext(NonCancellable) { started.complete(Unit);release.await() };AvatarImage(byteArrayOf(calls.toByte())) }
        subject.initialize();subject.setConsent(true)
        val job=launch { subject.generateCandidates(preferences) };started.await();subject.cancel(preserveCompleted=true)
        release.complete(Unit);job.join()
        assertEquals(2,calls);assertFalse(subject.state.value.busy)
        assertEquals(1,subject.state.value.candidates.count { it.status==AvatarCandidateStatus.READY })
        subject.selectCandidate(0);subject.apply();assertArrayEquals(byteArrayOf(1),store.image!!.png)
    }

    @Test fun failedLoadingMustStayRecoverableAfterConsentAndNavigationChanges()=runTest(timeout=3.seconds) {
        val subject=AvatarController(object:AvatarGenerator {override suspend fun generate(request:AvatarRequest):AvatarImage=error("No model call")},object:AvatarAssetStore {
            override suspend fun load():AvatarImage?=error("synthetic read failure")
            override suspend fun save(image:AvatarImage)=Unit
            override suspend fun clear()=Unit
        },{false})
        subject.initialize();subject.setConsent(true);subject.setQuestionStep(0)
        subject.updatePreferences(AvatarPreferences(mood=AvatarMood.BRIGHT));subject.cancel()
        assertFalse(subject.state.value.loaded);assertEquals(AvatarNotice.STORAGE_FAILED,subject.state.value.notice)
    }

    @Test fun fatalCloudErrorsStopRemainingCandidateCallsAndSurfaceExactReason() = runTest(timeout = 3.seconds) {
        for (fatal in listOf(AvatarNotice.OFFLINE, AvatarNotice.AUTH_FAILED, AvatarNotice.QUOTA_EXCEEDED, AvatarNotice.SETUP_REQUIRED)) {
            var calls = 0
            val subject = controller {
                calls++
                throw AvatarGenerationException(fatal)
            }
            subject.initialize()
            subject.setConsent(true)
            subject.generateCandidates(preferences)
            assertEquals("Fatal $fatal must not waste extra requests", 1, calls)
            assertFalse(subject.state.value.busy)
            assertEquals(fatal, subject.state.value.notice)
            assertEquals(3, subject.state.value.candidates.size)
            assertTrue(subject.state.value.candidates.all { it.status == AvatarCandidateStatus.FAILED })
        }
    }

    @Test fun perCandidateSafetyBlockStillAllowsRemainingCandidatesToSucceed() = runTest(timeout = 3.seconds) {
        var calls = 0
        val subject = controller {
            if (++calls == 1) throw AvatarGenerationException(AvatarNotice.BLOCKED)
            AvatarImage(byteArrayOf(calls.toByte()))
        }
        subject.initialize()
        subject.setConsent(true)
        subject.generateCandidates(preferences)
        assertEquals(3, calls)
        assertEquals(AvatarNotice.BLOCKED, subject.state.value.notice)
        assertEquals(2, subject.state.value.candidates.count { it.status == AvatarCandidateStatus.READY })
    }

    @Test fun firebaseExceptionClassificationMapsQuotaAuthOfflineAndSafetyCleanly() {
        assertEquals(AvatarNotice.QUOTA_EXCEEDED, classifyAvatarFailure(AvatarGenerationException(AvatarNotice.QUOTA_EXCEEDED)))
        assertEquals(AvatarNotice.OFFLINE, classifyAvatarFailure(java.io.IOException("network down")))
        assertEquals(AvatarNotice.OFFLINE, classifyAvatarFailure(RuntimeException("wrapped", java.io.IOException("socket closed"))))
        assertEquals(AvatarNotice.GENERATION_FAILED, classifyAvatarFailure(IllegalStateException("generic")))
        assertEquals(AvatarNotice.AUTH_FAILED, classifyFirebaseMessage("403 App Check token invalid"))
        assertEquals(AvatarNotice.QUOTA_EXCEEDED, classifyFirebaseMessage("429 RESOURCE_EXHAUSTED billing"))
        assertEquals(AvatarNotice.BLOCKED, classifyFirebaseMessage("Response blocked by safety policy"))
        assertEquals(AvatarNotice.SETUP_REQUIRED, classifyFirebaseMessage("404 model not found"))
        assertEquals(AvatarNotice.GENERATION_FAILED, classifyFirebaseMessage("unexpected internal error"))
    }
}
