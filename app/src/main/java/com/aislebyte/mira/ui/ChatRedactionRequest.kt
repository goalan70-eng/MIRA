package com.aislebyte.mira.ui

import java.text.Normalizer
import java.util.Locale

private val koreanPrivacySubject = Regex("""(?:개인|민감|신상)\s*정보""")
private val koreanPrivateField = Regex("""전화\s*번호|휴대폰\s*번호|이메일|주소|주민등록\s*번호|계좌\s*번호""")
private val koreanImageSubject = Regex("""이미지|사진|스크린\s*샷|첨부""")
private val koreanRedaction = Regex(
    """(?:가려|거려|숨겨|지워|삭제\s*해|(?:마스킹|모자이크|블러|익명화)\s*해)\s*(?:주세요|줘(?:요)?|달라(?:고)?|줄래(?:요)?|줄\s*수\s*있(?:어요|나요|어)|주실\s*수\s*있(?:어요|나요))$|(?:가리기|마스킹|모자이크)$""",
)
private const val ENGLISH_REQUEST_PREFIX = """(?:(?:can|could|would)\s+you\s+)?(?:please\s+)?"""
private const val ENGLISH_MASK_VERB = """(?:redact|mask|hide|blur|cover)"""
private const val ENGLISH_QUALIFIERS = """(?:(?:the|my|a|any|all)\s+)*"""
private const val ENGLISH_PRIVACY_TARGET = """(?:pii|(?:personal|sensitive|private)\s+(?:information|details|data))"""
private const val ENGLISH_FIELD_TARGET = """(?:(?:phone|mobile|account|social security)\s+numbers?|e-?mails?|(?:(?:e-?mail|home|street)\s+)?address(?:es)?)"""
private const val ENGLISH_IMAGE = """(?:image|photo|picture|screenshot|attachment)"""
private const val ENGLISH_IMAGE_LOCATION = """\s+(?:in|on|from)\s+$ENGLISH_QUALIFIERS(?:this\s+)?$ENGLISH_IMAGE"""

private val englishPrivacyRedaction = Regex(
    """${ENGLISH_REQUEST_PREFIX}$ENGLISH_MASK_VERB\s+$ENGLISH_QUALIFIERS$ENGLISH_PRIVACY_TARGET(?:$ENGLISH_IMAGE_LOCATION)?(?:,?\s+please)?""",
)
private val englishImageRedaction = Regex(
    """${ENGLISH_REQUEST_PREFIX}$ENGLISH_MASK_VERB(?:\s+(?:(?:this|the|my)(?:\s+$ENGLISH_IMAGE)?|it|$ENGLISH_QUALIFIERS$ENGLISH_FIELD_TARGET(?:$ENGLISH_IMAGE_LOCATION)?))?(?:,?\s+please)?""",
)
private val englishImageErasure = Regex(
    """${ENGLISH_REQUEST_PREFIX}(?:erase|remove|delete)\s+$ENGLISH_QUALIFIERS(?:$ENGLISH_PRIVACY_TARGET|$ENGLISH_FIELD_TARGET)$ENGLISH_IMAGE_LOCATION(?:,?\s+please)?""",
)

internal fun isChatRedactionRequest(text: String, imageAttached: Boolean): Boolean {
    val request = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        .trim().trimEnd('.', '!', '?', '。', '！', '？').trimEnd()
    if (englishPrivacyRedaction.matches(request)) return true
    if (imageAttached && (englishImageRedaction.matches(request) || englishImageErasure.matches(request))) return true
    val action = koreanRedaction.find(request) ?: return false
    val subject = request.take(action.range.first).trim()
    val refersToImage = koreanImageSubject.containsMatchIn(subject)
    if (action.value.startsWith("지워") || action.value.startsWith("삭제")) {
        // Erasure needs an explicit photo target so chat data deletion remains a separate command.
        return imageAttached && refersToImage
    }
    return koreanPrivacySubject.containsMatchIn(subject) ||
        imageAttached && (subject.isEmpty() || refersToImage || koreanPrivateField.containsMatchIn(subject))
}
