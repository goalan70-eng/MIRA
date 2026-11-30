package com.aislebyte.core

/** Display-only instructions. There is no function lookup, arbitrary text or platform handle. */
enum class LayerTarget { TITLE, REPLY, AVATAR, INPUT, FIELD }
enum class LayerOp { GHOST, SLICE, DIM, CURSOR, MIRROR, WEAVE, WARP, TRACE }

/** Percent coordinates relative to one visible surface. */
data class LayerRegion(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    fun valid() = left in 0..95 && top in 0..95 && right in (left + 5)..100 &&
        bottom in (top + 5)..100 && (right - left) * (bottom - top) <= 3500

    companion object {
        fun parse(source: String): LayerRegion? {
            val fields = source.split('X')
            if (fields.size != 4) return null
            val edges = fields.map { it.toIntOrNull() ?: return null }
            return LayerRegion(edges[0], edges[1], edges[2], edges[3]).takeIf { it.valid() }
        }
    }
}
/** Peak pose of one overlay. Displacement is relative to its own rectangle. */
data class LayerPose(val dx: Int, val dy: Int, val degrees: Int, val zoom: Int, val opacity: Int, val peak: Int) {
    fun valid() = dx in -25..25 && dy in -25..25 && degrees in -20..20 && zoom in 75..135 &&
        opacity in 8..55 && peak in 25..75

    fun movesPixels() = dx != 0 || dy != 0 || degrees != 0 || zoom != 100

    fun weight(phase: Float): Float {
        val pivot = peak / 100f
        val u = (if (phase < pivot) phase / pivot else (1f - phase) / (1f - pivot)).coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }

    companion object {
        fun parse(code: String): LayerPose? {
            val parts = code.split('X').map { it.toIntOrNull() ?: return null }
            if (parts.size != 6) return null
            return LayerPose(parts[0], parts[1], parts[2], parts[3], parts[4], parts[5]).takeIf { it.valid() }
        }
    }
}

enum class TraceInk { ASH, RUST, ICE }

data class TracePoint(val x: Int, val y: Int)
enum class StrokePlayback { STILL, WRITE, ERASE }
data class StrokeOrigin(val beat: SceneEffect, val points: List<TracePoint>)
data class LayerTrace(val ink: TraceInk, val points: List<TracePoint>,
    val playback: StrokePlayback = StrokePlayback.STILL, val origin: StrokeOrigin? = null) {
    private fun validPath(path: List<TracePoint>) = path.size in 2..8 && path.all { it.x in 0..10 && it.y in 0..10 } &&
        path.zipWithNext().all { (a, b) -> a != b }

    fun valid() = validPath(points) && (origin == null || validPath(origin.points) &&
        origin.points.size == points.size && origin.points != points)

    companion object {
        fun parse(color: String, path: String): LayerTrace? {
            val ink = TraceInk.entries.find { it.name == color } ?: return null
            val points = path.split('P').map {
                val xy = it.split('X')
                if (xy.size != 2) return null
                TracePoint(xy[0].toIntOrNull() ?: return null, xy[1].toIntOrNull() ?: return null)
            }
            return LayerTrace(ink, points).takeIf { it.valid() }
        }
    }
}

enum class LayerWhen {
    ALWAYS, DRAFTING, READING;
    fun matches(drafting: Boolean) = when (this) {
        ALWAYS -> true
        DRAFTING -> drafting
        READING -> !drafting
    }
}

data class LayerCue(val op: LayerOp, val from: LayerTarget, val to: LayerTarget,
    val condition: LayerWhen, val start: Int, val end: Int, val cycles: Int, val region: LayerRegion? = null,
    val pose: LayerPose? = null, val trace: LayerTrace? = null) {
    fun valid(durationMs: Long): Boolean =
        start in 0..99 && end in (start + 1)..100 && cycles in 1..2 &&
            durationMs * (end - start) >= 200L * 100 * cycles &&
            (region == null || region.valid()) &&
            ((op == LayerOp.WARP || op == LayerOp.TRACE) == (pose != null)) &&
            ((op == LayerOp.TRACE) == (trace != null)) &&
            (pose == null || pose.valid() && durationMs * (end - start) >= 400L * 100 * cycles) &&
            (trace == null || trace.valid()) &&
            (op != LayerOp.WARP || pose?.movesPixels() == true) &&
            (LayerTarget.FIELD !in listOf(from, to) || op == LayerOp.TRACE) &&
            when (op) {
                LayerOp.CURSOR -> from != to && region == null
                LayerOp.MIRROR, LayerOp.WEAVE, LayerOp.WARP, LayerOp.TRACE -> from == to && from != LayerTarget.INPUT && region != null
                else -> from == to && from != LayerTarget.INPUT
            }

    fun enabled(drafting: Boolean) = condition.matches(drafting)

    /** Local time within one pass. Idle at both ends and throughout recovery. */
    fun phase(progress: Float): Float? {
        val percent = progress * 100f
        if (!percent.isFinite() || percent <= start || percent >= end) return null
        return ((percent - start) / (end - start) * cycles) % 1f
    }

    fun allowed(effects: Collection<SceneEffect>): Boolean =
        SceneEffect.ATMOSPHERE in effects &&
            (LayerTarget.AVATAR !in listOf(from, to) || SceneEffect.AVATAR_CLOSE_UP in effects) &&
            (op != LayerOp.CURSOR || SceneEffect.TEXT_GLITCH in effects)
}

enum class RouteBend { LINE, LEFT, RIGHT }
enum class RouteArrival { NONE, DIM, SLICE }

enum class ImpactTiming(val percent: Int) { EARLY(40), MID(50), LATE(60) }
data class RouteImpact(val bend: RouteBend, val action: RouteArrival, val timing: ImpactTiming)

data class SceneRoute(val glyph: SceneGlyph, val bend: RouteBend, val condition: LayerWhen,
    val arrival: RouteArrival, val stops: List<LayerTarget>, val impacts: Map<Int, RouteImpact> = emptyMap()) {
    fun valid(steps: List<SceneStep>): Boolean =
        LayerTarget.FIELD !in stops && steps.size in 2..4 && stops.size == steps.size + 1 && stops.distinct().size > 1 &&
            steps.all { it.durationMs >= 300 && it.layers.size <= 1 && it.layers.none { cue -> cue.op == LayerOp.CURSOR } } &&
            (arrival == RouteArrival.NONE || (stops.last() != LayerTarget.INPUT && steps.last().durationMs >= 400)) &&
            impacts.size + (if (arrival == RouteArrival.NONE) 0 else 1) <= 2 &&
            impacts.all { (stop, impact) ->
                stop in 1 until stops.lastIndex && stops[stop] != LayerTarget.INPUT && impact.action != RouteArrival.NONE &&
                    steps[stop - 1].durationMs * minOf(impact.timing.percent, 100 - impact.timing.percent) >= 200L * 100
            }

    fun leg(index: Int): RouteLeg {
        val last = index == stops.size - 2
        val impact = impacts[index + 1]
        return RouteLeg(glyph, impact?.bend ?: bend, condition, stops[index], stops[index + 1], index == 0, last,
            impact?.action ?: if (last) arrival else RouteArrival.NONE, impact?.timing ?: ImpactTiming.MID)
    }

    companion object {
        fun parse(source: String): SceneRoute? {
            if (source.length !in 1..128) return null
            val parts = source.split("__")
            if (parts.size !in 7..9) return null
            val glyph = SceneGlyph.entries.find { it.name == parts[0] } ?: return null
            val bend = RouteBend.entries.find { it.name == parts[1] } ?: return null
            val whenActive = LayerWhen.entries.find { it.name == parts[2] } ?: return null
            val arrival = RouteArrival.entries.find { it.name == parts[3] } ?: return null
            val impacts = mutableMapOf<Int, RouteImpact>()
            val names = parts.drop(4)
            val stops = names.mapIndexed { index, name ->
                val fields = name.split('_')
                val target = LayerTarget.entries.find { it.name == fields[0] } ?: return null
                if (fields.size > 1) {
                    if (fields.size != 4 || index !in 1 until names.lastIndex) return null
                    val curve = RouteBend.entries.find { it.name == fields[1] } ?: return null
                    val action = RouteArrival.entries.find { it.name == fields[2] && it != RouteArrival.NONE } ?: return null
                    val timing = ImpactTiming.entries.find { it.name == fields[3] } ?: return null
                    impacts[index] = RouteImpact(curve, action, timing)
                }
                target
            }
            return SceneRoute(glyph, bend, whenActive, arrival, stops, impacts)
        }
    }
}

data class RouteLeg(val glyph: SceneGlyph, val bend: RouteBend, val condition: LayerWhen,
    val from: LayerTarget, val to: LayerTarget, val first: Boolean, val last: Boolean, val arrival: RouteArrival,
    val timing: ImpactTiming = ImpactTiming.MID) {
    fun travelAt(progress: Float): Float = if (arrival == RouteArrival.NONE) progress.coerceIn(0f, 1f)
        else (progress * 100f / timing.percent).coerceIn(0f, 1f)

    fun arrivalLayer(): LayerCue? {
        val op = when (arrival) {
            RouteArrival.NONE -> return null
            RouteArrival.DIM -> LayerOp.DIM
            RouteArrival.SLICE -> LayerOp.SLICE
        }
        return LayerCue(op, to, to, condition, timing.percent, 100, 1)
    }
}

enum class SceneOutlet { NOTICE, FACE, ICON }

/** Null outlets identify an older storyboard. An authored program must explicitly request each outlet. */
internal data class SandboxScore(val beats: List<SceneStep>, val outlets: Set<SceneOutlet>)

internal object SceneSandbox {
    private val play = Regex("PLAY:([A-Z_]+):(ORIGINAL|SMILE|STARE):([1-9][0-9]{2,3})")

    fun score(source: String, context: DirectorContext, issue: (String) -> Unit = {}): SandboxScore? {
        if (source.length !in 1..320 || context.trigger != EventTrigger.CHAT) return null
        val instructions = source.split(';').map(String::trim).filter(String::isNotEmpty)
        if (instructions.isEmpty()) {
            issue("program: use 2 to 4 distinct allowed PLAY instructions.")
            return null
        }
        val beats = mutableListOf<SceneStep>()
        val outlets = mutableSetOf<SceneOutlet>()
        // The director also writes the visual-track beat name instead of PLAY. That is accepted only
        // when the name is the one this position has, so the order is never ambiguous.
        val slots = when (instructions.count { !it.startsWith("HOST:") && !it.startsWith("WITH:") }) {
            2 -> listOf("OPENING", "ENDING")
            3 -> listOf("OPENING", "MIDDLE", "ENDING")
            4 -> listOf("OPENING", "MIDDLE", "ACCENT", "ENDING")
            else -> emptyList()
        }
        for ((index, instruction) in instructions.withIndex()) {
            fun reject(reason: String): SandboxScore? {
                issue("program instruction ${index + 1}: $reason")
                return null
            }
            if (instruction.startsWith("HOST:")) {
                val outlet = SceneOutlet.entries.find { it.name == instruction.removePrefix("HOST:") }
                    ?: return reject("use only offered allowedHosts after at least 2 PLAY instructions.")
                if (beats.size < 2 || outlet !in context.outlets || !outlets.add(outlet)) {
                    return reject("append each allowed HOST at most once after 2 to 4 PLAY instructions.")
                }
                continue
            }
            if (instruction.startsWith("WITH:")) {
                val beat = beats.lastOrNull()
                    ?: return reject("place WITH immediately after a visual PLAY instruction.")
                val sound = SceneEffect.enabledEffects.find { it.name == instruction.removePrefix("WITH:") &&
                    it.illusion == IllusionChannel.SOUND && it in context.effects }
                    ?: return reject("use an offered sound effect with WITH, or omit WITH.")
                if (outlets.isNotEmpty() || beat.sound != null || beat.effect.illusion == IllusionChannel.SOUND) {
                    return reject("attach at most one WITH sound directly after a visual PLAY instruction.")
                }
                beats[beats.lastIndex] = beat.copy(sound = sound)
                continue
            }
            if (beats.size == 4) return reject("use at most 4 PLAY instructions.")
            if (outlets.isNotEmpty()) return reject("place HOST instructions after all PLAY instructions.")
            val slot = slots.getOrNull(beats.size)
            val written = if (slot != null && instruction.startsWith("$slot:")) "PLAY:" + instruction.substringAfter(':') else instruction
            val fields = play.matchEntire(written)?.groupValues ?: return reject("expected PLAY:EFFECT:FACE:MILLISECONDS, with an integer duration and no unit.")
            val effect = SceneEffect.enabledEffects.find { it.name == fields[1] && it.capability in context.effects }
                ?: return reject("select an effect from allowedEffects or a permitted paired cue.")
            val duration = fields[3].toLong()
            if (duration !in 100..SceneRules.maxStepDuration(effect)) return reject("use 100..${SceneRules.maxStepDuration(effect)} milliseconds for ${effect.name}.")
            beats += SceneStep(effect, duration, SceneFace.valueOf(fields[2]))
        }
        if (beats.size !in 2..4) {
            issue("program: use 2 to 4 distinct allowed PLAY instructions.")
            return null
        }
        return SandboxScore(beats, outlets)
    }

    fun parse(source: String, beats: Map<String, SceneEffect>, reusable: LayerCue?, issue: (String) -> Unit): Map<String, List<LayerCue>>? {
        if (source.length !in 1..320) return null
        val slots = beats.keys.toList()
        val instructions = source.split(';').map(String::trim).filter(String::isNotEmpty)
        if (instructions.isEmpty() || instructions.size > 6) {
            issue("layers: use 1 to 6 instructions, at most 2 per populated beat.")
            return null
        }
        val tracks = mutableMapOf<String, MutableList<LayerCue>>()
        for ((index, instruction) in instructions.withIndex()) {
            val fields = instruction.split(':')
            val slot = fields[0].lowercase()
            if (slot !in slots) {
                issue("layers instruction ${index + 1}: use only populated slots (${slots.joinToString { it.uppercase() }}).")
                return null
            }
            val track = tracks.getOrPut(slot) { mutableListOf() }
            if (track.size >= 2) {
                issue("layers instruction ${index + 1}: at most 2 layers per beat.")
                return null
            }
            if (fields.getOrNull(1) == "MORPH") {
                // Resolve only a previously declared stroke from a strictly earlier beat.
                val sourceSlot = fields.getOrNull(2)?.lowercase()
                val parent = tracks[sourceSlot]?.singleOrNull { it.trace != null }
                val sourceTrace = parent?.trace
                if (fields.size != 6 || sourceSlot == null || sourceTrace == null ||
                    slots.indexOf(sourceSlot) >= slots.indexOf(slot)) {
                    issue("MORPH needs an earlier slot containing exactly one declared stroke: SLOT:MORPH:SOURCE:TARGET:RECT:PATH.")
                    return null
                }
                val target = LayerTarget.entries.find { it.name == fields[3] && it != LayerTarget.INPUT } ?: run {
                    issue("layers instruction ${index + 1}: MORPH target must be TITLE, REPLY, AVATAR or FIELD.")
                    return null
                }
                val region = LayerRegion.parse(fields[4]) ?: run {
                    issue("layers instruction ${index + 1}, rectangle: 0..100 edges L X T X R X B, spans >=5, area <=35%.")
                    return null
                }
                val path = LayerTrace.parse(sourceTrace.ink.name, fields[5])
                val morph = path?.copy(origin = StrokeOrigin(beats.getValue(sourceSlot), sourceTrace.points))
                if (morph == null || !morph.valid()) {
                    issue("MORPH needs a different destination path with exactly ${sourceTrace.points.size} points on the 0..10 grid.")
                    return null
                }
                track += parent.copy(from = target, to = target, start = 0, end = 100, cycles = 1, region = region, trace = morph)
                continue
            }
            if (fields.getOrNull(1) == "RECALL") {
                if (fields.size != 4 || reusable == null) {
                    issue("layers instruction ${index + 1}: RECALL is only available when traceFrom is present and uses SLOT:RECALL:TARGET:WHEN.")
                    return null
                }
                val target = LayerTarget.entries.find { it.name == fields[2] } ?: run {
                    issue("layers instruction ${index + 1}: RECALL target must be TITLE, REPLY, FIELD or permitted AVATAR.")
                    return null
                }
                val condition = LayerWhen.entries.find { it.name == fields[3] } ?: run {
                    issue("layers instruction ${index + 1}: WHEN must be ALWAYS, READING or DRAFTING.")
                    return null
                }
                track += reusable.copy(from = target, to = target, condition = condition, start = 0, end = 100, cycles = 1,
                    trace = reusable.trace?.copy(origin = null))
                continue
            }
            if (fields.size !in 8..13 || fields.size == 11) {
                issue("layers instruction ${index + 1}: use SLOT:OP:FROM:TO:WHEN:START:END:CYCLES with optional rectangle, pose and trace fields.")
                return null
            }
            val region = fields.getOrNull(8)?.let { raw -> LayerRegion.parse(raw) ?: run {
                issue("layers instruction ${index + 1}, rectangle: 0..100 edges L X T X R X B, spans >=5, area <=35%.")
                return null
            } }
            val pose = fields.getOrNull(9)?.let { raw -> LayerPose.parse(raw) ?: run {
                issue("layers instruction ${index + 1}, pose: dx/dy -25..25, degrees -20..20, zoom 75..135, opacity 8..55, peak 25..75.")
                return null
            } }
            val playback = fields.getOrNull(12)?.let { code ->
                StrokePlayback.entries.find { it.name == code } ?: run {
                    issue("layers instruction ${index + 1}: optional stroke playback must be WRITE or ERASE.")
                    return null
                }
            } ?: StrokePlayback.STILL
            val trace = if (fields.size >= 12) LayerTrace.parse(fields[10], fields[11])?.copy(playback = playback) ?: run {
                issue("layers instruction ${index + 1}, stroke: ASH, ICE or RUST; 2..8 points on a 0..10 grid; adjacent points must differ.")
                return null
            } else null
            val op = LayerOp.entries.find { it.name == fields[1] } ?: run {
                issue("layers instruction ${index + 1}: op must be GHOST, SLICE, DIM, CURSOR, MIRROR, WEAVE, WARP or TRACE.")
                return null
            }
            val from = LayerTarget.entries.find { it.name == fields[2] } ?: run {
                issue("layers instruction ${index + 1}: target must be TITLE, REPLY, AVATAR, INPUT or FIELD.")
                return null
            }
            val to = LayerTarget.entries.find { it.name == fields[3] } ?: run {
                issue("layers instruction ${index + 1}: target must be TITLE, REPLY, AVATAR, INPUT or FIELD.")
                return null
            }
            val condition = LayerWhen.entries.find { it.name == fields[4] } ?: run {
                issue("layers instruction ${index + 1}: WHEN must be ALWAYS, READING or DRAFTING.")
                return null
            }
            val start = fields[5].toIntOrNull()
            val end = fields[6].toIntOrNull()
            val cycles = fields[7].toIntOrNull()
            if (start == null || end == null || cycles == null) {
                issue("layers instruction ${index + 1}: START, END and CYCLES must be integers.")
                return null
            }
            track += LayerCue(op, from, to, condition, start, end, cycles, region, pose, trace)
        }
        return tracks
    }
}
