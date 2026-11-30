package com.aislebyte.mira.avatar

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class AvatarActions(
    private val avatarController: AvatarController,
    private val scope: CoroutineScope,
    private val portraits: DirectedPortraitRunner,
) {
    private val avatarState = avatarController.state

    val avatarCloudAvailable get() = avatarController.cloudAvailable
    val avatarExpressionsAvailable get() = avatarController.expressionAvailable
    private val expressionOfferState = MutableStateFlow<AvatarImage?>(null)
    val expressionOffer = expressionOfferState.asStateFlow()
    fun dismissExpressionOffer() { expressionOfferState.value = null }

    internal fun importAvatar(photo: LocalAvatarPreview) {
        if (avatarGeneration?.isActive == true) return
        avatarGeneration = scope.launch {
            avatarController.importPhoto { photo }
        }
    }

    fun generateAvatarExpressions(reference: AvatarImage, targets: List<AvatarExpression>) {
        dismissExpressionOffer()
        if (avatarGeneration?.isActive == true) return
        avatarGeneration = scope.launch { avatarController.generateExpressions(reference, targets) }
    }
    /** Not tied to this screen's scope: it finishes after the user leaves. */
    fun prepareDirectedPortrait(reference: AvatarImage) {
        if (avatarGeneration?.isActive == true) return
        portraits.start(avatarController, reference)
    }
    fun prepareHorrorCandidates(reference: AvatarImage) {
        if (avatarGeneration?.isActive == true) return
        portraits.start(avatarController, reference, batch = true)
    }
    fun cancelDirectedPortrait() = portraits.cancel()
    fun selectHorrorCandidate(index: Int) { scope.launch { avatarController.selectHorrorCandidate(index) } }
    private var avatarGeneration: Job? = null
    val activeJob get() = avatarGeneration
    private var avatarCloudGeneration: Job? = null
    fun setAvatarConsent(allowed: Boolean) {
        if (avatarState.value.consent == allowed) return
        val cloudJob = avatarCloudGeneration
        scope.launch {
            avatarController.setConsent(allowed)
            cloudJob?.cancel()
        }
    }
    fun generateAvatar(request: AvatarRequest) {
        if (avatarGeneration?.isActive == true) return
        avatarGeneration = scope.launch { avatarController.generate(request) }.also { avatarCloudGeneration = it }
    }
    fun updateAvatarPreferences(preferences: AvatarPreferences) { avatarGeneration?.cancel();scope.launch { avatarController.updatePreferences(preferences) } }
    fun setAvatarQuestionStep(step: Int) { avatarGeneration?.cancel();scope.launch { avatarController.setQuestionStep(step) } }
    fun generateAvatarCandidates(preferences: AvatarPreferences) {
        if (avatarGeneration?.isActive == true) return
        avatarGeneration = scope.launch { avatarController.generateCandidates(preferences) }.also { avatarCloudGeneration = it }
    }
    fun selectAvatarCandidate(index: Int) { scope.launch { avatarController.selectCandidate(index) } }
    fun skipAvatarOnboarding() { avatarGeneration?.cancel();scope.launch { avatarController.skipOnboarding() } }
    fun retryAvatarLoad() { scope.launch { avatarController.initialize() } }
    fun applyAvatar() {
        scope.launch {
            avatarController.apply()
        }
    }
    fun resetAvatar() { avatarGeneration?.cancel(); scope.launch { avatarController.reset() } }
    fun cancelAvatar() { avatarGeneration?.cancel(); scope.launch { avatarController.cancel() } }
}
