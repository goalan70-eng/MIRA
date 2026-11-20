package com.aislebyte.mira.photos

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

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
private const val KO_ACTION = """(?:시작(?:해|하자)|만들어|내|풀어|해|하자|할래|풀자)(?:\s*(?:줘요?|주세요|보자|볼래요?))?"""
private val koreanQuizRequest = Regex(
    """(?:$KO_PHOTOS(?:으로|로|을\s*보고)?\s*(?:추억\s*)?퀴즈|(?:내\s*)?갤러리\s*퀴즈)(?:를)?\s*(?:$KO_ACTION)?""",
)
private val englishQuizRequest = Regex(
    """(?:please\s+)?(?:(?:(?:start|play|make|create)\s+(?:me\s+)?(?:a\s+)?)?(?:gallery(?:\s+photo)?|photo|picture)\s+quiz|""" +
        """quiz\s+me\s+(?:on|about|using|with)\s+my\s+(?:gallery\s+|travel\s+|landscape\s+|scenery\s+)?(?:photos|pictures)|""" +
        """(?:make|create|start)\s+(?:me\s+)?a\s+quiz\s+(?:using|from|with|based\s+on)\s+my\s+(?:gallery\s+|travel\s+|landscape\s+|scenery\s+)?(?:photos|pictures))""",
)

internal fun isPhotoQuizRequest(text: String): Boolean {
    if (text.length > 180) return false
    val request = text.trim().trimEnd('!', '.', '?', '！', '。', '？').trimEnd().lowercase(Locale.ROOT)
    return koreanQuizRequest.matches(request) || englishQuizRequest.matches(request)
}

private data class CityCenter(val korean: String, val english: String, val lat: Double, val lon: Double) {
    fun label(ko: Boolean) = if (ko) "$korean 중심부 부근" else "Near central $english"

    fun distanceKm(lat: Double, lon: Double): Double {
        val dLat = Math.toRadians(lat - this.lat)
        val dLon = Math.toRadians(lon - this.lon)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(this.lat)) * cos(Math.toRadians(lat)) * sin(dLon / 2) * sin(dLon / 2)
        return 12742.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}

// Approximate city-center reference points. Only GPS within 5 km qualifies for a named answer.
private val centers = listOf(
    CityCenter("서울", "Seoul", 37.5665, 126.9780),
    CityCenter("인천", "Incheon", 37.4563, 126.7052),
    CityCenter("대전", "Daejeon", 36.3504, 127.3845),
    CityCenter("대구", "Daegu", 35.8714, 128.6014),
    CityCenter("부산", "Busan", 35.1796, 129.0756),
    CityCenter("광주", "Gwangju", 35.1595, 126.8526),
    CityCenter("제주시", "Jeju City", 33.4996, 126.5312),
)

private val koreanDate = DateTimeFormatter.ofPattern("uuuu년 M월 d일", Locale.KOREAN)
private val englishDate = DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.ENGLISH)
private val dayOffsets = listOf(-364L, -90L, -28L, -7L, 7L, 28L, 90L, 364L)

private data class PlaceOptions(val labels: List<String>, val coordinates: Boolean)

private fun placeOptions(photo: QuizPhoto, ko: Boolean, random: Random): PlaceOptions? {
    val lat = photo.latitude ?: return null
    val lon = photo.longitude ?: return null
    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
    val near = centers.firstOrNull { it.distanceKm(lat, lon) <= 5.0 }
    if (near != null) {
        val others = (centers - near).shuffled(random).take(3)
        return PlaceOptions((listOf(near) + others).map { it.label(ko) }, false)
    }
    // Use inward offsets so options at a pole or the dateline still fit the coordinate range.
    val latStep = if (lat < 0) 1.0 else -1.0
    val lonStep = if (lon < 0) 1.0 else -1.0
    fun coordinate(a: Double, b: Double) = String.format(Locale.ROOT, "(%.2f°, %.2f°)", a, b)
    val labels = listOf(
        coordinate(lat, lon),
        coordinate(lat + latStep, lon),
        coordinate(lat, lon + lonStep),
        coordinate(lat + latStep, lon + lonStep),
    )
    return PlaceOptions(labels, true)
}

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
): List<QuizQuestion> {
    val questions = mutableListOf<QuizQuestion>()
    val included = mutableSetOf<String>()
    for (photo in photos) {
        if (photo.id in included) continue
        val places = placeOptions(photo, ko, random)
        val dates = photo.date?.let { dateOptions(it, ko, random) }
        if (places == null && dates == null) continue
        val locationType = when {
            places?.coordinates == true -> if (ko) "대략적인 좌표(위도, 경도)" else "approximate coordinates (latitude, longitude)"
            else -> if (ko) "GPS와 가까운 지역" else "area near the recorded GPS location"
        }
        val label = places?.labels
        val choices: List<String>
        val prompt: String
        if (label != null && dates != null) {
            choices = listOf(
                label[0] + " · " + dates[0], label[0] + " · " + dates[1],
                label[1] + " · " + dates[0], label[1] + " · " + dates[1],
            )
            prompt = if (ko) "이 사진에 기록된 $locationType 및 촬영 날짜는 무엇일까요?"
                else "Which $locationType and capture date match this photo?"
        } else if (label != null) {
            choices = label
            prompt = if (ko) "어느 보기가 이 사진의 $locationType 정보와 일치할까요?"
                else "Which option matches the photo’s $locationType?"
        } else {
            choices = requireNotNull(dates)
            prompt = if (ko) "이 사진에 기록된 촬영 날짜는 언제일까요?" else "What capture date is recorded for this photo?"
        }
        val explanation = listOfNotNull(
            label?.first()?.let { if (ko) "사진의 GPS 기록에 해당하는 위치는 ${it}입니다."
                else "The recorded GPS location is ${it.replaceFirstChar { c -> c.lowercase() }}." },
            dates?.first()?.let { if (ko) "기록된 촬영 날짜는 ${it}이에요." else "The recorded capture date is $it." },
        ).joinToString(" ")
        questions += QuizQuestion(photo, prompt, choices.shuffled(random), choices.first(), explanation)
        included += photo.id
    }
    return questions.shuffled(random)
}
