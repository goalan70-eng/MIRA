package com.aislebyte.mira.ui

import com.aislebyte.core.*

internal class MiraCopy(val ko: Boolean) {
    operator fun invoke(korean: String, english: String) = if (ko) korean else english
    fun memoryCount(count: Int) = invoke("저장된 기억 ${count}개", if (count == 1) "1 saved memory" else "$count saved memories")
    fun stageTitle(stage: Stage) = when (stage) {
        Stage.ASSISTANT -> invoke("첫 만남", "First hello")
        Stage.COMPANION -> invoke("가까워지는 사이", "A little closer")
        Stage.OBSESSION -> invoke("늘 곁에 있는", "Always beside you")
    }
}
internal val Language.nativeName: String
    get() = when (this) {
        Language.KO -> "한국어"
        Language.EN -> "English"
    }

internal fun availabilityLabel(status: Availability, t: MiraCopy): String = when (status) {
    Availability.AVAILABLE -> t("기기 AI가 준비됐어요", "On-device AI is ready")
    Availability.NOT_CONFIGURED -> t("기기 AI 연결이 필요해요", "Set up on-device AI to begin")
    Availability.DOWNLOADABLE -> t("기기 AI를 다운로드해 주세요", "Download your on-device model")
    Availability.DOWNLOADING -> t("기기 AI를 준비하고 있어요", "Preparing on-device AI")
    Availability.UNAVAILABLE -> t("이 기기에서는 체험 모드를 이용해 주세요", "Try demo mode on this device")
    Availability.FAILED -> t("기기 AI 상태를 확인하지 못했어요", "Couldn't check on-device AI")
}
internal fun noticeLabel(notice: Notice, t: MiraCopy): String = when (notice) {
    Notice.READY -> ""
    Notice.LOCAL_UNAVAILABLE -> t("이 기기는 로컬 추론을 지원하지 않아요. 대화는 클라우드로 전송하지 않았어요.", "Local inference isn't supported here. Your dialogue wasn't sent to cloud.")
    Notice.NOT_CONFIGURED -> t("기기 AI 연결을 설정하거나 스크립트 데모를 켜 주세요.", "Set up on-device AI or explicitly enable the scripted demo.")
    Notice.DOWNLOADABLE -> t("모델을 다운로드한 뒤 다시 이야기해 주세요.", "Download the model, then send a new message.")
    Notice.DOWNLOADING -> t("모델 다운로드가 끝나면 이야기할 수 있어요.", "You can chat when the model finishes downloading.")
    Notice.FAILED -> t("요청 또는 저장소를 처리하지 못했어요. 완료된 것으로 기록하지 않았어요.", "The request or storage couldn't be processed. Completion wasn't recorded.")
    Notice.CANCELLED -> t("요청을 취소하고 연출을 멈췄어요.", "Request cancelled. Effects stopped.")
    Notice.STALE -> t("변경 전 상태의 응답은 표시하지 않았어요.", "A response from an older state was discarded.")
    Notice.BUSY -> t("앞선 이야기를 마무리하고 있어요.", "The previous request is still processing.")
    Notice.DUPLICATE -> t("이미 처리한 요청이에요.", "This request was already processed.")
    Notice.INVALID_INPUT -> t("1~1000자 이내로 이야기해 주세요.", "Please enter 1–1000 characters.")
    Notice.SAVED -> t("선택한 발언과 출처를 이 기기에 저장했어요.", "Your selected statement and source were saved locally.")
    Notice.MEMORY_REQUIRES_CONSENT -> t("설정에서 대화 저장과 기억 저장을 먼저 허용해 주세요.", "Enable chat and memory saving in settings first.")
    Notice.INVALID_SOURCE -> t("직접 남긴 유효한 발언만 기억할 수 있어요.", "Only valid statements you made can become memories.")
    Notice.CLOUD_DISABLED -> t("클라우드 서사 요청은 허용되지 않았어요.", "Cloud story requests aren't authorized.")
}
