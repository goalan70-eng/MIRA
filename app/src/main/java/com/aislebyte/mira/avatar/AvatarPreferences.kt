package com.aislebyte.mira.avatar

enum class AvatarGender { WOMAN, MAN, ANDROGYNOUS, CUSTOM, ANY }
enum class AvatarMood { GENTLE, BRIGHT, CALM, CUSTOM, MYSTERIOUS }
enum class AvatarHair { SHORT, MEDIUM, LONG, CUSTOM, BOB, ANY }
enum class AvatarHairColor { BLACK, BROWN, SILVER, CUSTOM, BLONDE, COLORFUL, ANY }
enum class AvatarEyes { SOFT, LIVELY, SHARP, CUSTOM, DREAMY, ANY }
enum class AvatarOutfit { CASUAL, SMART, COZY, CUSTOM, FUTURISTIC, ANY }

/** One question per step (look, mood, length, color, eyes, outfit, style), then the summary. */
internal const val AVATAR_SUMMARY_STEP = 7

internal val onboardingGenderChoices = listOf(AvatarGender.WOMAN, AvatarGender.MAN, AvatarGender.ANDROGYNOUS)
internal val onboardingMoodChoices = listOf(AvatarMood.GENTLE, AvatarMood.BRIGHT, AvatarMood.CALM, AvatarMood.MYSTERIOUS, AvatarMood.CUSTOM)
internal val onboardingHairChoices = listOf(AvatarHair.SHORT, AvatarHair.BOB, AvatarHair.MEDIUM, AvatarHair.LONG, AvatarHair.CUSTOM)
internal val onboardingHairColorChoices = listOf(AvatarHairColor.BLACK, AvatarHairColor.BROWN, AvatarHairColor.BLONDE, AvatarHairColor.SILVER, AvatarHairColor.CUSTOM)
internal val onboardingEyesChoices = listOf(AvatarEyes.SOFT, AvatarEyes.LIVELY, AvatarEyes.SHARP, AvatarEyes.DREAMY, AvatarEyes.CUSTOM)
internal val onboardingOutfitChoices = listOf(AvatarOutfit.CASUAL, AvatarOutfit.SMART, AvatarOutfit.COZY, AvatarOutfit.FUTURISTIC, AvatarOutfit.CUSTOM)
internal val onboardingStyleChoices = listOf(AvatarStyle.ILLUSTRATION, AvatarStyle.ANIME, AvatarStyle.THREE_D, AvatarStyle.REALISTIC, AvatarStyle.CUSTOM)

private val avatarWhitespace = Regex("""\s+""")

internal fun sanitizeAvatarCustomInput(raw: String, maxChars: Int = 36): String =
    raw.map { if (it.isISOControl()) ' ' else it }
        .joinToString("")
        .replace(avatarWhitespace, " ")
        .trim()
        .take(maxChars)

data class AvatarPreferences(
    val gender: AvatarGender = AvatarGender.ANDROGYNOUS,
    val mood: AvatarMood = AvatarMood.GENTLE,
    val hair: AvatarHair = AvatarHair.MEDIUM,
    val hairColor: AvatarHairColor = AvatarHairColor.BLACK,
    val eyes: AvatarEyes = AvatarEyes.SOFT,
    val outfit: AvatarOutfit = AvatarOutfit.CASUAL,
    val style: AvatarStyle = AvatarStyle.ILLUSTRATION,
    val customGender: String = "",
    val customMood: String = "",
    val customHair: String = "",
    val customHairColor: String = "",
    val customEyes: String = "",
    val customOutfit: String = "",
    val customStyle: String = "",
) {
    fun requests(): List<AvatarRequest> = listOf(
        AvatarRequest(this, AvatarVariation.ROUNDED_DAYLIGHT),
        AvatarRequest(this, AvatarVariation.OVAL_STUDIO),
        AvatarRequest(this, AvatarVariation.ANGULAR_EVENING),
    )
}

enum class AvatarVariation { STANDARD, ROUNDED_DAYLIGHT, OVAL_STUDIO, ANGULAR_EVENING }

data class AvatarRequest(
    val preferences: AvatarPreferences,
    val variation: AvatarVariation = AvatarVariation.STANDARD,
) {
    fun prompt(): String {
        val presentation = when (preferences.gender) {
            AvatarGender.WOMAN -> "feminine"
            AvatarGender.MAN -> "masculine"
            AvatarGender.ANDROGYNOUS -> "androgynous"
            AvatarGender.CUSTOM -> sanitizeAvatarCustomInput(preferences.customGender).ifEmpty { "balanced gender expression" }
            AvatarGender.ANY -> "any gender expression"
        }
        val mood = when (preferences.mood) {
            AvatarMood.CUSTOM -> sanitizeAvatarCustomInput(preferences.customMood).ifEmpty { "gentle" }
            else -> preferences.mood.name.lowercase()
        }
        val hair = when (preferences.hair) {
            AvatarHair.CUSTOM -> sanitizeAvatarCustomInput(preferences.customHair).ifEmpty { "medium" }
            else -> preferences.hair.name.lowercase()
        }
        val hairColor = when (preferences.hairColor) {
            AvatarHairColor.CUSTOM -> sanitizeAvatarCustomInput(preferences.customHairColor).ifEmpty { "natural" }
            else -> preferences.hairColor.name.lowercase()
        }
        val eyes = when (preferences.eyes) {
            AvatarEyes.CUSTOM -> sanitizeAvatarCustomInput(preferences.customEyes).ifEmpty { "soft" }
            else -> preferences.eyes.name.lowercase()
        }
        val outfit = when (preferences.outfit) {
            AvatarOutfit.CUSTOM -> sanitizeAvatarCustomInput(preferences.customOutfit).ifEmpty { "casual" }
            else -> preferences.outfit.name.lowercase()
        }
        val style = when (preferences.style) {
            AvatarStyle.ILLUSTRATION -> "soft digital illustration"
            AvatarStyle.ANIME -> "anime illustration"
            AvatarStyle.WATERCOLOR -> "watercolor illustration"
            AvatarStyle.THREE_D -> "stylized 3D character"
            AvatarStyle.REALISTIC -> "photorealistic fictional adult portrait"
            AvatarStyle.CUSTOM -> sanitizeAvatarCustomInput(preferences.customStyle).ifEmpty { "soft digital illustration" }
        }
        val composition = when (variation) {
            AvatarVariation.STANDARD -> "balanced facial proportions, soft light"
            AvatarVariation.ROUNDED_DAYLIGHT -> "rounded face, daylight"
            AvatarVariation.OVAL_STUDIO -> "oval face, studio light"
            AvatarVariation.ANGULAR_EVENING -> "angular face, evening light"
        }
        return "Generate one square 1024x1024 portrait of an original fictional adult AI companion. " +
            "Tight front-facing portrait of one face, centered and filling most of the square. " +
            "Keep hair, eyes and chin inside the circle. Show only the head and a little neck. " +
            "Plain background, no props, no text or logo. Art style: $style. " +
            "Appearance: $presentation; $mood; " +
            "hair:$hair $hairColor; " +
            "eyes:$eyes; outfit:$outfit; $composition."
    }
}

enum class AvatarCandidateStatus { PENDING, GENERATING, READY, FAILED }
data class AvatarCandidate(val index: Int, val status: AvatarCandidateStatus = AvatarCandidateStatus.PENDING, val image: AvatarImage? = null)
interface AvatarOnboardingStore {
    suspend fun read(): Boolean
    suspend fun write(completed: Boolean)
}
class InMemoryAvatarOnboardingStore(var completed: Boolean = false) : AvatarOnboardingStore {
    override suspend fun read() = completed
    override suspend fun write(completed: Boolean) { this.completed = completed }
}
