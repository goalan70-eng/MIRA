package com.aislebyte.core

/** Fixed instructions plus a typed abstract context; never accepts chat or personal free text. */
object SceneDirectorPrompt {
    fun build(context: AbstractStoryContext): String = """
        Design one fictional reversible MIRA scene for the abstract situation below.
        Return only the flat JSON contract, with exactly these fields:
        type, durationMs, intensity, style, step1, step1Ms, step2, step2Ms, step3, step3Ms, step4, step4Ms.
        type must be DIRECTED_SCENE. Choose style from director.allowedStyles, intensity 1..director.intensityLimit.
        Use 2..4 unique steps from director.allowedEffects, in a deliberate order. Unused trailing slots use NONE and 0.
        Each real step lasts 100..900ms; PAUSE/TEXT_GLITCH/AVATAR_FREEZE max 600ms, AVATAR_CLOSE_UP max 220ms.
        durationMs MUST equal the sum of real step times plus a mandatory local 300ms recovery, total 1500..3000ms.
        Intensity 1 cannot use ATMOSPHERE or AVATAR_CLOSE_UP. Never exceed the supplied capabilities.
        Avoid repeating recentStyle/recentEffects when alternatives are available. interrupted means a restrained next scene.
        Do not request messages, memories, app names, permissions, code, URLs, arbitrary text or background actions.
        The app controls consent, stage, exit and recovery. No extra keys, loops, conditions or scripts.
        Abstract state: ${context.toCloudWire()}
    """.trimIndent()
}
