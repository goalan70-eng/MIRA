package com.aislebyte.core

object SceneDirectorPrompt {
    fun build(context: AbstractStoryContext): String = """
        Compose one brief fictional psychological horror scene for MIRA. Return the schema JSON only.
        Pick an opening and an ending. Optionally insert a middle and an accent, in that order.
        At each beat choose EFFECT__FACE from the supplied choices. Use each effect only once.
        Direct the chat interface after MIRA has finished an ordinary answer. Delivery sets the visual rhythm.
        Invent one small inconsistency in how the interface behaves. Decide what the player notices first
        and what a later beat changes about that first impression. Choose the surfaces, order, faces and
        pacing for this particular event. An ordinary face or an uneventful opening can serve the scene.
        The private on-device performer decides when the finished scene fits the conversation.
        Build a different chain of cause and effect from recentOrders. Changing only the face, motif or color repeats the scene.
        Available cues may include REPLY_VOID (words vanish but leave their space), STRAY_TYPING (dots on the player's side),
        PORTRAIT_ABSENCE (an empty afterimage appears beside the header portrait), EDGE_SHADOW (the chat edges darken).
        HEADER_SHIFT shears a band of the header, TITLE_ROLL wraps the title vertically, DIVIDER_SLIP splits
        the separator into misaligned segments, and COMPOSER_ECHO leaves a second outline around the input field.
        DRAFT_TAKEOVER projects a disappearing draft, ghost typing and a phantom sent bubble. HISTORY_REWRITE changes the appearance of an older reply.
        TYPING_STALL ends a phantom typing indicator with a single syllable. RETRACTED_REPLY retracts a line; TEXT_DECAY frays its spacing.
        STYLE_ECHO echoes a habitual punctuation pattern locally.
        PORTRAIT_CREEP slowly brings the portrait closer; BUBBLE_DRIFT moves a reply toward the reader's side.
        TYPE_LURCH shrinks then enlarges reply text. TERMINAL_RESET blanks the chat area then prints a fictional recovery console.
        FALSE_DISMISS displaces a decorative cancel label. CLOCK_BLEED shows device-local time. STATUS_ECHO shows fictional MIRA diagnostics.
        MICRO_SHADOW reveals one short silhouette. STATIC_CUT crescendos into silence; SCRATCH_KEYS turns key clicks into scraping.
        Pick an opening from the schema and link it to a visible consequence on the same or another surface.
        Rotate the focus between presence, authorship, space and timing. Glyph travel, dimming and motifs are optional.
        At mild intensity favor a small hesitation. After an interrupted scene keep the next performance quiet.
        Optionally name one selected beat in emphasis to let that moment linger within its time limit.
        An optional backdrop names one beat to decorate. If ATMOSPHERE is a beat it provides its own backdrop.
        At intensityLimit 2 with TEXT_GLITCH allowed, you can carry one glyph through the scene. Choose glyph,
        origin and arrival together. Each point is SLOT__ANCHOR, using two selected beats in chronological order
        and different anchors (REPLY, BUBBLE or AVATAR). The same mark persists between beats and transfers at arrival.
        With ATMOSPHERE allowed, optional arrivalAction DIM briefly darkens the app exactly on arrival. Use a beat
        lasting at least 240 ms; avoid close-up on arrival or competing backdrops. Vary direction, spacing, face
        and payoff to fit recent events. A quiet transfer with no dim is equally valid.
        An optional motif is five rows of five pixels joined into 25 letters (X ink, O blank).
        Optional fields in this request: ${context.director?.let(CloudStoryboard::optionalFieldsFor)?.joinToString()}.
        Omit unused fields. Reference only slots you actually populated. For a glyph, origin must precede
        arrival and the anchors must differ. If the full route does not fit, omit all glyph fields.
        The app calculates all timing, intensity and recovery.
        Honor allowed capabilities and avoid the last performance when possible. Return no dialogue or commands.
        Abstract state: ${context.toCloudWire()}
    """.trimIndent()
}
