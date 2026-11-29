package com.aislebyte.mira.documents

import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.CompletedAvatarOnboardingRule
import com.aislebyte.mira.MainActivity
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExternalDocumentShareTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)

    @Test fun opensGrantedTxtAfterConsent() = verify(pdf = false)

    @Test fun opensGrantedPdfAfterConsent() {
        assumeTrue(Build.VERSION.SDK_INT >= 35)
        verify(pdf = true)
    }

    private fun verify(pdf: Boolean) {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val component = "${instrument.context.packageName}/${DocumentShareFixtureActivity::class.java.name}"
        val matchesText = hasText(DocumentShareFixtureActivity.TEXT, substring = true)
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("chat_input").fetchSemanticsNodes().isNotEmpty() }
        instrument.uiAutomation.executeShellCommand("am start -W -n $component --ez pdf $pdf")
            .let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { stream -> stream.readBytes() } }
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("shared_media_open").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("secure_document_panel").assertDoesNotExist()
        compose.onNodeWithTag("shared_media_open").performClick()
        compose.waitUntil(15_000) { compose.onAllNodes(matchesText).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("secure_document_close").performClick()
        compose.onNodeWithTag("secure_document_panel").assertDoesNotExist()
    }
}
