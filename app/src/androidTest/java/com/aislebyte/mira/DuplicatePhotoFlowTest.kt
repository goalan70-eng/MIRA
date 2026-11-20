package com.aislebyte.mira

import android.content.ContentValues
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.photos.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import java.io.ByteArrayOutputStream
import java.util.UUID

class DuplicatePhotoFlowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val context = instrument.targetContext
    private val resolver = context.contentResolver
    private val created = mutableListOf<Uri>()
    private val prefix = UUID.randomUUID().toString()
    private val bytes = ByteArrayOutputStream().use {
        val bitmap = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888)
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        bitmap.recycle()
        it.toByteArray() + ByteArray(140_000) + prefix.toByteArray()
    }
    private fun fixture(label: String, data: ByteArray = bytes): Uri {
        val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$prefix-$label.png")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/MiraDuplicateTests")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }))
        created += uri
        checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(data) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        return uri
    }
    private fun trashed(uri: Uri) = resolver.query(uri, arrayOf(MediaStore.MediaColumns.IS_TRASHED), Bundle().apply {
        putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
    }, null)?.use { if (it.moveToFirst()) it.getInt(0) else null }

    @After fun removeOnlyOurFixtures() { created.forEach { resolver.delete(it, null, null) } }

    @Test fun rejectsStaleContentUnknownTargetsAndAnyGroupWithNoKeeper() = runBlocking {
        val a = fixture("a")
        val b = fixture("b")
        val changed = bytes.clone().also { it[it.lastIndex] = (it.last() + 1).toByte() }
        val c = fixture("c", changed)
        val d = fixture("d", changed)
        val scan = scanDuplicatePhotos(context)
        val first = scan.groups.single { group -> group.copies.any { it.source == a } }
        val second = scan.groups.single { group -> group.copies.any { it.source == c } }
        assertEquals(setOf(a,b), first.copies.map { it.source }.toSet())
        assertEquals(setOf(c,d), second.copies.map { it.source }.toSet())
        assertNotNull(duplicateWriteRequest(context, scan.groups, setOf(a,c)))
        assertNull(duplicateWriteRequest(context, scan.groups, setOf(a,b,c)))
        assertNull(duplicateWriteRequest(context, listOf(first), setOf(c)))
        checkNotNull(resolver.openOutputStream(a, "wt")).use { it.write(changed) }
        assertNull(duplicateWriteRequest(context, listOf(first), setOf(a)))
        assertNull(duplicateWriteRequest(context, listOf(first), setOf(b)))
        resolver.update(d, ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, 1) }, null, null)
        assertNull(duplicateWriteRequest(context, listOf(second), setOf(c)))
        assertEquals(0, trashed(c))
    }

    @Test fun chatThenSystemCancelAndConfirmMovesOnlyTheCheckedCopies() {
        val a = fixture("keep")
        val b = fixture("move")
        val c = fixture("leave")
        val other = fixture("different", bytes + 1.toByte())
        compose.waitUntil(15000) { compose.onNodeWithTag("chat_input").isDisplayed() }
        compose.onNodeWithTag("chat_input").performTextInput("Find duplicate photos")
        compose.onNodeWithTag("send_button").performClick()
        compose.onNodeWithTag("duplicate_scan").performClick()
        val list = compose.onNodeWithTag("duplicate_list")
        fun row(label: String) = hasTestTag("duplicate_copy") and hasText("$prefix-$label.png")
        fun show(label: String): SemanticsNodeInteraction {
            list.performScrollToNode(row(label))
            return compose.onNode(row(label))
        }
        compose.waitUntil(25000) { compose.onAllNodesWithTag("duplicate_copy").fetchSemanticsNodes().isNotEmpty() }
        show("move").assertIsOff().performClick()
        show("leave").assertIsOff().performClick()
        show("keep").assertIsNotEnabled()
        show("leave").performClick()
        compose.onNodeWithTag("duplicate_review").performClick()
        compose.onNodeWithText("$prefix-move.png").assertExists()
        compose.onNodeWithText("$prefix-keep.png").assertDoesNotExist()
        compose.onNodeWithText("$prefix-leave.png").assertDoesNotExist()
        compose.onNodeWithTag("duplicate_trash").performClick()
        respond(false)
        compose.waitUntil(15000) { compose.onNodeWithTag("duplicate_trash").isDisplayed() }
        listOf(a,b,c,other).forEach { assertEquals(0, trashed(it)) }
        compose.onNodeWithTag("duplicate_trash").performClick()
        respond(true)
        compose.waitUntil(15000) { trashed(b) == 1 }
        listOf(a,c,other).forEach { assertEquals(0, trashed(it)) }
    }

    private fun openAndSelect(photoLabel: String) {
        compose.waitUntil(15000) { compose.onNodeWithTag("chat_input").isDisplayed() }
        compose.onNodeWithTag("chat_tools").performClick()
        compose.onNodeWithTag("chat_open_duplicate_photos").performClick()
        compose.onNodeWithTag("duplicate_scan").performClick()
        compose.waitUntil(25000) { compose.onAllNodesWithTag("duplicate_copy").fetchSemanticsNodes().isNotEmpty() }
        val target = hasTestTag("duplicate_copy") and hasText("$prefix-$photoLabel.png")
        compose.onNodeWithTag("duplicate_list").performScrollToNode(target)
        compose.onNode(target).assertIsOff().performClick()
        compose.onNodeWithTag("duplicate_review").performClick()
        compose.onNodeWithTag("duplicate_trash").assertExists()
    }

    @Test fun selectedCopiesAfterActivityRecreation() {
        val kept = fixture("recreate-kept")
        val chosen = fixture("recreate-chosen")
        openAndSelect("recreate-chosen")
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        val reviewVisible = compose.onAllNodesWithTag("duplicate_trash").fetchSemanticsNodes().isNotEmpty()
        assertTrue("Selection review should survive recreation", reviewVisible)
        assertEquals(0, trashed(kept))
        assertEquals(0, trashed(chosen))
    }

    @Test fun keeperChangesWhileAndroidConfirmationIsOpen() {
        val kept = fixture("concurrent-kept")
        val chosen = fixture("concurrent-chosen")
        openAndSelect("concurrent-chosen")
        compose.onNodeWithTag("duplicate_trash").performClick()
        compose.waitUntil(15000) { instrument.uiAutomation.rootInActiveWindow?.packageName?.contains("providers.media") == true }
        assertEquals(0, trashed(kept))
        assertEquals(0, trashed(chosen))
        assertEquals(1, resolver.update(kept, ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, 1) }, null, null))
        respond(true)
        compose.waitUntil(15000) { instrument.uiAutomation.rootInActiveWindow?.packageName?.toString() == context.packageName }
        compose.waitUntil(15000) { compose.onNodeWithTag("duplicate_scan").isDisplayed() }
        val keptState = trashed(kept)
        val chosenState = trashed(chosen)
        assertEquals(1, keptState)
        assertEquals("The selected copy must be left untouched", 0, chosenState)
    }

    @Test fun confirmedWriteGrantMovesACopyOwnedOutsideMira() {
        val seed = fixture("outside-keeper")
        val name = "$prefix-outside.png"
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val row = "_display_name='$name'"
        fun shell(command: String) {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(instrument.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        }
        // Shell owns this one synthetic row; the app only has its normal gallery read access.
        shell("content insert --uri $collection --bind _display_name:s:$name --bind mime_type:s:image/png --bind relative_path:s:Pictures/MiraDuplicateTests")
        val id = resolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), row, null, null)!!.use {
            check(it.moveToFirst())
            it.getLong(0)
        }
        val foreign = android.content.ContentUris.withAppendedId(collection, id)
        try {
            val (stdout, stdin) = instrument.uiAutomation.executeShellCommandRw("content write --uri $foreign")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(stdout).use { output ->
                android.os.ParcelFileDescriptor.AutoCloseOutputStream(stdin).use { it.write(bytes) }
                output.readBytes()
            }
            compose.waitUntil(10000) {
                resolver.query(foreign, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use {
                    it.moveToFirst() && it.getLong(0) == bytes.size.toLong()
                } == true
            }
            openAndSelect("outside")
            assertEquals(0, trashed(foreign))
            compose.onNodeWithTag("duplicate_trash").performClick()
            respond(true)
            compose.waitUntil(15000) { trashed(foreign) == 1 }
            assertEquals(0, trashed(seed))
        } finally {
            shell("content delete --uri $foreign")
        }
    }

    private fun respond(allow: Boolean) {
        val id = if (allow) "android:id/button1" else "android:id/button2"
        var button: AccessibilityNodeInfo? = null
        compose.waitUntil(15000) {
            button = instrument.uiAutomation.rootInActiveWindow?.takeIf { it.packageName?.contains("providers.media") == true }
                ?.findAccessibilityNodeInfosByViewId(id)?.firstOrNull()
            button != null
        }
        check(button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
    }
}
