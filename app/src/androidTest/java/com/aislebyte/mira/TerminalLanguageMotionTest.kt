package com.aislebyte.mira

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.aislebyte.mira.ui.TerminalLanguageSweep
import org.junit.Rule
import org.junit.Test

class TerminalLanguageMotionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun scanOnlyRunsOnNewSelectionAndReducedMotionSuppressesIt() {
        val serial = mutableIntStateOf(4)
        val reduced = mutableStateOf(false)
        compose.setContent { TerminalLanguageSweep(serial.intValue, reduced.value, Modifier.fillMaxSize()) }
        val scan = compose.onNodeWithTag("terminal_language_sweep")
        scan.assertDoesNotExist()
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnUiThread { serial.intValue++ }
            compose.mainClock.advanceTimeBy(160)
            scan.assertIsDisplayed()
            compose.mainClock.advanceTimeBy(800)
            scan.assertDoesNotExist()
            compose.runOnUiThread { reduced.value = true; serial.intValue++ }
            compose.mainClock.advanceTimeBy(160)
            scan.assertDoesNotExist()
        } finally { compose.mainClock.autoAdvance = true }
    }
}
