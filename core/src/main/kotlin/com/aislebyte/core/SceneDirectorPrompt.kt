package com.aislebyte.core

object SceneDirectorPrompt {
    fun build(context: AbstractStoryContext): String {
        val director = requireNotNull(context.director)
        if (CloudStoryboard.usesCueSlots(director)) return """
            Direct a brief interface malfunction after MIRA's ordinary helpful reply. Choose what first appears
            wrong and how a second visible change follows from it. Keep the horror in the interface.
            Choose opening and ending from the schema, each as one EFFECT__FACE. You may add middle and accent.
            Use each effect only once, even with a different face. Choose pace to make the timing feel deliberate.
            The app restores the screen. Return only the requested JSON fields. Omit unused slots.
            Abstract state: ${context.toCloudWire()}
        """.trimIndent()
        return """
        Direct one brief piece of interface horror. MIRA gives her usual helpful reply. An ordinary UI operation
        then behaves incorrectly: a cursor leaves a mark behind, a redraw happens on the wrong surface, or a
        delayed echo outlasts its source. Choose your own fault and let the next beat reveal its consequence.
        Give the malfunction a visual cause and recovery. Avoid possessiveness, rivalry, threatening dialogue
        and reactions to the user's relationships. A portrait is one possible display surface. Return the schema JSON only.
        Write a program of 2 to 4 PLAY:EFFECT:FACE:MILLISECONDS instructions separated by semicolons.
        FACE is ORIGINAL, SMILE or STARE. Use distinct allowed effects. Durations are 100..900ms;
        PAUSE, TEXT_GLITCH and AVATAR_FREEZE max 600ms; AVATAR_CLOSE_UP max 220ms. Reserve 300ms for
        recovery within 3000ms. Use only names offered in allowedEffects or a permitted paired cue.
        DOT_ARRIVAL can immediately follow STRAY_TYPING, PORTRAIT_LAG can immediately precede AVATAR_FREEZE:STARE,
        and IME_UNSETTLED can immediately precede PAUSE. Each needs its base capability (STRAY_TYPING,
        PORTRAIT_ABSENCE or REPLY_VOID respectively). RETURN_ECHO projects the familiar away-cursor caption.
        Optionally append HOST:NOTICE, HOST:FACE or HOST:ICON once each only when listed in allowedHosts.
        NOTICE and FACE require an actual later app exit. The device owns permissions, scheduling and restoration.
        Immediately after a visual PLAY you may add WITH:STATIC_CUT or WITH:SCRATCH_KEYS to play permitted sound
        during that beat. Never repeat a sound or attach sound to another sound.
        Refer to beats in visual tracks as OPENING and ENDING for 2 beats; OPENING, MIDDLE and ENDING for 3 beats; OPENING, MIDDLE, ACCENT and ENDING for 4 beats.
        Direct the chat interface after MIRA has finished an ordinary answer. Delivery sets the visual rhythm.
        Invent one small inconsistency in how the interface behaves. Decide what the player notices first
        and what a later beat changes about that first impression. Choose the surfaces, order, faces and
        pacing for this particular event. An ordinary face or an uneventful opening can serve the scene.
        Write an opening and payoff that still read together if the private on-device performer trims or rearranges the middle. It may adapt beat timings and the destination of an existing glyph to the exchange.
        Use recentOrders to vary the visible composition. A new target, drawing or trajectory can reuse a beat order.
        Changing just face, color or opacity does not distinguish a repeat. When traceFrom is present, you may
        use SLOT:RECALL:TARGET:WHEN in layers to revive the latest completed stroke on TITLE, REPLY, FIELD or
        permitted AVATAR. Allow at least 400ms. The device supplies its original geometry and motion locally.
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
        Pick an allowed opening and link it to a visible consequence on the same or another surface.
        Vary the failure between redraw, input echo, layout drift and timing, using only offered capabilities. Glyph travel, dimming and motifs are optional.
        At mild intensity favor a small hesitation. After an interrupted scene keep the next performance quiet.
        Choose the length of each beat in the program to control the pace.
        An optional backdrop names one beat to decorate. If ATMOSPHERE is a beat it provides its own backdrop.
        At intensityLimit 2 with TEXT_GLITCH allowed, you can carry one glyph through the scene. Choose glyph,
        origin and arrival together. Each point is SLOT__ANCHOR, using two selected beats in chronological order
        and different anchors (REPLY, BUBBLE or AVATAR). The same mark persists between beats and transfers at arrival.
        With ATMOSPHERE allowed, optional arrivalAction DIM briefly darkens the app exactly on arrival. Use a beat
        lasting at least 240 ms; avoid close-up on arrival or competing backdrops. Vary direction, spacing, face
        and payoff to fit recent events. A quiet transfer with no dim is equally valid.
        When motion is offered, write your own short choreography for the selected beats. Use it to link
        one surface's movement to a later response on another. motion is a string of instructions separated by semicolons:
        SLOT:SURFACE:X:Y:PEAK. X and Y are signed integer dp (-8..8); PEAK is the time of maximum offset (25..75 percent).
        Each movement starts and ends at rest. Up to two different surfaces per beat; use beats lasting at least 300ms.
        Use TITLE and REPLY, plus AVATAR only when AVATAR_CLOSE_UP is allowed. Never move a close-up beat.
        Example syntax: OPENING:TITLE:3:0:40;ENDING:REPLY:-4:2:65. Invent new coordinates and relationships.
        If layers is offered, compose a new visual program on the app's actual visible surfaces.
        Write up to 6 instructions separated by semicolons, at most two in parallel per selected beat:
        SLOT:OP:FROM:TO:WHEN:START:END:CYCLES. Use uppercase slot names. START and END are beat percentages
        (0..100); each of 1 or 2 cycles must last at least 200ms. Prefer 0:100:1.
        GHOST duplicates a faint offset strip; SLICE displaces a band; DIM shades a layer.
        To locate a defect precisely, append four percent edges after a colon, separated by the letter X (left, top, right, bottom). Edges are percentages
        of that surface, from 0 to 100. Each side spans at least 5%; area is at most 35% of the surface.
        MIRROR overlays a horizontal reflection inside that rectangle; WEAVE offsets its two halves in
        opposite directions. Both require a rectangle. GHOST, SLICE and DIM optionally accept one.
        Use the same FROM and TO (TITLE, REPLY or permitted AVATAR) for these five. A CURSOR takes no rectangle.
        Example: OPENING:WEAVE:AVATAR:AVATAR:ALWAYS:0:100:1:15X30X85X55.
        To author new shapes or movement, use WARP or TRACE, with the same source and destination.
        Both require a rectangle followed by :DXXDYXDEGREESXZOOMXOPACITYXPEAK (six integers separated by X).
        dx/dy are -25..25 percent of the rectangle, rotation -20..20 degrees, zoom 75..135 percent,
        opacity 8..55 percent, peak 25..75 percent of a cycle. Allow at least 400ms per cycle.
        WARP superimposes a transformed copy of the region. TRACE draws your own polyline; after the pose
        add :INK:PATH. INK is ASH, RUST or ICE. Use 2..8 points on a 0..10 grid, e.g. 0X8P3X2P10X7.
        A TRACE may end with :WRITE or :ERASE for a line that draws or unthreads over the beat.
        To carry its visual idea forward use SLOT:MORPH:SOURCE_SLOT:TARGET:RECT:PATH. Declare the source first:
        it must be the single stroke of an earlier beat. Give it a new rectangle and a different path with the
        same number of points. Corresponding points slide to the new positions through this beat. Ink, pose
        and the local reading/drafting condition carry over. Choose the surface and how the shape changes;
        a further beat can transform it again. MORPH needs at least 400ms and counts as one layer.
        FIELD is the visible conversation list and accepts TRACE only, never a route stop or cursor anchor.
        Example: OPENING:TRACE:FIELD:FIELD:READING:0:100:1:10X15X60X45:5X0X-8X110X42X60:ASH:0X8P3X2P10X7.
        Choose where the fault appears and where it recurs based on the scene you are directing.
        CURSOR travels between different visible anchors including INPUT; it needs TEXT_GLITCH.
        AVATAR needs AVATAR_CLOSE_UP. WHEN is ALWAYS, READING (empty draft) or DRAFTING (nonempty draft).
        The device resolves conditions privately. Compose timing and relationships, including pauses.
        If route is offered, carry one mark continuously across the entire scene. Write
        GLYPH__BEND__WHEN__LANDING__START__NEXT__FINAL with one stop per beat boundary (3 to 5 stops).
        Use DOT, RING, BLOCK or CURSOR; LINE, LEFT or RIGHT bend; ALWAYS, READING or DRAFTING.
        Each beat lasts at least 300ms. TITLE, REPLY and INPUT are anchors; AVATAR needs AVATAR_CLOSE_UP.
        Repeat a stop to dwell. For a quiet landing use NONE; DIM or SLICE lands halfway through a final
        beat of at least 400ms and affects the destination's pixels. INPUT only accepts NONE.
        To let a passing mark affect an intermediate stop, encode TARGET_BEND_ACTION_TIMING there, e.g.
        DOT__LINE__READING__NONE__TITLE__REPLY_RIGHT_SLICE_EARLY__AVATAR_LEFT_DIM_LATE__TITLE.
        Its incoming leg takes that bend and reaches the target at EARLY (40%), MID (50%) or LATE (60%).
        The mark waits while DIM or SLICE affects that surface, then departs on the next beat. Use at most two
        reactions total including the final landing. Reserve 200ms each for travel and reaction (500ms for EARLY/LATE).
        Leave INPUT, the first stop and the final stop unannotated.
        Example: RING__LEFT__READING__DIM__TITLE__INPUT__REPLY. Do not combine route with glyph/origin/arrival
        or a CURSOR layer. At most one other visual layer on each routed beat.
        An optional motif is five rows of five pixels joined into 25 letters (X ink, O blank).
        Optional fields in this request: ${CloudStoryboard.programOptions(director).joinToString()}.
        Omit unused fields. Reference only slots you actually populated. For a glyph, origin must precede
        arrival and the anchors must differ. If the full route does not fit, omit all glyph fields.
        The app validates timing and calculates intensity and recovery.
        Honor allowed capabilities and avoid the last performance when possible. Return no dialogue or commands.
        Abstract state: ${context.toCloudWire()}
        """.trimIndent()
    }
}
