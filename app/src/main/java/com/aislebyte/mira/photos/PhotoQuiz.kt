package com.aislebyte.mira.photos

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random

internal const val MAX_QUIZ_QUESTIONS = 10

internal data class QuizPhoto(
    val id: String,
    val date: LocalDate?,
    val latitude: Double?,
    val longitude: Double?,
)

internal data class QuizQuestion(
    val photo: QuizPhoto,
    val prompt: String,
    val choices: List<String>,
    val answer: String,
    val explanation: String,
)

private const val KO_PHOTOS = """(?:(?:내|제|나의|우리)\s*)?(?:(?:갤러리(?:에\s*있는|의)?|앨범(?:에\s*있는|의)?|여행지?|풍경|추억)\s*){0,2}사진(?:들)?"""
private const val KO_ACTION = """(?:시작(?:해|하자)|만들어|내|풀어|해|하자|할래|풀자|부탁해(?:요)?)(?:\s*(?:줘요?|주세요|보자|볼래요?))?"""
private val koreanQuizRequest = Regex(
    """(?:$KO_PHOTOS(?:으로|로|을\s*보고)?\s*(?:추억\s*)?퀴즈|(?:내\s*)?갤러리\s*퀴즈|추억\s*퀴즈)(?:를)?\s*(?:$KO_ACTION|하고\s*싶어(?:요)?)?""",
)
private val englishQuizRequest = Regex(
    """(?:please\s+)?(?:(?:(?:start|play|make|create)\s+(?:me\s+)?(?:a\s+)?)?(?:my\s+)?(?:gallery(?:\s+photo)?|photo|picture)\s+(?:memory\s+)?quiz|""" +
        """quiz\s+me\s+(?:on|about|using|with)\s+my\s+(?:gallery\s+|travel\s+|landscape\s+|scenery\s+)?(?:photos|pictures)|""" +
        """(?:make|create|start)\s+(?:me\s+)?a\s+quiz\s+(?:using|from|with|based\s+on)\s+my\s+(?:gallery\s+|travel\s+|landscape\s+|scenery\s+)?(?:photos|pictures))""",
)

private val quizCount = Regex("""(?:,\s*|\s+with\s+)?(?<![\d-])([0-9]{1,3})(?:\s*(?:문제|개)|\s*[- ]\s*questions?\b)""")

internal fun photoQuizCountInput(text: String): String? {
    if (text.length > 180) return null
    val request = text.trim().trimEnd('!', '.', '?', '！', '。', '？').trimEnd().lowercase(Locale.ROOT)
    val count = quizCount.find(request)
    val command = if (count == null) request else request.removeRange(count.range)
        .replace(Regex("""\s+"""), " ").trim()
    if (!koreanQuizRequest.matches(command) && !englishQuizRequest.matches(command)) return null
    return count?.groupValues?.get(1) ?: "5"
}

internal fun isPhotoQuizRequest(text: String) = photoQuizCountInput(text) != null

private val koreanDate = DateTimeFormatter.ofPattern("uuuu년 M월 d일", Locale.KOREAN)
private val englishDate = DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.ENGLISH)
private val dayOffsets = listOf(-364L, -90L, -28L, -7L, 7L, 28L, 90L, 364L)

private fun dateOptions(date: LocalDate, ko: Boolean, random: Random): List<String> {
    val formatter = if (ko) koreanDate else englishDate
    val day = date.toEpochDay()
    val validDays = LocalDate.MIN.toEpochDay()..LocalDate.MAX.toEpochDay()
    val others = dayOffsets.map { day + it }.filter { it in validDays }.shuffled(random).take(3)
    return listOf(date.format(formatter)) + others.map { LocalDate.ofEpochDay(it).format(formatter) }
}

internal fun buildPhotoQuiz(
    photos: List<QuizPhoto>,
    ko: Boolean,
    random: Random = Random.Default,
    rules: PhotoQuizRules = PhotoQuizRules(),
): List<QuizQuestion> {
    val questions = mutableListOf<QuizQuestion>()
    val included = mutableSetOf<String>()
    for (photo in photos) {
        if (photo.id in included) continue
        val label = nearbyQuizPlace(photo)?.choices(ko, random)
        val dates = photo.date?.let { dateOptions(it, ko, random) }
        if (label == null && dates == null) continue
        val choices: List<String>
        val prompt: String
        if (label != null && dates != null && rules.focus == QuizFocus.MIXED) {
            choices = listOf(
                label[0] + " · " + dates[0], label[0] + " · " + dates[1],
                label[1] + " · " + dates[0], label[1] + " · " + dates[1],
            )
            prompt = if (ko) "이 사진은 어느 지역 근처에서, 언제 찍었을까요?"
                else "Which nearby place and date match this photo?"
        } else if (label != null && (dates == null || rules.focus == QuizFocus.PLACE)) {
            choices = label
            prompt = if (ko) "사진을 찍은 곳에서 가장 가까운 지역은 어디일까요?"
                else "Which of these places is closest to where you took this photo?"
        } else {
            choices = requireNotNull(dates)
            prompt = if (ko) "이 사진에 기록된 촬영 날짜는 언제일까요?" else "What capture date is recorded for this photo?"
        }
        val explanation = listOfNotNull(
            label?.first()?.let { if (ko) "사진의 GPS 기록은 ${it} 근처예요."
                else "The recorded GPS location is near $it." },
            dates?.first()?.let { if (ko) "기록된 촬영 날짜는 ${it}이에요." else "The recorded capture date is $it." },
        ).joinToString(" ")
        val candidates = if (choices.size <= rules.options) choices else
            listOf(choices.first()) + choices.drop(1).shuffled(random).take(rules.options - 1)
        questions += QuizQuestion(photo, prompt, candidates.shuffled(random), choices.first(), explanation)
        included += photo.id
    }
    return questions.shuffled(random)
}
