package com.aislebyte.mira.avatar

enum class AvatarGender { WOMAN, MAN, ANDROGYNOUS, ANY }
enum class AvatarMood { GENTLE, BRIGHT, CALM, MYSTERIOUS }
enum class AvatarHair { SHORT, BOB, MEDIUM, LONG, ANY }
enum class AvatarHairColor { BLACK, BROWN, BLONDE, SILVER, COLORFUL, ANY }
enum class AvatarEyes { SOFT, LIVELY, SHARP, DREAMY, ANY }
enum class AvatarOutfit { CASUAL, SMART, COZY, FUTURISTIC, ANY }
data class AvatarPreferences(
    val gender: AvatarGender = AvatarGender.ANY,
    val mood: AvatarMood = AvatarMood.GENTLE,
    val hair: AvatarHair = AvatarHair.ANY,
    val hairColor: AvatarHairColor = AvatarHairColor.ANY,
    val eyes: AvatarEyes = AvatarEyes.ANY,
    val outfit: AvatarOutfit = AvatarOutfit.ANY,
    val style: AvatarStyle = AvatarStyle.ILLUSTRATION,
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
            AvatarGender.ANY -> "any gender expression"
        }
        val style = when (preferences.style) {
            AvatarStyle.ILLUSTRATION -> "soft digital illustration"
            AvatarStyle.ANIME -> "anime illustration"
            AvatarStyle.WATERCOLOR -> "watercolor illustration"
            AvatarStyle.THREE_D -> "stylized 3D character"
            AvatarStyle.REALISTIC -> "photorealistic fictional adult portrait"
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
            "Appearance: $presentation; ${preferences.mood.name.lowercase()}; " +
            "hair:${preferences.hair.name.lowercase()} ${preferences.hairColor.name.lowercase()}; " +
            "eyes:${preferences.eyes.name.lowercase()}; outfit:${preferences.outfit.name.lowercase()}; $composition."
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
