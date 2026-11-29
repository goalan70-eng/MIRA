package com.aislebyte.mira.photos

import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoQuizTest {
    @Test fun extractsQuestionCountOnlyFromDirectQuizRequests() {
        for (request in listOf("내 사진으로 퀴즈 5문제 내줘", "내 사진으로 퀴즈 5개 만들어줘", "사진 퀴즈 5문제 부탁해",
            "Make a photo quiz with 5 questions", "Quiz me on my photos, 5 questions")) {
            assertEquals(request, "5", photoQuizCountInput(request))
        }
        assertNull(photoQuizCountInput("Don't make a photo quiz with 5 questions"))
        assertNull(photoQuizCountInput("사진 퀴즈 5개 만들지 마"))
        assertEquals("1", photoQuizCountInput("Make a 1-question quiz from my photos"))
        assertEquals("10", photoQuizCountInput("Make a 10-question quiz from my photos!"))
        assertNull(photoQuizCountInput("How do I make a 5-question quiz from my photos?"))
    }

    @Test fun englishMenuTitleCanStartAQuizFromChat() {
        assertTrue(isPhotoQuizRequest("Photo memory quiz"))
        assertTrue(isPhotoQuizRequest("Start my photo memory quiz"))
        assertTrue(isPhotoQuizRequest("사진 퀴즈 하고 싶어"))
        assertTrue(isPhotoQuizRequest("추억 퀴즈 시작해줘"))
        assertFalse(isPhotoQuizRequest("What is a photo memory quiz?"))
    }

    private val date = LocalDate.of(2024, 2, 29)
    private val seoul = QuizPhoto("seoul", date, 37.5665, 126.9780)

    @Test fun directorMayOnlyChooseFocusAndNumberOfOptions() {
        assertEquals(9, PhotoQuizRules.wireChoices.distinct().size)
        for (focus in QuizFocus.entries) for (n in 2..4) {
            val rule = PhotoQuizRules(focus, n)
            assertEquals(rule, PhotoQuizRules.parse("\"${focus.name}_$n\""))
            val q = buildPhotoQuiz(listOf(seoul), false, Random(8), rule).single()
            assertEquals(n, q.choices.distinct().size)
            assertEquals(1, q.choices.count { it == q.answer })
            assertEquals(focus != QuizFocus.DATE, q.answer.contains("Seoul"))
            assertEquals(focus != QuizFocus.PLACE, q.answer.contains("2024"))
        }
        assertEquals(PhotoQuizRules(QuizFocus.PLACE, 3), PhotoQuizRules.parse("PLACE_3"))
        for (bad in listOf(null, "\"DATE_5\"", "{\"score\":8}", "\"DATE_2\"\n\"UPLOAD\""))
            assertNull(PhotoQuizRules.parse(bad))
    }

    @Test fun dateOrLocationPreferencesCannotInventMissingMetadata() {
        val noLocation = seoul.copy(latitude = null, longitude = null)
        val dateQuestion = buildPhotoQuiz(listOf(noLocation), false, rules = PhotoQuizRules(QuizFocus.PLACE, 2)).single()
        assertTrue(dateQuestion.answer.contains("2024"))
        assertEquals(2, dateQuestion.choices.size)
        val placeQuestion = buildPhotoQuiz(listOf(seoul.copy(date = null)), false, rules = PhotoQuizRules(QuizFocus.DATE, 3)).single()
        assertTrue(placeQuestion.answer.contains("Seoul"))
        assertTrue(buildPhotoQuiz(listOf(noLocation.copy(date = null)), true).isEmpty())
    }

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

    @Test fun unknownPlaceUsesOnlyCaptureDateInBothLanguages() {
        val travel = QuizPhoto("trip", date, 0.0, -140.0)
        for (ko in listOf(false, true)) {
            val q = buildPhotoQuiz(listOf(travel), ko, Random(3)).single()
            assertEquals(if (ko) "2024년 2월 29일" else "February 29, 2024", q.answer)
            assertEquals(4, q.choices.distinct().size)
            assertFalse((q.choices + q.explanation).any { "°" in it || "GPS" in it })
        }
    }

    @Test fun gpsOnlyQuizUsesNearbyNamesInBothLanguages() {
        for ((photo, expected) in listOf(
            QuizPhoto("southPole", null, -90.0, -180.0) to ("Amundsen–Scott South Pole Station" to "아문센-스콧 기지"),
            QuizPhoto("paris", null, 48.86, 2.35) to ("Paris" to "파리"),
            QuizPhoto("suwon", null, 37.26, 127.008) to ("Suwon" to "수원시"),
            QuizPhoto("seoul", null, 37.614, 126.978) to ("Seoul" to "서울특별시"),
        )) for (ko in listOf(true, false)) {
            val q = buildPhotoQuiz(listOf(photo), ko, Random(3)).single()
            assertEquals(if (ko) expected.second else expected.first, q.answer)
            assertEquals(4, q.choices.distinct().size)
            assertEquals(1, q.choices.count { it == q.answer })
            assertFalse((q.choices + q.prompt + q.explanation).any { "°" in it || "coordinates" in it })
        }
    }

    @Test fun unrecognizedGpsAloneCannotBecomeAQuestion() {
        for ((lat, lon) in listOf(0.0 to -140.0, 0.0 to -180.0, 90.0 to 180.0)) {
            assertTrue(buildPhotoQuiz(listOf(QuizPhoto("remote", null, lat, lon)), false).isEmpty())
        }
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
        assertTrue(isTravelQuizScene(listOf("Coast" to 0.62f)))
        assertTrue(isTravelQuizScene(listOf("Harbor" to 0.72f, "Sunrise" to 0.68f)))
        assertFalse(isTravelQuizScene(listOf("Sky" to 0.99f, "Building" to 0.95f)))
        assertFalse(isTravelQuizScene(listOf("Lake" to 0.32f)))
        assertFalse(isTravelQuizScene(listOf("Temple" to 0.93f, "Receipt" to 0.84f)))
        assertFalse(isTravelQuizScene(emptyList()))
    }

    @Test fun generalMemoryFallbackAcceptsRealSubjectsWhileRejectingDocumentsAndBlanks() {
        assertTrue(isGeneralMemoryPhotoScene(listOf("Food" to 0.82f, "Tableware" to 0.74f)))
        assertTrue(isGeneralMemoryPhotoScene(listOf("Dog" to 0.91f)))
        assertFalse(isGeneralMemoryPhotoScene(listOf("Food" to 0.85f, "Menu" to 0.65f)))
        assertFalse(isGeneralMemoryPhotoScene(listOf("Text" to 0.70f, "Paper" to 0.60f)))
        assertFalse(isGeneralMemoryPhotoScene(listOf("Dog" to 0.50f)))
        assertFalse(isGeneralMemoryPhotoScene(emptyList()))
    }

    @Test fun cameraFoldersArePrioritizedBeforeDownloadsAndMessengers() {
        assertTrue(isPriorityQuizFolder("DCIM/Camera/"))
        assertTrue(isPriorityQuizFolder("DCIM/100MEDIA/"))
        assertTrue(isPriorityQuizFolder("Pictures/Trip/"))
        assertFalse(isPriorityQuizFolder("Download/"))
        assertFalse(isPriorityQuizFolder("Pictures/KakaoTalk/"))
        assertFalse(isPriorityQuizFolder("DCIM/Screenshots/"))
        assertFalse(isPriorityQuizFolder(""))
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
