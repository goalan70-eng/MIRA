package com.aislebyte.mira.ui

import com.aislebyte.core.Language
import java.util.Locale

private val hangul = Regex("[가-힣ㄱ-ㅎㅏ-ㅣ]")
private val quotedText = Regex("""(?:‘[^’]*’|“[^”]*”|"[^"]*"|(?<![\p{L}])'[^']*')""")
private val miraInKorean = Regex("""(?<![\p{L}\p{N}])미라(?:야|님)?(?![\p{L}\p{N}])""")
private val englishGreeting = Regex("""^(?:mira[\s,!:.–—-]+)?(?:hello|hey|hi|hiya|howdy|greetings|good\s+(?:morning|afternoon|evening)|nice to meet you|what['’]?s up)\b""")
private val koreanSwitch = Regex(
    """(?:이제(?:부터)?\s*|앞으로\s*)?(한국어|한글|영어|영문)(?:로|으로)\s*(?:(?:대화|이야기|얘기|답변|채팅|말)(?:를|을)?\s*(?:하고\s*싶(?:어(?:요)?|습니다)|해(?:요|\s*(?:줘요?|주세요|주실래요?)?)|하자|할래요?)|(?:바꿔|전환해)\s*(?:줘요?|주세요)?)""",
)
private val englishSwitch = Regex(
    """(?:please\s+)?(?:(?:i(?:'d like| want) to |let's |can (?:we|you) )?(?:chat|talk|speak|reply|respond)(?: to me)? in |(?:i(?:'d like| want) to |let's )?speak |switch(?: (?:the )?language)? to )(korean|english)(?:,? please)?""",
)

private fun normalized(text: String) = text.trim().lowercase(Locale.ROOT).replace('’', '\'')
    .trimEnd('.', '!', '?', '。', '！', '？').trimEnd()

internal fun requestedTerminalLanguage(text: String): Language? {
    val phrase = normalized(text)
    val target = koreanSwitch.matchEntire(phrase)?.groupValues?.get(1)
        ?: englishSwitch.matchEntire(phrase)?.groupValues?.get(1)
    return when (target) {
        "한국어", "한글", "korean" -> Language.KO
        "영어", "영문", "english" -> Language.EN
        else -> null
    }
}

internal fun greetingLanguage(text: String): Language? {
    requestedTerminalLanguage(text)?.let { return it }
    val phrase = normalized(quotedText.replace(text, " "))
    val korean = hangul.containsMatchIn(phrase.replace(miraInKorean, ""))
    val english = englishGreeting.containsMatchIn(phrase.replace(miraInKorean, "").trimStart { it.isWhitespace() || it in ",!:-" })
    return when {
        korean && !english -> Language.KO
        english && !korean -> Language.EN
        else -> null
    }
}
