package com.aislebyte.mira.photos

import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoQuizTest {
    private val date = LocalDate.of(2024, 2, 29)
    private val seoul = QuizPhoto("seoul", date, 37.5665, 126.9780)

    @Test fun combinedQuestionRequiresBothRecordedFacts() {
        for (ko in listOf(true, false)) {
            val question = buildPhotoQuiz(listOf(seoul), ko, Random(1)).single()
            val city = if (ko) "서울" else "Seoul"
            assertTrue(question.answer.contains(city))
            assertTrue(question.answer.contains("2024"))
            val (place, dateLabel) = question.answer.split(" · ")
            assertTrue(question.choices.any { it.startsWith(place) && it != question.answer })
            assertTrue(question.choices.any { it.endsWith(dateLabel) && it != question.answer })
            assertTrue(question.explanation.contains("GPS"))
        }
    }

    @Test fun missingAndInvalidMetadataOnlyYieldSupportedQuestions() {
        val photos = listOf(
            seoul.copy(id = "dateOnly", latitude = Double.NaN),
            seoul.copy(id = "placeOnly", date = null),
            QuizPhoto("unusable", null, 91.0, 0.0),
            QuizPhoto("missing", null, null, null),
            QuizPhoto("incomplete", null, 33.0, null),
            QuizPhoto("invalidLon", null, 33.0, Double.POSITIVE_INFINITY),
            seoul.copy(id = "dateOnly", latitude = null),
        )
        val byId = buildPhotoQuiz(photos, true, Random(2)).associateBy { it.photo.id }
        assertEquals(setOf("dateOnly", "placeOnly"), byId.keys)
        assertEquals("2024년 2월 29일", byId.getValue("dateOnly").answer)
        assertTrue(byId.getValue("placeOnly").answer.contains("서울"))
        assertFalse(byId.getValue("placeOnly").answer.contains("2024"))
    }

    @Test fun coordinatesOutsideNamedAreasAndAtPolesStayValidAndDistinct() {
        for ((lat, lon) in listOf(37.0 to 127.0, 48.86 to 2.35, -90.0 to -180.0, 90.0 to 180.0)) {
            val photo = QuizPhoto("other", null, lat, lon)
            val q = buildPhotoQuiz(listOf(photo), false, Random(3)).single()
            assertTrue(q.prompt.contains("coordinates"))
            assertTrue(q.answer.contains("%.2f".format(java.util.Locale.ROOT, lat)))
            assertEquals(4, q.choices.distinct().size)
            assertEquals(1, q.choices.count { it == q.answer })
        }
    }

    @Test fun locationMatchStopsAtTheCityCenterRadius() {
        val justInside = seoul.copy(id = "inside", date = null, latitude = 37.610)
        val justOutside = seoul.copy(id = "outside", date = null, latitude = 37.614)
        val byId = buildPhotoQuiz(listOf(justInside, justOutside), false, Random(4)).associateBy { it.photo.id }
        assertEquals("Near central Seoul", byId.getValue("inside").answer)
        assertTrue(byId.getValue("outside").prompt.contains("coordinates"))
    }

    @Test fun shuffleVariesAnswerPositionWithReproducibleSeeds() {
        val photos = listOf(seoul, seoul)
        val positions = (0 until 20).map {
            val question = buildPhotoQuiz(photos, true, Random(it)).single()
            assertEquals(4, question.choices.distinct().size)
            assertEquals(question, buildPhotoQuiz(photos, true, Random(it)).single())
            question.choices.indexOf(question.answer)
        }
        assertEquals(setOf(0, 1, 2, 3), positions.toSet())
    }

    @Test fun broadLabelsAndPrintedDocumentsCannotQualifyAsScenery() {
        assertTrue(isTravelQuizScene(listOf("Mountain" to 0.85f, "Sky" to 0.95f)))
        assertFalse(isTravelQuizScene(listOf("Sky" to 0.99f, "Building" to 0.95f)))
        assertFalse(isTravelQuizScene(listOf("Lake" to 0.32f)))
        assertFalse(isTravelQuizScene(listOf("Temple" to 0.93f, "Receipt" to 0.84f)))
        assertFalse(isTravelQuizScene(emptyList()))
    }

    @Test fun screenshotsAndScansAreSkippedWithoutExcludingScandinavia() {
        listOf("Pictures/Screenshots/", "Screen_Capture-01.jpg", "화면 캡처 01.png",
            "영수증.jpg", "Receipt-2024.png", "scans/").forEach { assertTrue(it, excludedQuizFile(it)) }
        listOf("Trip to Scandinavia", "IMG_20230101.jpg").forEach { assertFalse(it, excludedQuizFile(it)) }
    }

    @Test fun onlyDirectQuizRequestsMatch() {
        listOf("사진 퀴즈", "내 여행 사진으로 퀴즈 내줘", "내 갤러리 사진으로 퀴즈 내줘!", "사진으로 퀴즈 만들어 줘",
            "풍경 사진으로 퀴즈 내줘", "내 여행지 사진 퀴즈", "Quiz me on my landscape photos", "사진 퀴즈 시작해줘", "Quiz me on my photos!", "Start a gallery photo quiz.",
            "Make a quiz from my photos").forEach { assertTrue(it, isPhotoQuizRequest(it)) }
        listOf("사진 보여줘", "퀴즈 내줘", "사진 퀴즈 하지 마", "내 사진으로 퀴즈 안 할래",
            "‘사진 퀴즈’라고 말했어", "사진 퀴즈가 뭐야?", "Don't start a photo quiz",
            "What is a photo quiz?", "Explain how to create a photo quiz", "Show my photos",
            "quiz me on my photosensitivity").forEach { assertFalse(it, isPhotoQuizRequest(it)) }
    }
}
