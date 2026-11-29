package com.aislebyte.mira.ui

import java.text.Normalizer
import java.util.Locale

internal enum class ChatToolRequest {
    PERSON_PHOTOS, DUPLICATE_PHOTOS, DOCUMENT, APP_SETTINGS, BRIEFING, SHARE_FILTER, PRIVACY, MEMORIES, VOICE, DIAGNOSTICS, APPEARANCE, LANGUAGE,
}

private val indirect = Regex(
    """^(?:["“‘']|(?:만약|가령|예를\s*들어)\s*|(?:if|suppose|imagine|for example)\b|(?:please\s+)?(?:don't|do not|never)\b)""" +
        """|(?:하지|열지|켜지|끄지|바꾸지)\s*마|(?:라고|라는\s*말을)\s*(?:하면|말하|입력하)""",
)
private val koreanDuplicatePhotos = Regex(
    """(?:내\s*)?(?:(?:중복(?:된)?|똑같(?:은|이\s*저장된)|(?:완전히\s*)?같은|동일한)\s*사진(?:들)?|사진\s*중복)(?:을|를)?\s*(?:좀\s*)?""" +
        """(?:(?:정리|삭제|제거|확인|검사)(?:\s*해)?|찾아|보여|지워)(?:\s*(?:줘(?:요)?|주세요|줄래(?:요)?))?""",
)
private val englishDuplicatePhotos = Regex(
    """(?:please\s+)?(?:(?:can|could|would|will)\s+you\s+)?(?:find|show(?:\s+me)?|check\s+for|remove|clean\s+up|delete)\s+""" +
        """(?:(?:my|the)\s+)?(?:exact\s+)?(?:duplicate|identical)\s+(?:photos|pictures|images)(?:,?\s+please)?""",
)
private val documentTopic = Regex("""문서|파일|(?<![a-z0-9])(?:pdf|txt)(?![a-z0-9])|\b(?:documents?|files?|attachments?)\b""")
private val privacyTopic = Regex("""(?:개인|민감|신상)\s*정보|\b(?:pii|(?:personal|sensitive) (?:data|information))\b""")
private const val KO_REVIEW =
    """(?:(?:검토|요약|분석|확인|검사)(?:\s*(?:해\s*)?(?:줘(?:요)?|주세요|줄래(?:요)?|해|해봐|해\s*줄\s*수\s*있(?:어|나요|어요)))?|(?:읽어|봐|살펴봐)\s*(?:줘(?:요)?|주세요|줄래(?:요)?)?)"""
private val requestBoundary = Regex("""[.!?。！？]\s+|[\r\n]+""")
private val documentThenGame = Regex("""(?:요약|검토|분석)\s*(?:하고|해\s*(?:주고|준\s*뒤|준\s*다음))(?=\s|,)""")
private val koreanDocumentAction = Regex("""$KO_REVIEW$""")
private val koreanDocumentHow = Regex(
    """(?:검토|요약|분석)(?:는|를)?\s*(?:어떻게\s*(?:해|하나요|해야\s*해)|하는\s*(?:법|방법)|하고\s*싶어(?:요)?|(?:할|해\s*줄)\s*수\s*있(?:어|어요|나요))$""",
)
private val koreanPrivacyCheck = Regex("""(?:찾아|확인해|알려|검사해)\s*(?:줘(?:요)?|주세요|줄래(?:요)?)$""")
private val koreanAttachedShortRequest = Regex("""(?:(?:핵심\s*(?:내용|요점)|주요\s*내용|이거|이것|그거|첨부(?:한|된)\s*(?:것|거))(?:을|를)?\s*)?$KO_REVIEW""")
private val englishDocumentAction = Regex(
    """^(?:please\s+)?(?:(?:can|could|would|will)\s+you\s+|how\s+(?:do|can)\s+i\s+)?""" +
        """(?:review|summari[sz]e|read|analy[sz]e|check|(?:take a )?look at)\b""",
)
private val englishAttachedShortRequest = Regex(
    """${englishDocumentAction.pattern}(?:\s+(?:it|this|that))?(?:,?\s+please)?""",
)
private val englishPrivacyCheck = Regex(
    """^(?:please\s+)?(?:(?:can|could|would)\s+you\s+)?(?:find|check for|look for|identify|detect)\b""",
)
private val settingsAction = Regex(
    """설정$|관리$|진단$|어디|어떻게|(?:여는|열|바꾸는|끄는|켜는|설정하는)\s*(?:법|방법)|""" +
        """(?:열어|보여|찾아|바꿔|켜|꺼)\s*(?:줘|주세요|줄래)|(?:켜|끄|바꾸|열)려면|""" +
        """^(?:please\s+)?(?:(?:how\s+(?:do|can)\s+i|where\s+(?:is|are|can|do)|can you|could you)\s+|(?:open|show|find|change|enable|disable|turn|manage)\b)""",
)
private val genericSettings = Regex("""설정(?:을)?(?:\s*(?:열어|보여)\s*(?:줘|주세요))?|(?:open|show)(?: the)? settings""")
private val settingsTopics = listOf(
    ChatToolRequest.DIAGNOSTICS to Regex("""(?:기기\s*ai|음성|ai)(?:\s*[·&]\s*음성)?\s*진단|\b(?:voice|speech|ai|on-device(?: ai)?) diagnostics\b"""),
    ChatToolRequest.BRIEFING to Regex("""(?:집중\s*)?알림\s*브리핑|\b(?:focus|notification) briefing\b"""),
    ChatToolRequest.PRIVACY to Regex("""대화\s*(?:저장|기록)|채팅\s*저장|기억\s*(?:저장|회상)|데이터\s*제어|개인정보\s*설정|\b(?:chat (?:saving|history)|memory (?:saving|recall)|data controls|privacy settings)\b"""),
    ChatToolRequest.MEMORIES to Regex("""기억\s*(?:관리|목록)|\b(?:manage (?:my )?memories|memory (?:management|settings)|saved memories)\b"""),
    ChatToolRequest.VOICE to Regex("""음성\s*대화|\bvoice chat\b"""),
    ChatToolRequest.APPEARANCE to Regex("""(?:채팅|대화|미라|mira)(?:의)?\s*(?:글꼴|폰트|배경색|테마)|\b(?:chat (?:font|background|theme)|mira (?:appearance|theme))\b"""),
    ChatToolRequest.LANGUAGE to Regex("""(?:미라|mira|^앱)(?:의)?\s*언어|\b(?:mira|this app) language\b"""),
    ChatToolRequest.APP_SETTINGS to Regex("""(?:미라|mira|^앱)(?:의)?\s*설정|\b(?:mira|this app) settings\b|^app settings\b"""),
)

/** Local navigation only. Callers must keep an attached file out of ordinary dialogue. */
internal fun matchChatToolRequest(text: String, documentAttached: Boolean): ChatToolRequest? {
    val request = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        .trim().trimEnd('.', '!', '?', '。', '！', '？').trimEnd()
    if (request.isEmpty()) return ChatToolRequest.DOCUMENT.takeIf { documentAttached }
    if (indirect.containsMatchIn(request)) return null

    if (com.aislebyte.core.isPocketGameRequest(request)) {
        val clauses = request.split(requestBoundary)
        if (clauses.any { clause -> documentTopic.containsMatchIn(clause) && !indirect.containsMatchIn(clause) &&
                (koreanDocumentAction.containsMatchIn(clause) || englishDocumentAction.containsMatchIn(clause) ||
                    documentThenGame.containsMatchIn(clause)) }) return ChatToolRequest.DOCUMENT
    }
    val explicitDocument = documentTopic.containsMatchIn(request) && (documentAttached ||
        Regex("""문서|pdf|txt|첨부|^(?:이|내|그)\s*파일|\bdocument\b|\battachment\b|\b(?:choose|pick|attach|open) (?:a |the )?file\b""").containsMatchIn(request))
    val privacyCheck = privacyTopic.containsMatchIn(request) &&
        (koreanPrivacyCheck.containsMatchIn(request) || englishPrivacyCheck.containsMatchIn(request))
    if (explicitDocument && (koreanDocumentAction.containsMatchIn(request) ||
            koreanDocumentHow.containsMatchIn(request) || englishDocumentAction.containsMatchIn(request) || privacyCheck)
    ) return ChatToolRequest.DOCUMENT
    if (documentAttached) return ChatToolRequest.DOCUMENT.takeIf {
        koreanAttachedShortRequest.matches(request) || englishAttachedShortRequest.matches(request) || privacyCheck
    }

    if (Regex("""(?:(?:내|제)\s*)?(?:사진|갤러리)(?:들)?(?:에서|\s*속)\s*(?:같은|동일한)\s*(?:사람|인물)(?:을)?\s*(?:찾아|확인해)(?:\s*(?:줘(?:요)?|주세요))?|인물\s*사진\s*(?:정리|찾기|삭제)(?:해\s*(?:줘(?:요)?|주세요))?|(?:please\s+)?(?:find (?:the )?(?:same person|photos of a person) in (?:my |the )?(?:photos|gallery)|clean up person photos|person photo cleanup)""").matches(request)) {
        return ChatToolRequest.PERSON_PHOTOS
    }
    val photoRequest = request.replaceFirst(Regex("""^(?:(?:내|제)\s*)?(?:갤러리|사진첩)에서\s*"""), "")
    if (koreanDuplicatePhotos.matches(photoRequest) || englishDuplicatePhotos.matches(request))
        return ChatToolRequest.DUPLICATE_PHOTOS
    if (Regex("""(?:텍스트|로그)(?:의|에서|에|를|을)?\s*(?:개인정보|민감정보|비밀키)?(?:를|을)?\s*(?:가려|익명화해|마스킹해)\s*(?:줘|주세요)?|(?:redact|mask|anonymize) (?:my |this )?(?:log|logs|text)""").matches(request))
        return ChatToolRequest.SHARE_FILTER
    if (genericSettings.matches(request)) return ChatToolRequest.APP_SETTINGS
    if (!settingsAction.containsMatchIn(request)) return null
    return settingsTopics.firstOrNull { (_, topic) -> topic.containsMatchIn(request) }?.first
}
