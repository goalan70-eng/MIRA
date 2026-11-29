package com.aislebyte.mira.ui

import java.text.Normalizer
import java.util.Locale
import java.time.DayOfWeek
import java.time.LocalDate

internal data class CaptureHit(
    val capture: SavedCapture,
    val line: ScreenshotTextLine?,
    val passage: List<ScreenshotTextLine> = listOfNotNull(line),
) {
    val bounds: ScreenshotBounds? get() {
        val boxes = passage.mapNotNull { it.bounds?.takeIf(ScreenshotBounds::hasArea) }
        if (boxes.size != passage.size || boxes.isEmpty()) return null
        return ScreenshotBounds(boxes.minOf { it.left }, boxes.minOf { it.top }, boxes.maxOf { it.right }, boxes.maxOf { it.bottom })
    }
}

// All returned text and geometry come directly from the caller's current OCR snapshot.
private fun searchable(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT).trim()

private val sourceMention = Regex("""스크린\s*샷|스샷|캡처|캡쳐|\bscreen[\s-]?shots?\b|\bscreen captures?\b""")
private val imageMention = Regex("""사진|필기|노트|이미지|\b(?:photos?|photographs?|pictures?|images?|notes?)\b""")
private val imageRecall = Regex("""찍|촬영|보관|저장|선택한|필기|노트|적힌|적혀|쓰인|들어간|있는\s*(?:사진|이미지)|\b(?:took|taken|saved|selected|notes?|containing|with|says?|reads?)\b""")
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
// A booking label can carry a letter-only locator. Status labels are not locators.
private val bookingReferenceValue = Regex(
    """(?:${referenceValue.pattern}|(?!(?:none|null|unknown|pending|cancelled|canceled|confirmed|unavailable|undefined|redacted|missing)$)[a-z]{3,12})"""
)
private val booking = CaptureField(
    Regex("""(?:예약|예매)\s*(?:번호|코드)|\b(?:booking|reservation|confirmation)\s*(?:no\b\.?|(?:number|code|id|reference)\b)"""),
    bookingReferenceValue
)
private val order = CaptureField(
    Regex("""주문\s*(?:번호|코드)|\border\s+(?:no\b\.?|(?:number|id|code|reference)\b)"""),
    referenceValue
)
private val wifi = CaptureField(
    Regex("""(?:와이파이|wi[\s-]?fi)\s*(?:비번|암호|비밀번호|password|passcode|key)"""),
    Regex("""\S{4,64}"""),
    query = Regex("""(?:와이파이|wi[\s-]?fi).{0,12}(?:비번|암호|비밀번호|password|passcode|key)""")
)
private val fields = listOf(booking, order, wifi, parking)
private val parkingFee = Regex("""주차(?:장)?\s*(?:료|비|요금)|\bparking\s+(?:fee|rate|cost|price)s?\b""")

private fun questionField(text: String): CaptureField? = fields.firstOrNull { field ->
    if (field == parking) parkedQuestion.containsMatchIn(text) ||
        (parking.query.containsMatchIn(text) && !parkingFee.containsMatchIn(text))
    else field.query.containsMatchIn(text)
}

internal fun isCaptureQuestion(text: String): Boolean {
    val question = searchable(text)
    if (isChatRedactionRequest(question, imageAttached = false) ||
        instructionalRequest.containsMatchIn(question) || sourceDefinition.containsMatchIn(question)) return false
    if (matchChatToolRequest(question, documentAttached = false) in setOf(ChatToolRequest.PERSON_PHOTOS, ChatToolRequest.DUPLICATE_PHOTOS)) return false
    if (sourceMention.containsMatchIn(question)) return lookupRequest.containsMatchIn(question)
    if (imageMention.containsMatchIn(question) && lookupRequest.containsMatchIn(question) &&
        matchChatToolRequest(question, documentAttached = false) == null &&
        (imageRecall.containsMatchIn(question) || personalRecall.containsMatchIn(question) || capturePeriods.any { it.pattern.containsMatchIn(question) })
    ) return true
    if (parkedQuestion.containsMatchIn(question)) return true
    return questionField(question) != null &&
        personalRecall.containsMatchIn(question) && lookupRequest.containsMatchIn(question)
}

private val words = Regex("""[\p{L}\p{N}]+""")
// Keep identifiers such as A-17 distinct from C-17 when they occur in a query or OCR text.
private val searchWords = Regex("""[a-z]+-[0-9][a-z0-9]*(?:-[a-z0-9]+)*|[\p{L}\p{N}]+""")
private val particles = Regex("""(?:에서|으로|에는|이랑|에게|까지|와|과|을|를|이|가|은|는|의|에)$""")
private val filler = Regex(
    """(?:내|제|제가|우리|내가|저장한|저장된|선택한|찍은|찍어둔|촬영한|촬영된|찍었던|있는|담긴|나오는|적힌|쓰인|예전에|이전에|지난|저번|지난번(?:에)?|저번(?:에)?|전에|그|좀|에서|속|속에서|중|중에서|위치|어디.*|뭐.*|무엇.*|언제.*|얼마.*|몇.*|찾아.*|찾을|찾는|검색.*|알려.*|확인해.*|보여.*|적혀.*|있어.*|있나.*|읽어.*|부탁해|해줘|더라|더라고|더라구|었더라|더니|었지|던가|더군|하나|다시|please|a|an|the|my|our|me|i|did|do|does|is|was|were|are|what|which|where|when|find|search|for|look|up|show|tell|read|in|from|of|to|on|saved|selected|previously|earlier|took|taken|with|containing|that|contains|can|you)"""
)
private fun terms(text: String): Set<String> = searchWords.findAll(text).map { it.value }
    .filterNot(filler::matches)
    .map { if (it.length > 2) it.replace(particles, "") else it }
    .filter { (it.length >= 2 || it.singleOrNull()?.isDigit() == true) && !filler.matches(it) }.toSet()

private fun containsTerm(text: String, term: String): Boolean =
    (if ('-' in term) searchWords else words).findAll(text).any { word ->
        word.value == term || (term.any { it in '가'..'힣' } && word.value.contains(term))
    }

private val labelPunctuation = charArrayOf(' ', '\t', ':', '#', '-', '=', '·', '|')
private fun fieldLine(field: CaptureField, lines: List<ScreenshotTextLine>, index: Int): ScreenshotTextLine? {
    val line = lines[index]
    val text = searchable(line.text)
    val match = field.label.findAll(text).firstOrNull {
        field != parking || !parkingFee.matchesAt(text, it.range.first)
    } ?: return null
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
    if (!areAdjacentScreenshotLines(line, next) || fields.any { it.label.containsMatchIn(value) }) return null
    val valueMatches = if (field == parking) field.adjacentValue.containsMatchIn(value)
        else field.adjacentValue.matches(value)
    return next.takeIf { valueMatches }
}

private data class CapturePeriod(val pattern: Regex, val range: (LocalDate) -> ClosedRange<LocalDate>)

// Korean particles attach to dates, but the first syllable of a noun such as 주문 is not a week.
private fun periodPattern(korean: String, english: String) = Regex(
    """(?<![\p{L}\p{N}])(?:$korean)(?:에는|에도|엔|의|은|는|이|가|에)?(?![\p{L}\p{N}])|$english"""
)

private val capturePeriods = listOf(
    CapturePeriod(periodPattern("""(?:지난|저번)\s*주""", """\blast week(?:['’]s)?\b""")) {
        val monday = it.with(DayOfWeek.MONDAY)
        monday.minusWeeks(1)..monday.minusDays(1)
    },
    CapturePeriod(periodPattern("""이번\s*주""", """\bthis week\b""")) { it.with(DayOfWeek.MONDAY)..it },
    CapturePeriod(periodPattern("""(?:지난|저번)\s*달""", """\blast month\b""")) {
        val first = it.withDayOfMonth(1)
        first.minusMonths(1)..first.minusDays(1)
    },
    CapturePeriod(periodPattern("""이번\s*달""", """\bthis month\b""")) { it.withDayOfMonth(1)..it },
    CapturePeriod(periodPattern("그저께|그제", """\bday before yesterday\b""")) { it.minusDays(2)..it.minusDays(2) },
    CapturePeriod(periodPattern("어제", """\byesterday\b""")) { it.minusDays(1)..it.minusDays(1) },
    CapturePeriod(periodPattern("오늘", """\btoday\b""")) { it..it },
)

private fun capturePeriod(text: String) = capturePeriods.firstOrNull { it.pattern.containsMatchIn(text) }

internal fun captureDateCandidates(question: String, entries: List<SavedCapture>, today: LocalDate): List<SavedCapture> {
    val range = capturePeriod(searchable(question))?.range?.invoke(today) ?: return entries
    return entries.filter { it.capturedOn?.let(range::contains) == true }
}

internal fun findRelatedCaptureHits(
    question: String, terms: List<String>, entries: List<SavedCapture>, today: LocalDate,
): List<CaptureHit> {
    val candidates = captureDateCandidates(question, entries, today)
    return terms.flatMap { findCaptureHits(it, candidates, today) }.filter { it.passage.isNotEmpty() }.distinct()
}

private val formulaTerms = setOf("공식", "수식", "방정식", "formula", "formulas", "equation", "equations")
private val equation = Regex("""[\p{L}\p{N})]\s*[=≈≃∝]\s*[\p{L}\p{N}√(+-]""")
private val bilingualTerms = listOf(setOf("플라즈마", "플라스마", "plasma"), setOf("실험", "experiment", "experiments"), formulaTerms)

private fun matchesKeyword(content: String, term: String): Boolean {
    if (term in formulaTerms && equation.containsMatchIn(content)) return true
    val alternatives = bilingualTerms.firstOrNull { term in it } ?: return containsTerm(content, term)
    return alternatives.any { containsTerm(content, it) }
}

private fun textHits(capture: SavedCapture, queryTerms: Set<String>): List<CaptureHit> {
    val title = searchable(capture.name)
    val titleTerms = queryTerms.filterTo(mutableSetOf()) { matchesKeyword(title, it) }
    val lines = capture.lines
    val matched = lines.map { line ->
        val content = searchable(line.text)
        queryTerms.filterTo(mutableSetOf()) { matchesKeyword(content, it) }
    }
    return buildList {
        for (start in lines.indices) {
            if (matched[start].isEmpty()) continue
            val seen = titleTerms.toMutableSet()
            for (end in start until minOf(start + 4, lines.size)) {
                if (end > start && (lines[end].bounds == null || lines[end - 1].bounds == null ||
                        !areAdjacentScreenshotLines(lines[end - 1], lines[end]))) break
                seen.addAll(matched[end])
                if (!seen.containsAll(queryTerms)) continue
                // Omit enclosing windows when a shorter passage already contains the evidence.
                if (end == start || matched[start].any { term ->
                        term !in titleTerms && (start + 1..end).none { term in matched[it] }
                    }) {
                    add(CaptureHit(capture, lines[start], lines.subList(start, end + 1)))
                }
                break
            }
        }
    }
}

internal fun findCaptureHits(question: String, entries: List<SavedCapture>, today: LocalDate = LocalDate.now()): List<CaptureHit> {
    val input = searchable(question)
    val period = capturePeriod(input)
    val withoutDate = period?.pattern?.replace(input, " ") ?: input
    val query = imageMention.replace(sourceMention.replace(withoutDate, " "), " ")
    val field = questionField(input)
    val queryTerms = terms(query)
    val qualifiers = if (field != null) {
        // Keep qualifiers such as a merchant name after removing a recognized field request.
        terms(field.query.replace(parkedQuestion.replace(query, " "), " "))
    } else queryTerms
    val candidates = captureDateCandidates(question, entries, today)
    if (field == null && queryTerms.isEmpty()) {
        return if (period == null) emptyList() else candidates.map { CaptureHit(it, null) }
    }
    return candidates.flatMap { capture ->
        if (field == null) return@flatMap textHits(capture, queryTerms)
        val title = searchable(capture.name)
        capture.lines.mapIndexedNotNull { index, line ->
            val found = fieldLine(field, capture.lines, index) ?: return@mapIndexedNotNull null
            val context = title + " " + searchable(line.text) + " " + searchable(found.text)
            if (qualifiers.all { containsTerm(context, it) }) CaptureHit(capture, found) else null
        }.distinctBy { it.line }
    }
}
