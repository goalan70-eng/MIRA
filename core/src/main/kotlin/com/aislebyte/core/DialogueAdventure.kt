package com.aislebyte.core

data class DialogueFork(val line: String, val replies: List<String>)
data class DialogueAdventure(val title: String, val forks: List<DialogueFork>, val endings: List<String>)

internal fun adventurePrompt(theme: String, ko: Boolean) = """
    Write a branching conversation game in ${if (ko) "Korean" else "English"}. MIRA plays a character.
    Return exactly eight lines. No markdown, labels or extra commentary.
    Line 1: short title.
    Lines 2-4 each have three fields: MIRA's spoken line|Player reply A|Player reply B
    Line 2 opens the scene. Lines 3 and 4 react to reply A and B respectively and give new choices.
    Lines 5-8 are four different one-sentence endings for the paths AA, AB, BA and BB in order.
    Keep replies short. Make each consequence follow from both choices.
    Player's game brief: ${theme.take(240).replace(Regex("""\s+"""), " ")}
""".trimIndent()

internal fun parseAdventure(raw: String): DialogueAdventure? {
    if (raw.length > 2400) return null
    val rows = raw.trim().lines().map(String::trim)
    if (rows.size != 8 || !plainField(rows[0], 60) || '|' in rows[0]) return null
    val forks = rows.subList(1, 4).map { row ->
        val fields = row.split('|').map(String::trim)
        if (fields.size != 3 || !plainField(fields[0], 200)) return null
        val replies = fields.drop(1)
        if (replies.any { !plainField(it, 80) } || replies[0].equals(replies[1], true)) return null
        DialogueFork(fields[0], replies)
    }
    val endings = rows.drop(4)
    if (endings.any { !plainField(it, 200) || '|' in it } || endings.distinctBy { it.lowercase() }.size != 4 ||
        forks.distinctBy { it.line.lowercase() }.size != 3) return null
    return DialogueAdventure(rows.first(), forks, endings)
}
