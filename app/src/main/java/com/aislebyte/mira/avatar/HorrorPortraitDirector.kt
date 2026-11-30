package com.aislebyte.mira.avatar

/** An opted-in automatic batch makes this many candidates for one portrait, never more. */
const val HORROR_CANDIDATES = 5

/** Keeps the candidates made for one portrait; a new portrait discards them. */
interface HorrorCandidateStore {
    suspend fun loadCandidates(reference: AvatarImage): List<AvatarImage>
    suspend fun saveCandidates(reference: AvatarImage, images: List<AvatarImage>)
    /** The latest single requested portrait, kept apart from the batch so it never blocks one. */
    suspend fun loadDirected(reference: AvatarImage): AvatarImage? = null
    suspend fun saveDirected(reference: AvatarImage, image: AvatarImage) {}
}

interface HorrorPortraitDirector {
    suspend fun invent(): String
    /** A batch asks for a different composition each time. */
    suspend fun invent(mechanism: Int): String = invent()
    suspend fun render(reference: AvatarImage, idea: PortraitIdea): AvatarImage
}

/** A bounded art description used only as text input to the image model. */
class PortraitIdea private constructor(val description: String) {
    companion object {
        private const val MAX_OUTPUT = 1_800
        private const val MAX_DESCRIPTION = 1_400

        /** One is chosen per request so repeated requests do not converge on a single composition. */
        private val MECHANISMS = listOf(
            "a hollow black negative mold of the face, with small intact copies of the same pale face leaning out of its eye sockets",
            "a deep black crescent spanning temple to temple, ringed by rows of tiny copies of the same face where teeth would be",
            "two profiles of the same face, one upside down, meeting so that the dark space between them becomes one huge eye",
            "one enormous photographic eye staring from a pitch-dark facial oval while the nose and mouth are crushed to one edge",
            "the face printed upside down inside a concave mold, with a single upright oversized eye at the chin",
            "two frames of the same face at impossible distances: a cropped giant eye above and a displaced closed smile below",
            "the face folded into two incompatible perspectives with reversed shadows and a closed smile sitting high on one cheek",
        )
        val mechanismCount get() = MECHANISMS.size

        /** Fixed text only: no conversation, memory, portrait or player data. */
        val BRIEF = """You are the art director of one still image in an interactive psychological horror story: the portrait of a fictional adult companion whose face has become impossible. You have not seen the portrait. Its hair, neck, clothes, camera crop and dark background stay exactly as supplied. Everything impossible happens inside the facial area.

Be extreme, strange and precise. Never settle for a subtle expression change, colour filter or glitch overlay. Build a physically impossible solid arrangement of the face itself, such as hollow molds, black voids covering much of the face, exact miniature copies of the same face watching from inside it, inverted or edge-on profiles sharing one head, a single enormous realistic eye, or a vast closed smile where a mouth cannot be. Use one clear hierarchy of large shapes that reads on a 48px round icon and reveals a second, worse relationship when enlarged.

Write like these examples in intensity and precision, but invent a different composition:
Example: A perfectly ordinary hairstyle frames a negative mold of her face, hollow as a deep black room. A much smaller exact copy of her pale face leans out from each empty eye socket. One tiny face is upside down; both stare forward. A single vast closed smile sweeps diagonally from the outer jaw through both miniatures, where it becomes their brow lines. Lit like a matte theatrical portrait with very deep occlusion.
Example: The front-facing hair frames an impossibly deep, broad black crescent spanning temple to temple. The only pale shapes ringing this grin are rows of tiny intact copies of her own face, not teeth, all looking at the viewer with the same closed-mouth smile. Deep behind them one colossal inverted partial face peers through. A thin sliver of the calm original cheek remains like a forgotten frame. Photographic, compressed grayscale shadow.

State where each part sits, what faces the viewer, what is upright or upside down, how shadows prove the geometry, and what must not be softened into a normal face. Use photographic matte skin texture.
Forbidden: injury, wounds, blood, gore, bodily fluids, illustrated monsters, robots or mechanical ornament, lettering, collage, real people and player data.
Return only the visual description as plain English prose, 5 to 9 sentences, 500 to 1100 characters."""

        fun brief(mechanism: Int): String =
            "$BRIEF\nThis time build the image around ${MECHANISMS[mechanism.mod(MECHANISMS.size)]}."

        fun parse(output: String): PortraitIdea? {
            if (output.length > MAX_OUTPUT) return null
            val description = com.aislebyte.core.ModelReplyText.unwrap(output).replace(Regex("""\s+"""), " ")
            if (description.length !in 24..MAX_DESCRIPTION || description.none(Char::isLetter) ||
                description.any { it.isISOControl() || it in "<>{}`" } || "://" in description) return null
            return PortraitIdea(description)
        }
    }

    fun imagePrompt() = """Edit this fictional adult character portrait into one unsettling analog horror portrait.
Keep the original hair color and silhouette, neck, clothes, camera distance, crop, dark backdrop and lighting aligned with the reference, readable as a small round icon. If the direction assumes a different character, apply its illusion to the supplied character.
The horror comes from physically impossible geometry of the face itself, rendered photographically with deep static shadow. Commit to it completely: do not soften it into an ordinary face, a conventional smirk or a decorative effect.
No injuries, wounds, blood, gore or bodily fluids. No illustrated monster, lettering or collage. Output one image.
Art direction:
$description"""
}
