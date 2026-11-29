package com.aislebyte.mira

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aislebyte.mira.appearance.AppearanceSettings
import com.aislebyte.mira.rooms.MemoryCorrection
import com.aislebyte.mira.ui.*
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic persistence outcomes, no private records or model calls. */
@RunWith(AndroidJUnit4::class)
class MemoryCorrectionPresentationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun failedWritePreservesEditAndStorageReopenAllowsSuccessfulRetry() {
        var open by mutableStateOf(true)
        var ready by mutableStateOf(true)
        var attempts = 0
        var reopens = 0
        var saved = ""
        compose.setContent { MiraTheme(AppearanceSettings()) {
            if (open) MemoryCorrectionDialog("합성 원문", true, ready, { reopens++; ready = true }, { text, _ ->
                attempts++
                if (attempts == 1) { ready = false; MemoryCorrection.NOT_SAVED } else { saved = text; MemoryCorrection.SAVED }
            }, { open = false })
        } }
        compose.onNodeWithTag("memory_correction_input").performTextReplacement("합성 수정 발언")
        compose.onNodeWithTag("memory_correction_save").performClick()
        compose.onNodeWithTag("memory_correction_error").assertExists()
        compose.onNodeWithTag("memory_correction_input").assertTextContains("합성 수정 발언")
        compose.onNodeWithTag("memory_correction_save").assertIsNotEnabled()
        compose.onNodeWithTag("memory_correction_reopen").performClick()
        compose.onNodeWithTag("memory_correction_input").assertTextContains("합성 수정 발언")
        compose.onNodeWithTag("memory_correction_save").performClick()
        compose.onNodeWithTag("memory_correction_input").assertDoesNotExist()
        assertEquals(2, attempts); assertEquals(1, reopens); assertEquals("합성 수정 발언", saved)
    }

    @Test fun pendingWriteDisablesDuplicateSubmissionButCancelRemainsUsable() {
        var open by mutableStateOf(true)
        var attempts = 0
        val gate = CompletableDeferred<MemoryCorrection>()
        compose.setContent { MiraTheme(AppearanceSettings()) {
            if (open) MemoryCorrectionDialog("합성 원문", true, true, {}, { _, _ -> attempts++; gate.await() }, { open = false })
        } }
        compose.onNodeWithTag("memory_correction_save").performClick()
        compose.onNodeWithTag("memory_correction_save").assertIsNotEnabled()
        compose.onNodeWithTag("memory_correction_input").assertIsNotEnabled()
        compose.onNodeWithTag("memory_correction_cancel").performClick()
        compose.onNodeWithTag("memory_correction_input").assertDoesNotExist()
        assertEquals(1, attempts)
        gate.complete(MemoryCorrection.SAVED)
    }

    @Test fun olderBackupsAreErasedOnlyAfterTheSecondExplicitSave() {
        var open by mutableStateOf(true)
        val erase = mutableListOf<Boolean>()
        compose.setContent { MiraTheme(AppearanceSettings()) {
            if (open) MemoryCorrectionDialog("합성 원문", true, true, {}, { _, allowed ->
                erase += allowed
                if (allowed) MemoryCorrection.SAVED else MemoryCorrection.NEEDS_LEGACY_ERASE
            }, { open = false })
        } }
        compose.onNodeWithTag("memory_correction_save").performClick()
        compose.onNodeWithTag("memory_correction_legacy").assertExists()
        compose.onNodeWithTag("memory_correction_input").assertExists()
        compose.onNodeWithTag("memory_correction_save").assertTextContains("백업 삭제 후 저장").performClick()
        compose.onNodeWithTag("memory_correction_input").assertDoesNotExist()
        assertEquals(listOf(false, true), erase)
    }

    @Test fun unexpectedWriteFailureStaysInEditorWithOriginalEdit() {
        val longEdit = "보존할 합성 수정 ".repeat(60)
        compose.setContent { MiraTheme(AppearanceSettings()) {
            MemoryCorrectionDialog("합성 원문", true, true, {}, { _, _ -> error("synthetic write failure") }, {})
        } }
        compose.onNodeWithTag("memory_correction_input").performTextReplacement(longEdit)
        compose.onNodeWithTag("memory_correction_save").performClick()
        compose.onNodeWithTag("memory_correction_error").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("memory_correction_input").assertTextContains(longEdit)
        compose.onNodeWithTag("memory_correction_save").assertIsEnabled()
    }
}
