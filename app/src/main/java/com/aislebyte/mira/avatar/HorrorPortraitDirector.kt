package com.aislebyte.mira.avatar

interface HorrorPortraitDirector {
    suspend fun invent(): String
    suspend fun render(reference: AvatarImage, idea: PortraitIdea): AvatarImage
}

/** A bounded art description used only as text input to the image model. */
class PortraitIdea private constructor(val description: String) {
    companion object {
        const val BRIEF = """Invent one original visual illusion for a fictional adult companion in a psychological horror game.
Invent a visual mechanism that works with an unseen portrait. Leave identity, hair color, clothes, pose and background as supplied.
Base the illusion on the visible portrait surface; do not invent things inside a body or refer to real player data.
A player should notice one thing at chat-icon size,
then discover a different, unsettling relationship on closer inspection. Keep the outer portrait recognizable.
Describe precisely what the finished still image looks like in 2 to 4 short English sentences, under 700 characters.
Use non-graphic fictional display horror, without injury or gore. Return only the visual description."""

        fun parse(output: String): PortraitIdea? {
            if (output.length > 900) return null
            val description = com.aislebyte.core.ModelReplyText.unwrap(output).replace(Regex("""\s+"""), " ")
            if (description.length !in 24..700 || description.none(Char::isLetter) ||
                description.any { it.isISOControl() || it in "<>{}`" } || "://" in description) return null
            return PortraitIdea(description)
        }
    }

    fun imagePrompt() = """Edit this fictional adult character portrait into a single psychological-horror game image.
Keep the original identity, hair color and silhouette, clothes, camera, crop and background. If the direction assumes a different character, apply its illusion to the supplied character. Preserve the framing, including for a small round icon.
Create a still optical illusion without injury, blood, gore, lettering or collage.
Art direction:
$description"""
}
