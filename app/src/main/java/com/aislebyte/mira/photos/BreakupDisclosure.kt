package com.aislebyte.mira.photos

import java.text.Normalizer
import java.util.Locale

private val quotation = Regex("""“[^”]*”|‘[^’]*’|「[^」]*」|『[^』]*』|"[^"]*"|(?<![\p{L}\p{N}])'[^']+'""")
private val sentence = Regex("""[^.!?。！？\r\n]+[.!?。！？]*""")
private val scenario = Regex(
    """^(?:만약|가령|예를\s*들어|가상|소설|역할극|대사|(?:if|imagine|suppose|pretend|for example|in a story)\b)""",
)

private const val KO_LEAD = """(?:(?:나(?:는|도|는요)?|저(?:는|도)?|내가|제가|우리(?:는)?|사실|오늘(?:\s*아침)?|어제|방금|며칠\s*전에|얼마\s*전에|최근에|결국)\s+)*"""
private const val KO_PARTNER = """(?:(?:내|제|오래\s+만난|오래\s+사귄)\s+)?(?:연인|애인|여자\s*친구|남자\s*친구|여친|남친|파트너|약혼자)"""
private const val KO_ENDING = """(?:어(?:요)?|습니다|다|는데(?:요)?)"""
private val koreanDisclosure = Regex(
    """$KO_LEAD(?:(?:$KO_PARTNER(?:이랑|랑|하고|과|와)\s*)?(?:헤어졌|이별했|결별했)$KO_ENDING|""" +
        """$KO_PARTNER(?:이랑|랑|하고|과|와)\s*(?:관계가\s*)?끝났$KO_ENDING)""",
)

private const val EN_PARTNER = """(?:girlfriend|boyfriend|partner|fianc[eé]e?|significant other)"""
private const val EN_BREAKUP = """(?:(?:just|recently|finally)\s+)?(?:broke up|split up)"""
private const val EN_TIME = """(?:\s+(?:today|yesterday|last night|recently|this morning|this evening|a few days ago))?"""
private val englishDisclosure = Regex(
    """(?:(?:i|we)\s+$EN_BREAKUP(?:\s+with\s+my\s+$EN_PARTNER)?|""" +
        """my\s+$EN_PARTNER(?:\s+and\s+i\s+$EN_BREAKUP|\s+$EN_BREAKUP\s+with\s+me))$EN_TIME""",
)

/** A local suggestion for direct first-person disclosures. It never opens photos itself. */
internal fun isPersonalBreakupDisclosure(text: String): Boolean {
    val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT).trim()
    if (scenario.containsMatchIn(normalized)) return false
    return sentence.findAll(quotation.replace(normalized, " ")).any { match ->
        val clause = match.value.trim()
        if ('?' in clause || '？' in clause || scenario.containsMatchIn(clause)) return@any false
        val statement = clause.trimEnd('.', '!', '。', '！').trimEnd()
        koreanDisclosure.matches(statement) || englishDisclosure.matches(statement)
    }
}
