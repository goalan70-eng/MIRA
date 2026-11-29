package com.aislebyte.mira.ai

import com.aislebyte.core.DirectedGame
import com.aislebyte.core.PocketGenre
import com.aislebyte.core.parseDirectedGame
import com.google.firebase.ai.type.Schema
import org.json.JSONException
import org.json.JSONObject

/** Gemini receives typed slots. Both wire formats pass through the same game sandbox validator. */
internal object CloudAdventureFormat {
    private val drawing = Schema.obj(mapOf(
        "ink" to Schema.enumeration(listOf("ASH", "ICE", "RUST")),
        "points" to Schema.array(Schema.obj(mapOf("x" to Schema.integer(), "y" to Schema.integer()))),
    ))
    private val choice = Schema.obj(mapOf("label" to Schema.string(), "target" to Schema.integer(), "points" to Schema.integer()))
    val schema = Schema.obj(mapOf("title" to Schema.string(), "cover" to drawing, "scenes" to Schema.array(
        Schema.obj(mapOf("line" to Schema.string(), "choices" to Schema.array(choice), "drawing" to drawing), listOf("drawing"))
    )))

    fun prompt(brief: String, ko: Boolean) = """
        Direct a playable branching conversation in ${if (ko) "Korean" else "English"}. Game brief: $brief
        Invent a short title and 3 to 8 scenes. Index scenes by their zero-based position; start at 0.
        Each scene has a line spoken by MIRA (up to 200 characters), and either 2-4 choices or an empty choices array for an ending.
        Each choice has a short label, target (integer index of an existing later scene), and points (-3..3).
        All scenes must be reachable from scene 0. Provide at least two distinct reachable endings. Multiple routes may merge.
        For example, with five scenes, 0 can lead to 1 or 2; 1 and 2 can lead to endings 3 and 4.
        Draw a cover and optionally a scene symbol. Use 2-8 points per drawing, each x and y integer 0..10, no adjacent repeated point.
        Use plain single-line text without vertical bars or markup.
    """.trimIndent()

    private fun JSONObject.label(key: String): String {
        val value = get(key)
        require(value is String && '|' !in value && value.none(Char::isISOControl))
        return value.trim()
    }

    private fun JSONObject.number(key: String): Int {
        val raw = get(key)
        if (raw is Int) return raw
        if (raw is Number) {
            val asInt = raw.toInt()
            if (raw.toDouble() == asInt.toDouble()) return asInt
        }
        throw IllegalArgumentException()
    }

    private fun art(obj: JSONObject): String {
        val points = obj.getJSONArray("points")
        require(points.length() in 2..8)
        val path = (0 until points.length()).joinToString("P") { i ->
            val p = points.getJSONObject(i)
            "${p.number("x")}X${p.number("y")}"
        }
        return "ART|${obj.label("ink")}|$path"
    }

    private fun stripJsonFence(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val lines = trimmed.replace("\r\n", "\n").lines()
        val body = lines.drop(1)
        val end = body.indexOfLast { it.trim().startsWith("```") }
        return (if (end >= 0) body.take(end) else body).joinToString("\n").trim()
    }

    fun parse(raw: String, brief: String): DirectedGame? {
        if (raw.length !in 1..16000) return null
        return try {
            val obj = JSONObject(stripJsonFence(raw))
            val scenes = obj.getJSONArray("scenes")
            require(scenes.length() in 3..8)
            val wire = buildString {
                appendLine("FORMAT|SCENES")
                appendLine(art(obj.getJSONObject("cover")))
                appendLine(obj.label("title"))
                for (id in 0 until scenes.length()) {
                    val node = scenes.getJSONObject(id)
                    val choices = node.getJSONArray("choices")
                    require(choices.length() in 0..4)
                    val kind = if (choices.length() == 0) "END" else "NODE"
                    appendLine("$kind|$id|${node.label("line")}")
                    if (!node.isNull("drawing")) appendLine(art(node.getJSONObject("drawing")))
                    for (i in 0 until choices.length()) {
                        val c = choices.getJSONObject(i)
                        appendLine("PICK|${c.label("label")}|${c.number("target")}|${c.number("points")}")
                    }
                }
            }
            parseDirectedGame(wire, brief, PocketGenre.STORY)
        } catch (_: JSONException) { null } catch (_: IllegalArgumentException) { null }
    }
}
