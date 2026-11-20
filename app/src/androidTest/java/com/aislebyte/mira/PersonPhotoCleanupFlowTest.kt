package com.aislebyte.mira

import android.content.ContentValues
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import com.aislebyte.mira.photos.PersonPhotoGalleryAccess
import com.aislebyte.mira.photos.PersonPhotoSearchFilter
import com.aislebyte.mira.photos.listPersonPhotoGallery
import com.aislebyte.mira.photos.personPhotoGalleryAccess
import kotlinx.coroutines.runBlocking
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PersonPhotoCleanupFlowTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)

    @Test
    fun findsTheFaceThenMovesOnlyTheReviewedSelectionAfterAndroidConfirmation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val resolver = instrumentation.targetContext.contentResolver
        val cleanup = mutableListOf<Uri>()

        fun fixture(
            label: String,
            face: String = "nasa-eileen-collins.png",
            folder: String = "MiraTests",
        ): Pair<Uri, String> {
            val name = "mira-$label-${UUID.randomUUID().toString().take(8)}.png"
            val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/$folder")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }))
            cleanup += uri
            instrumentation.context.assets.open("person_photo_fixtures/$face").use { input ->
                checkNotNull(resolver.openOutputStream(uri, "w")).use { input.copyTo(it) }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return uri to name
        }

        fun status(uri: Uri): Int? = resolver.query(uri, arrayOf(MediaStore.MediaColumns.IS_TRASHED), Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        }, null)?.use { if (it.moveToFirst()) it.getInt(0) else null }

        try {
            val reference = fixture("reference")
            val candidate = fixture("candidate")
            val untouched = fixture("untouched", folder = "MiraTestsOtherAlbum")
            val otherPerson = fixture("different", "nasa-sally-ride.jpg")
            val vm = ViewModelProvider(compose.activity)[MiraViewModel::class.java]
            compose.waitUntil(10_000) { vm.state.value.loaded && compose.onNodeWithTag("chat_input").isDisplayed() }
            compose.onNodeWithTag("chat_input").performTextInput("I broke up with my partner.")
            compose.onNodeWithTag("send_button").performClick()
            compose.waitUntil(10_000) { compose.onNodeWithTag("breakup_photo_open").isDisplayed() }
            compose.onNodeWithTag("breakup_photo_open").performClick()

            compose.onNodeWithTag("person_photo_candidates").assertDoesNotExist()
            compose.onNodeWithTag("person_photo_filter").performClick()
            compose.onNodeWithTag("person_photo_filter_start").assertExists()
            compose.onNodeWithTag("person_photo_filter_end").assertExists()
            compose.onNodeWithTag("person_photo_filter_album_access").assertExists()
            compose.onNodeWithTag("person_photo_filter_back").performClick()
            chooseDocument("person_photo_reference", reference.second)
            respondToGalleryPermission(allow = false)
            compose.waitUntil(10_000) { compose.onNodeWithTag("person_photo_gallery").isDisplayed() }
            compose.onNodeWithTag("person_photo_trash").assertIsNotEnabled()
            compose.onNodeWithTag("person_photo_gallery").performClick()
            respondToGalleryPermission(allow = true)
            compose.waitUntil(10_000) {
                personPhotoGalleryAccess(instrumentation.targetContext) != PersonPhotoGalleryAccess.NONE
            }

            runBlocking {
                val app = instrumentation.targetContext
                val available = listPersonPhotoGallery(app, reference.first)
                val album = checkNotNull(available.single { it.source == candidate.first }.album)
                assertTrue(available.any { it.source == untouched.first })
                val filtered = listPersonPhotoGallery(app, reference.first, PersonPhotoSearchFilter(album = album))
                    .mapTo(mutableSetOf()) { it.source }
                assertTrue(candidate.first in filtered)
                assertTrue(untouched.first !in filtered)
                assertTrue(reference.first !in filtered)
            }

            val candidateRow = hasTestTag("person_photo_result") and hasText(candidate.second)
            val untouchedRow = hasTestTag("person_photo_result") and hasText(untouched.second)
            compose.waitUntil(60_000) { compose.onNodeWithTag("person_photo_review_summary").isDisplayed() }
            compose.runOnIdle {
                val fixtures = setOf(reference.first, candidate.first, untouched.first, otherPerson.first)
                val reviewed = vm.personPhotoCleanup.value?.reviewed?.value.orEmpty().map { it.source }
                assertEquals(setOf(candidate.first, untouched.first), reviewed.toSet().intersect(fixtures))
            }
            compose.onNodeWithTag("person_photo_body").performScrollToNode(untouchedRow)
            compose.onNode(untouchedRow).assertIsOff()
            compose.onNodeWithTag("person_photo_body").performScrollToNode(candidateRow)
            val row = compose.onNode(candidateRow)
            row.assertIsOff()
            compose.waitUntil(10_000) { SemanticsProperties.Disabled !in row.fetchSemanticsNode().config }
            compose.onNodeWithTag("person_photo_trash").assertIsNotEnabled()
            row.performClick()
            compose.activityRule.scenario.recreate()
            compose.onNodeWithTag("person_photo_body").performScrollToNode(candidateRow)
            compose.onNode(candidateRow).assertIsOn()
            compose.onNodeWithTag("person_photo_trash").performClick()
            compose.onNodeWithTag("person_photo_review_body").assertExists()
            compose.onNode(hasText(candidate.second)).assertExists()
            compose.onNode(hasText(untouched.second)).assertDoesNotExist()
            assertEquals(0, status(candidate.first))
            compose.onNodeWithTag("person_photo_review_trash").performClick()

            val automation = instrumentation.uiAutomation
            compose.waitUntil(10_000) { automation.rootInActiveWindow?.packageName?.contains("providers.media") == true }
            assertEquals(0, status(candidate.first))
            chooseConsent(allow = false)
            compose.waitUntil(10_000) { automation.rootInActiveWindow?.packageName?.toString() == instrumentation.targetContext.packageName }
            assertEquals(0, status(candidate.first))

            compose.onNodeWithTag("person_photo_review_trash").performClick()
            chooseConsent(allow = true)
            compose.waitUntil(10_000) { status(candidate.first) == 1 }
            assertEquals(0, status(reference.first))
            assertEquals(0, status(untouched.first))
            assertEquals(0, status(otherPerson.first))
        } finally {
            cleanup.forEach { resolver.delete(it, null, null) }
        }
    }

    private fun respondToGalleryPermission(allow: Boolean) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val ids = if (allow) setOf("permission_allow_button", "permission_allow_all_button", "permission_allow_all")
            else setOf("permission_deny_button")
        val labels = if (allow) setOf("allow", "allow all", "allow all photos", "허용", "모두 허용")
            else setOf("don't allow", "don’t allow", "deny", "허용 안 함", "허용하지 않음")
        var action: AccessibilityNodeInfo? = null
        compose.waitUntil(10_000) {
            action = automation.rootInActiveWindow?.takeIf { it.packageName?.contains("permissioncontroller") == true }
                ?.findNode {
                    it.isClickable && (it.viewIdResourceName?.substringAfterLast('/') in ids ||
                        it.text?.toString()?.lowercase() in labels)
                }
            action != null
        }
        check(action?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    private fun chooseConsent(allow: Boolean) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val id = if (allow) "android:id/button1" else "android:id/button2"
        val labels = if (allow) setOf("allow", "move to trash", "move", "허용", "휴지통으로 이동")
            else setOf("don't allow", "don’t allow", "deny", "cancel", "허용 안 함", "허용하지 않음", "취소")
        var action: AccessibilityNodeInfo? = null
        compose.waitUntil(10_000) {
            val root = automation.rootInActiveWindow
            action = if (root?.packageName?.contains("providers.media") == true) {
                root.findNode { it.viewIdResourceName == id || it.isClickable && it.text?.toString()?.lowercase() in labels }
            } else null
            action != null
        }
        check(action?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }

    private fun chooseDocument(button: String, file: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        compose.waitUntil(20_000) { SemanticsProperties.Disabled !in compose.onNodeWithTag(button).fetchSemanticsNode().config }
        compose.onNodeWithTag(button).performClick()
        fun pickerRoot() = automation.rootInActiveWindow?.takeIf { it.packageName?.contains("documentsui") == true }
        fun findDocument() = pickerRoot()?.let { root ->
            root.findNode { it.text?.toString() == file }
                ?: root.findNode { it.contentDescription?.toString()?.startsWith("$file,") == true }
        }
        fun rootsButton() = pickerRoot()?.findNode { node ->
            node.isClickable && node.contentDescription?.toString()?.lowercase() in
                setOf("show roots", "open navigation drawer", "탐색 메뉴 열기", "루트 표시")
        }
        compose.waitUntil(10_000) { findDocument() != null || rootsButton() != null }
        if (findDocument() == null) {
            // DocumentsUI can reopen the last folder used by a different feature in MIRA.
            check(rootsButton()?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
            val labels = setOf("recent", "recents", "최근", "최근 항목")
            var recent: AccessibilityNodeInfo? = null
            compose.waitUntil(10_000) {
                recent = pickerRoot()?.findNode { it.text?.toString()?.lowercase() in labels }
                    ?.let { generateSequence(it) { node -> node.parent }.firstOrNull { node -> node.isClickable } }
                recent != null
            }
            check(recent?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
        }
        var document: AccessibilityNodeInfo? = null
        compose.waitUntil(10_000) {
            document = findDocument()
            document != null
        }
        // DocumentsUI grid tiles are touchable even though their accessibility nodes lack an ACTION_CLICK.
        val bounds = Rect()
        checkNotNull(document).getBoundsInScreen(bounds)
        check(!bounds.isEmpty)
        ParcelFileDescriptor.AutoCloseInputStream(
            automation.executeShellCommand("input tap ${bounds.centerX()} ${bounds.centerY()}"),
        ).use { it.readBytes() }
        compose.waitUntil(10_000) {
            automation.rootInActiveWindow?.packageName?.toString() ==
                InstrumentationRegistry.getInstrumentation().targetContext.packageName
        }
    }

    private fun AccessibilityNodeInfo.findNode(match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (match(this)) return this
        return (0 until childCount).firstNotNullOfOrNull { getChild(it)?.findNode(match) }
    }
}
