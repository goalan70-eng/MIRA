package com.aislebyte.core

import org.junit.Assert.*
import org.junit.Test

class GlitchReviewTest {
    private val prefs = DirectorPreferences(true,true,true,true,false)
    private val dc = SceneRules.context(prefs,2,EventTrigger.CHAT)!!
    private val draft = CloudStoryboard.compile("""{"style":"FRACTURE","delivery":"BRIGHT","pace":"EVEN","opening":"PAUSE__ORIGINAL","middle":"TEXT_GLITCH__SMILE","ending":"EDGE_SHADOW__STARE"}""", dc).proposal!!

    @Test fun editsCanStartAtDifferentBeatsAndOnlyValidatedOptionsCanExecute() {
        val choices = GlitchReview.options(draft,dc)
        assertSame(draft, choices["KEEP"])
        assertTrue(choices.containsKey("SKIP"))
        assertNull(choices["SKIP"])
        for (key in listOf("BORROWED_DOT_FIRST","LATE_PORTRAIT_FIRST","UNFINISHED_WORD_FIRST","BORROWED_DOT_SECOND")) {
            val p = choices.getValue(key)!!
            assertTrue(SceneRules.valid(p.scene!!,p.durationMs,p.intensity,dc))
            val untouched = if (key.endsWith("FIRST")) 2 else 0
            assertEquals(draft.scene!!.steps[untouched],p.scene.steps[untouched])
            assertEquals(key,GlitchReview.readChoice("""{"choice":"$key"}""",choices.keys))
        }
        for (bad in listOf("""{"choice":"BORROWED_DOT_THIRD"}""", """{"choice":"KEEP","command":"OPEN"}""",
            """{"choice":"KEEP","choice":"SKIP"}""","KEEP",null)) assertNull(GlitchReview.readChoice(bad,choices.keys))
        val blocked = dc.copy(effects = dc.effects - SceneEffect.STRAY_TYPING - SceneEffect.PORTRAIT_ABSENCE - SceneEffect.REPLY_VOID)
        assertEquals(setOf("KEEP","SKIP"),GlitchReview.options(draft,blocked).keys)
        val order = choices.getValue("BORROWED_DOT_FIRST")!!.scene!!.steps.map { it.effect }
        assertFalse("BORROWED_DOT_FIRST" in GlitchReview.options(draft,dc.copy(recentOrders=listOf(order))))
    }
}
