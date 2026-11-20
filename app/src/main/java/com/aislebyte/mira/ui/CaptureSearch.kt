package com.aislebyte.mira.ui

import java.text.Normalizer
import java.util.Locale

internal data class CaptureHit(val capture: SavedCapture, val line: ScreenshotTextLine)

// All returned text and geometry come directly from the caller's current OCR snapshot.
private fun searchable(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT).trim()

private val sourceMention = Regex("""스크린\s*샷|스샷|캡처|캡쳐|\bscreen[\s-]?shots?\b|\bscreen captures?\b""")
private val lookupRequest = Regex(
    """찾|검색|어디|언제|뭐|무엇|얼마|몇|기억나|알려|확인해|읽어|보여|적혀|였지|였더라|\b(find|search|look up|show|tell|read|where|what|when|which|how much|how many)\b"""
)
private val instructionalRequest = Regex(
    """(?:찍|저장하|저장하는|만드|사용하|사용하는|캡처하|공유하|삭제하|찍는|찍을)\s*(?:는\s*)?(?:방법|법)|(?:어떻게\s*(?:찍|저장|공유|삭제))|\bhow (?:do i|can i|to) (?:take|save|share|delete|make)\b"""
)
private val sourceDefinition = Regex("""(?:스크린\s*샷|캡처|캡쳐)(?:이란|란|가\s*뭐야)|\bwhat (?:is|are) (?:a |an )?(?:screenshots?|screen captures?)\b""")
private val parkedQuestion = Regex(
    """(?:(?:내\s*)?차(?:를|는|가)?\s*어디.{0,12}(?:댔|뒀|세웠|놨|주차)|어디.{0,8}(?:차(?:를)?\s*)?(?:댔|주차했)|주차.{0,8}(?:어디.{0,5}(?:했|였|더라|지)|했더라)|\bwhere (?:did (?:i|we) park(?: (?:my|our) car)?|(?:is|was) my (?:car|parking spot)|(?:did i|have i) (?:leave|park) my car)\b)"""
)
private val personalRecall = Regex(
    """내가|(?:내|우리|제)\s+|였더라|였지|이었지|뭐더라|뭐였|였나|\b(my|our)\b"""
)

private data class CaptureField(val label: Regex, val adjacentValue: Regex, val query: Regex = label)

private val parking = CaptureField(
    Regex("""주차\s*(?:위치|장소|자리|구역|층|칸|번호)|파킹\s*(?:위치|장소)|\bparking(?:\s+(?:location|spot|space|bay|level|stall|zone))?\b|\bparked at\b|주차"""),
    Regex("""(?:(?:지하|지상)\s*\d|(?:[bp]\s*-?\s*\d|\d+\s*층|[a-z]\s*-\s*\d)|\b(?:bay|level|floor|zone|space|spot|stall|garage|lot)\b.{0,15}\d|\d+\s*(?:번|구역|호))"""),
    query = Regex("""주차(?:\s*(?:위치|장소|자리|구역|층|칸|번호))?|파킹(?:\s*(?:장소|위치))?|\b(?:parking(?:\s+(?:location|spot|space|bay|level|stall|zone))?|parked)\b""")
)
private val referenceValue = Regex("""(?=[a-z0-9 -]*\d)[a-z0-9][a-z0-9 -]{2,39}""")
private val booking = CaptureField(
    Regex("""(?:예약|예매)\s*(?:번호|코드)|\b(?:booking|reservation|confirmation)\s*(?:number|no\.?|code|id|reference)\b"""),
    referenceValue
)
private val order = CaptureField(
    Regex("""주문\s*(?:번호|코드)|\border (?:number|id|code|reference)\b"""),
    referenceValue
)
private val wifi = CaptureField(
    Regex("""(?:와이파이|wi[\s-]?fi)\s*(?:비번|암호|비밀번호|password|passcode|key)"""),
    Regex("""\S{4,64}"""),
    query = Regex("""(?:와이파이|wi[\s-]?fi).{0,12}(?:비번|암호|비밀번호|password|passcode|key)""")
)
private val fields = listOf(booking, order, wifi, parking)
private val parkingFee = Regex("""주차\s*(?:료|비|요금)|\bparking\s+(?:fee|rate|cost|price)s?\b""")

private fun questionField(text: String): CaptureField? = fields.firstOrNull { field ->
    if (field == parking) parkedQuestion.containsMatchIn(text) ||
        (parking.query.containsMatchIn(text) && !parkingFee.containsMatchIn(text))
    else field.query.containsMatchIn(text)
}

internal fun isCaptureQuestion(text: String): Boolean {
    val question = searchable(text)
    if (isChatRedactionRequest(question, imageAttached = false) ||
        instructionalRequest.containsMatchIn(question) || sourceDefinition.containsMatchIn(question)) return false
    if (sourceMention.containsMatchIn(question)) return lookupRequest.containsMatchIn(question)
    if (parkedQuestion.containsMatchIn(question)) return true
    return questionField(question) != null &&
        personalRecall.containsMatchIn(question) && lookupRequest.containsMatchIn(question)
}

private val words = Regex("""[\p{L}\p{N}]+""")
private val particles = Regex("""(?:에서|으로|에는|이랑|에게|까지|와|과|을|를|이|가|은|는|의|에)$""")
private val filler = Regex(
    """(?:내|제|제가|우리|내가|저장한|저장된|선택한|찍은|찍어둔|예전에|이전에|지난번(?:에)?|저번(?:에)?|전에|그|좀|에서|속|속에서|중|중에서|위치|어디.*|뭐.*|무엇.*|언제.*|얼마.*|몇.*|찾아.*|찾을|찾는|검색.*|알려.*|확인해.*|보여.*|적혀.*|있어.*|있나.*|읽어.*|부탁해|해줘|더라|더라고|더라구|었더라|더니|었지|던가|더군|하나|다시|please|a|an|the|my|our|me|i|did|do|does|is|was|were|are|what|which|where|when|find|search|for|look|up|show|tell|read|in|from|of|to|on|saved|selected|previously|earlier|can|you)"""
)
private fun terms(text: String): Set<String> = words.findAll(text).map { it.value }
    .filterNot(filler::matches)
    .map { if (it.length > 2) it.replace(particles, "") else it }
    .filter { it.length >= 2 && !filler.matches(it) }.toSet()

private fun containsTerm(text: String, term: String): Boolean =
    words.findAll(text).any { word ->
        word.value == term || (term.any { it in '가'..'힣' } && word.value.contains(term))
    }

private fun canPair(label: ScreenshotTextLine, next: ScreenshotTextLine): Boolean {
    val a = label.bounds
    val b = next.bounds
    if (a == null || b == null) return label.blockIndex == next.blockIndex
    if (!a.hasArea || !b.hasArea) return false
    val height = maxOf(a.bottom - a.top, b.bottom - b.top)
    val sameRow = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top) > height * 0.35f
    val below = b.top >= a.bottom - height * 0.25f && b.top <= a.bottom + height * 1.5f
    val aligned = b.left < a.right + height && b.right > a.left - height
    return (sameRow && b.left >= a.right - height * 0.25f && b.left <= a.right + height * 5) ||
        (below && aligned)
}

private val labelPunctuation = charArrayOf(' ', '\t', ':', '#', '-', '=', '·', '|')
private fun fieldLine(field: CaptureField, lines: List<ScreenshotTextLine>, index: Int): ScreenshotTextLine? {
    val line = lines[index]
    val text = searchable(line.text)
    val match = field.label.find(text) ?: return null
    val suffix = text.substring(match.range.last + 1).trim(*labelPunctuation)
    if (suffix.isNotEmpty()) {
        if (field != parking) return line.takeIf { field.adjacentValue.matches(suffix) }
        // Bare "parking"/"주차" also occurs on fee schedules and instructions.
        val separator = text.getOrNull(match.range.last + 1) in listOf(':', '=')
        val namedPlace = separator && match.value !in setOf("parking", "주차")
        return line.takeIf { namedPlace || field.adjacentValue.containsMatchIn(suffix) }
    }
    val next = lines.getOrNull(index + 1) ?: return null
    val value = searchable(next.text)
    if (!canPair(line, next) || fields.any { it.label.containsMatchIn(value) }) return null
    val valueMatches = if (field == parking) field.adjacentValue.containsMatchIn(value)
        else field.adjacentValue.matches(value)
    return next.takeIf { valueMatches }
}

internal fun findCaptureHits(question: String, entries: List<SavedCapture>): List<CaptureHit> {
    val input = searchable(question)
    val query = sourceMention.replace(input, " ")
    val field = questionField(input)
    val queryTerms = terms(query)
    val qualifiers = if (field != null) {
        // Keep qualifiers such as a merchant name after removing a recognized field request.
        terms(field.query.replace(parkedQuestion.replace(query, " "), " "))
    } else queryTerms
    if (field == null && queryTerms.isEmpty()) return emptyList()
    return entries.flatMap { capture ->
        val title = searchable(capture.name)
        capture.lines.mapIndexedNotNull { index, line ->
            val hit = if (field != null) {
                val found = fieldLine(field, capture.lines, index) ?: return@mapIndexedNotNull null
                val context = title + " " + searchable(line.text) + " " + searchable(found.text)
                found.takeIf { qualifiers.all { containsTerm(context, it) } }
            } else {
                val content = searchable(line.text)
                line.takeIf { queryTerms.any { containsTerm(content, it) } &&
                    queryTerms.all { containsTerm(content, it) || containsTerm(title, it) } }
            }
            hit?.let { CaptureHit(capture, it) }
        }.distinctBy { it.line }
    }
}
