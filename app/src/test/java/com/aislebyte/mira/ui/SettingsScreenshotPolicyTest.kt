package com.aislebyte.mira.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsScreenshotPolicyTest {
    private val bounds = ScreenshotBounds(20f, 50f, 180f, 90f)
    private val alternatives = listOf("사용 정보 접근", "Usage access")

    @Test
    fun acceptsKoreanSpacingAndPunctuationVariations() {
        val result = locateScreenshotLabel(listOf(ScreenshotTextLine("「사용정보 접근」", bounds)), alternatives)
        assertEquals(ScreenshotLabelMatch.Found(bounds), result)
    }

    @Test
    fun acceptsAnEnglishLabelWithCaseAndSpacingVariations() {
        val result = locateScreenshotLabel(listOf(ScreenshotTextLine("  USAGE  access:  ", bounds)), alternatives)
        assertEquals(ScreenshotLabelMatch.Found(bounds), result)
    }

    @Test
    fun rejectsASettingsDescriptionContainingTheLabel() {
        val lines = listOf(
            ScreenshotTextLine("Allow usage access when needed", bounds),
            ScreenshotTextLine("사용 정보 접근을 허용합니다.", bounds)
        )
        assertEquals(ScreenshotLabelMatch.NoMatch, locateScreenshotLabel(lines, alternatives))
    }

    @Test
    fun rejectsMultipleCandidatesEvenWhenOnlyOneHasBounds() {
        val lines = listOf(ScreenshotTextLine("사용 정보 접근", bounds), ScreenshotTextLine("Usage access", null))
        assertEquals(ScreenshotLabelMatch.Ambiguous, locateScreenshotLabel(lines, alternatives))
    }

    @Test
    fun rejectsUnreadableOrZeroAreaMatchGeometry() {
        val lines = listOf(ScreenshotTextLine("Usage access", ScreenshotBounds(30f, 50f, 30f, 90f)))
        assertEquals(ScreenshotLabelMatch.NoMatch, locateScreenshotLabel(lines, alternatives))
    }

    @Test
    fun mapsPortraitScreenshotBoundsAcrossHorizontalLetterboxing() {
        val mapped = screenshotBoundsInPreview(bounds, 200, 400, 300, 400)
        assertEquals(ScreenshotBounds(70f, 50f, 230f, 90f), mapped)
    }

    @Test
    fun mapsLandscapeScreenshotBoundsAcrossVerticalLetterboxingAndClipsTheBox() {
        val mapped = screenshotBoundsInPreview(ScreenshotBounds(-10f, 50f, 180f, 450f), 800, 400, 400, 300)
        assertEquals(ScreenshotBounds(0f, 75f, 90f, 250f), mapped)
    }
}
