package com.aislebyte.core

import com.aislebyte.core.DeviceSetting.*
import java.text.Normalizer
import java.util.Locale

enum class DeviceSetting(
    internal val korean: String,
    internal val english: String,
    internal vararg val alternativeNames: String,
) {
    INTERNET("인터넷", "Internet", "모바일 데이터", "셀룰러 데이터", "네트워크", "mobile data", "cellular data"),
    WIFI("Wi-Fi", "Wi-Fi", "와이파이", "와이 파이", "wifi", "wi fi", "wlan"),
    BLUETOOTH(
        "블루투스", "Bluetooth", "무선 이어폰", "이어폰", "헤드폰", "에어팟", "갤럭시 버즈", "버즈",
        "earbuds", "headphones", "airpods", "galaxy buds",
    ),
    VOLUME(
        "미디어 음량", "Media volume", "미디어 볼륨", "음량", "볼륨", "미디어 소리",
        "동영상 소리", "영상 소리", "음악 소리", "유튜브 소리", "volume", "media audio",
    ),
    SOUND("소리", "Sound", "사운드", "벨소리", "진동", "ringtone", "vibration"),
    DISPLAY("화면 밝기", "Display and brightness", "밝기", "디스플레이", "display", "brightness"),
    BATTERY_SAVER(
        "절전 모드", "Battery Saver", "절전", "배터리 절약", "배터리 세이버", "power saving", "low power mode",
    ),
    MIRA_NOTIFICATIONS("MIRA 알림", "MIRA notifications", "미라 알림", "미라 앱 알림", "MIRA 푸시"),
    LOCK_SCREEN_NOTIFICATIONS(
        "잠금화면 알림", "Lock screen notifications", "잠금 화면 알림", "lock-screen notifications",
    ),
    AOD(
        "Always On Display", "Always-on display", "AOD", "올웨이즈 온 디스플레이",
        "항상 켜짐 화면", "화면 항상 켜기", "always show time and info",
    ),
    DEVELOPER_OPTIONS("개발자 옵션", "Developer options", "개발자 모드", "developer mode"),
    USB_DEBUGGING("USB 디버깅", "USB debugging"),
}

object DeviceSettingsHelp {
    private data class Mention(val setting: DeviceSetting, val range: IntRange)

    private val extraPatterns = mapOf(
        VOLUME to listOf("""소리(?=(?:를|가)?\s*(?:좀\s*)?(?:높|줄|키워|낮|올리|올려))"""),
        DISPLAY to listOf("""화면(?=(?:을|이|의)?\s*(?:좀\s*|너무\s*)?(?:밝|어두|설정))""", "screen"),
        MIRA_NOTIFICATIONS to listOf(
            """(?:미라|mira)(?:가|의|에서|\s+(?:앱|app))?\s*(?:알림|푸시)""",
            """notifications?\s+(?:for|from)\s+(?:the\s+)?mira(?:\s+app)?""",
        ),
        LOCK_SCREEN_NOTIFICATIONS to listOf(
            """잠금\s*화면(?:에(?:서)?|의)?\s*(?:알림|푸시)""",
            """notifications?\b.{0,35}\b(?:on|from)\s+(?:the\s+)?lock[- ]screen""",
        ),
    )

    private val targets = DeviceSetting.entries.associateWith { setting ->
        val names = aliases(setting).map { name ->
            val space = if (name.any { it in '가'..'힣' }) """\s*""" else """\s+"""
            normalize(name).split(' ').joinToString(space, transform = Regex::escape)
        }
        val patterns = names + extraPatterns[setting].orEmpty()
        Regex(patterns.joinToString("|", """(?<![a-z0-9가-힣])(?:""", """)(?![a-z0-9])"""))
    }

    private val quoted = Regex("""“[^”]*”|‘[^’]*’|「[^」]*」|『[^』]*』|"[^"]*"|(?<![\p{L}\p{N}])'[^']*'|\x60[^\x60]*\x60""")
    private val boundaries = Regex("""[.!?\r\n]+""")
    private val hypothetical = Regex(
        """^(?:만약|가령|예를\s*들어|예시[: ]|if\b|suppose\b|imagine\b|what if\b|for example\b)""",
    )
    private val inactiveScreen = Regex(
        """화면(?:이|을)?\s*꺼(?:져도|져\s*있(?:을|어)도|졌을\s*때|진\s*상태|졌는데)""" +
            """|\bscreen\s+(?:(?:is|turns?|goes)\s+)?off\b|\bscreen-off\b""",
    )
    private val visibleClock = Regex(
        """(?:시계|시간)(?:이|가|은|는|을|를|만)?\s*(?:계속\s*)?(?:보고\s*싶|볼\s*수|보이게|보여|표시|안\s*보여)""" +
            """|\b(?:show(?:ing)?|display(?:ing)?|see)\s+(?:(?:the|my|a)\s+)?(?:clock|time)\b""",
    )
    private val informationOrContent = Regex(
        """(?:뭐야|뭔가요|뭔지|뭐예요|무엇인가|무슨\s*뜻|차이(?:가|점)?|작동\s*원리|추천해|글\s*써|(?:문장|대사|카피)\s*(?:를\s*)?(?:써|만들)|그려\s*줘|번역해|요약해|설명해)""" +
            """|\b(?:what (?:is|are|does)|what .{0,20} means|where can i buy|how does|difference between|recommend|translate|summarize|write a|without opening)\b""",
    )
    private val negatedCommand = Regex(
        """(?:열지|켜지|끄지|누르지|바꾸지)\s*마|^(?:please\s+)?(?:do not|don't|never)\s+(?:open|show|turn|enable|disable|change)\b""",
    )
    private val koreanRequest = Regex(
        """(?:열어|켜|꺼|찾아|보여|바꿔|조절해|높여|낮춰|키워|줄여|올려|설정해|밝게\s*해|어둡게\s*해)\s*(?:줘|주세요|줄래|줄\s*수|주실|봐|$)""" +
            """|(?:켜|끄|열|찾|들어가|설정하|바꾸)는\s*(?:법|방법)|(?:열고|들어가고|켜고|끄고|바꾸고)\s*싶""" +
            """|어디\s*(?:(?:서|에)\s*)?(?:있|야|찾|켜|꺼|설정)|어떻게\s*(?:켜|끄|꺼|열|설정|들어가|바꿔|찾)""",
    )
    private val englishRequest = Regex(
        """\b(?:open|show(?: me)?|find|go to|take me to|turn(?: on| off| up| down)?|enable|disable|adjust|raise|lower|increase|decrease|change|set|brighten|dim|manage|where (?:is|are))\s+(?:(?:the|my|our|your|a)\s+)?(?:settings\s+(?:for|of)\s+)?""",
    )
    private val symptom = Regex(
        """안\s*(?:돼|되|나|와|울|떠|들려|켜|꺼|잡|보여|붙|뜨|올|오네)|끊(?:겨|기|김)|먹통|연결\s*실패|(?:너무\s*)?어두워|너무\s*(?:밝|작|커|느려)|오지\s*않""" +
            """|\b(?:(?:isn't|aren't|doesn't|don't|can't|won't|cannot|never|not|stopped)\s+(?:work|connect|pair|play|show|appear|arriv|receiv|turn|load|sound|com)|keeps\s+(?:disconnect|dropp)|too\s+(?:dim|bright|quiet|loud|slow)|(?:is|keeps going)\s+offline)""",
    )
    private val settings = Regex("""설정|\bsettings?\b""")
    private val settingsTitleRemainder = Regex("""[\s,/&·와과랑이을를은는도및의]+|\b(?:and|the|for|of)\b""")
    private val device = Regex(
        """휴대폰|핸드폰|스마트폰|안드로이드|(?:^|[ 내제])폰|\b(?:phone|android|device|handset)\b""",
    )
    private val deviceTrouble = Regex(
        """이상해|문제(?:가)?\s*있|먹통|작동이\s*안|너무\s*느려|설정.{0,8}(?:도와|어떻게)""" +
            """|\b(?:isn't working|not working|acting up|has a problem|malfunctioning)\b""",
    )
    private val generalSettingsRequest = Regex(
        """(?:설정\s*(?:화면\s*)?(?:열|찾|도와)|설정(?:이|은)?\s*어디)""" +
            """|\b(?:help|open|show|find|change|adjust|configure|where (?:is|are))\b""",
    )
    private val generalSettingsTitle = Regex(
        """^(?:(?:내|제)\s*)?(?:휴대폰|핸드폰|스마트폰|안드로이드|폰|기기)\s*설정$""" +
            """|^(?:my |the )?(?:phone|android|device|handset) settings?$""",
    )
    private val wiredAudio = Regex("""유선\s*(?:이어폰|헤드폰)|\b(?:wired\s+(?:earbuds|headphones)|headphone jack)\b""")
    private val genericNotification = Regex("""^(?:(?:내|휴대폰|폰|앱|push|my)\s+)?(?:알림(?:이|을|은|만|도)?|notifications?)\s*.*""")

    /** Returns null for chat, an empty list for general device help, or up to four matches. */
    fun match(text: String): List<DeviceSetting>? {
        val input = normalize(quoted.replace(text, " "))
        if (Regex("""^(?:please\s+)?turn (?:up|down) the (?:media )?volume[.!]?$""").matches(input)) return listOf(VOLUME)
        if (Regex("""^(?:지금\s*)?알림(?:이|은)?\s*안\s*와요[.!]?$""").matches(input)) {
            return listOf(MIRA_NOTIFICATIONS, LOCK_SCREEN_NOTIFICATIONS)
        }
        if (input.isBlank() || hypothetical.containsMatchIn(input) || informationOrContent.containsMatchIn(input)) {
            return null
        }

        val matches = boundaries.split(input).flatMap { sentence ->
            val part = sentence.trim()
            if (hypothetical.containsMatchIn(part) || negatedCommand.containsMatchIn(part)) emptyList()
            else findSettings(part)
        }.distinct().take(4)
        if (matches.isNotEmpty()) return matches

        val generalDeviceHelp = device.containsMatchIn(input) &&
            !negatedCommand.containsMatchIn(input) &&
            (deviceTrouble.containsMatchIn(input) || generalSettingsTitle.matches(input) ||
                (settings.containsMatchIn(input) && generalSettingsRequest.containsMatchIn(input)))
        if (!generalDeviceHelp || mentions(input).isNotEmpty()) return null
        val quotedSetting = quoted.findAll(text).any { mentions(normalize(it.value)).isNotEmpty() }
        return if (quotedSetting) null else emptyList()
    }

    fun label(setting: DeviceSetting, ko: Boolean): String = if (ko) setting.korean else setting.english

    fun aliases(setting: DeviceSetting): List<String> =
        (listOf(setting.korean, setting.english) + setting.alternativeNames).distinct()

    fun searchTerm(setting: DeviceSetting, ko: Boolean, manufacturer: String = ""): String = when (setting) {
        DISPLAY -> if (ko) "밝기" else "Brightness"
        AOD -> if (ko && normalize(manufacturer) in setOf("google", "pixel")) "화면 항상 켜기" else "Always On Display"
        else -> label(setting, ko)
    }

    fun menuPath(setting: DeviceSetting, manufacturer: String, ko: Boolean): String? {
        if (setting != AOD) return null
        return when (normalize(manufacturer)) {
            "samsung" -> if (ko) "설정 → 잠금화면 및 AOD → Always On Display"
                else "Settings → Lock screen and AOD → Always On Display"
            "google", "pixel" -> if (ko) "설정 → 디스플레이 및 터치 → 화면 항상 켜기"
                else "Settings → Display & touch → Always-on display"
            else -> null
        }
    }

    private fun findSettings(text: String): List<DeviceSetting> {
        val inferredAod = inferAlwaysOnDisplay(text)
        val named = mentions(text)
        val mentions = if (inferredAod == null) named else {
            named.filterNot { it.setting == DISPLAY && it.range.first in inferredAod.range }
                .plus(inferredAod).sortedBy { it.range.first }
        }
        val hasSymptom = symptom.containsMatchIn(text)
        val requestsKoreanSetting = koreanRequest.containsMatchIn(text)
        if (mentions.isEmpty()) {
            val notificationRequest = genericNotification.matches(text) &&
                (hasSymptom || requestsKoreanSetting || settings.containsMatchIn(text))
            return if (notificationRequest) listOf(MIRA_NOTIFICATIONS, LOCK_SCREEN_NOTIFICATIONS) else emptyList()
        }
        val requestsEnglishSetting = englishRequest.findAll(text).any { request ->
            mentions.any { it.range.first == request.range.last + 1 }
        }
        val settingsTitle = settings.containsMatchIn(text) && isSettingsTitle(text, mentions)
        return if (inferredAod != null || hasSymptom || requestsKoreanSetting || requestsEnglishSetting || settingsTitle) {
            mentions.map { it.setting }
        } else {
            emptyList()
        }
    }

    private fun inferAlwaysOnDisplay(text: String): Mention? {
        val screen = inactiveScreen.find(text)?.range ?: return null
        val clock = visibleClock.find(text)?.range ?: return null
        val range = minOf(screen.first, clock.first)..maxOf(screen.last, clock.last)
        return Mention(AOD, range)
    }

    private fun mentions(text: String): List<Mention> {
        val wired = wiredAudio.containsMatchIn(text)
        val candidates = targets.flatMap { (setting, pattern) ->
            if (wired && setting == BLUETOOTH) emptyList()
            else pattern.findAll(text).map { Mention(setting, it.range) }.toList()
        }
        return candidates.sortedWith(compareBy<Mention> { it.range.first }.thenByDescending { it.range.last })
            .filter { hit ->
                candidates.none { other ->
                    other.range != hit.range &&
                        hit.range.first >= other.range.first && hit.range.last <= other.range.last
                } && (hit.setting != SOUND || candidates.none { it.setting == VOLUME && it.range == hit.range })
            }
    }

    private fun isSettingsTitle(text: String, mentions: List<Mention>): Boolean {
        val remainder = text.mapIndexed { index, char ->
            if (mentions.any { index in it.range }) ' ' else char
        }.joinToString("")
        return settingsTitleRemainder.replace(settings.replace(remainder, ""), "").isBlank()
    }

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            .replace(Regex("[‐‑–—−]"), "-")
            .replace('’', '\'')
            .replace(Regex("""[^\S\r\n]+"""), " ")
            .trim()
}

