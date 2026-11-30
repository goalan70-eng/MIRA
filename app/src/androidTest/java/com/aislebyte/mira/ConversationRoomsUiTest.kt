package com.aislebyte.mira

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import com.aislebyte.core.*
import com.aislebyte.mira.data.KeystoreCipher
import com.aislebyte.mira.data.MiraDatabase
import com.aislebyte.mira.data.RoomLocalStore
import com.aislebyte.mira.rooms.BackupDeletionFailure
import com.aislebyte.mira.rooms.MemoryCorrection
import com.aislebyte.mira.rooms.ConversationRooms
import com.aislebyte.mira.rooms.DEFAULT_ROOM
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.UUID
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConversationRoomsUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompletedAvatarOnboardingRule()).around(compose)

    private fun waitForTag(tag: String, present: Boolean = true) {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() == present }
    }

    private fun ready() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("mode_button").fetchSemanticsNodes().any { SemanticsProperties.Disabled !in it.config }
        }
    }

    @Test fun interruptedDeletionResumesFromEncryptedIndex() {
        val app = compose.activity.application
        val name = "room-delete-test-" + UUID.randomUUID()
        val id = UUID.randomUUID().toString().replace("-", "")
        fun reopen() = com.aislebyte.mira.rooms.ConversationRoomIndexStore(app, name)
        val pending = com.aislebyte.mira.rooms.ConversationRoomIndex(pendingDeletion = id)
        try {
            reopen().save(pending)
            org.junit.Assert.assertThrows(java.io.IOException::class.java) {
                reopen().finishDeletion(reopen().load()) { throw java.io.IOException("interrupted") }
            }
            org.junit.Assert.assertEquals(pending, reopen().load())
            var erased: String? = null
            reopen().finishDeletion(reopen().load()) { erased = it }
            org.junit.Assert.assertEquals(id, erased)
            org.junit.Assert.assertNull(reopen().load().pendingDeletion)
            reopen().finishDeletion(reopen().load()) { error("Already erased") }
        } finally {
            android.util.AtomicFile(java.io.File(app.noBackupFilesDir, name)).delete()
        }
    }

    @Test fun automaticTitleIsReleasedOnlyAfterClearingSucceeds() {
        ready()
        val app = compose.activity.application as MiraApplication
        val titles = app.getSharedPreferences("mira-auto-titles", 0)
        lateinit var navigation: ConversationRooms
        lateinit var primary: MiraViewModel
        compose.runOnIdle {
            val provider = ViewModelProvider(compose.activity)
            navigation = provider[ConversationRooms::class.java]
            primary = provider[MiraViewModel::class.java]
            navigation.create(primary)
        }
        compose.waitUntil(10_000) { navigation.state.value.index?.activeId?.let { it != DEFAULT_ROOM } == true }
        val id = requireNotNull(navigation.state.value.index).activeId
        fun title() = navigation.state.value.index?.rooms?.firstOrNull { it.id == id }?.title
        lateinit var room: MiraViewModel
        compose.runOnIdle { room = navigation.model(id, primary.avatarController) }
        val directory = File(app.noBackupFilesDir, "mira-room-backups/$id")
        val blocker = File(File(directory, "blocked"), "fixture")
        fun clearThroughDialog() {
            compose.onNodeWithTag("chat_input").performTextReplacement("/clear chat")
            compose.onNodeWithTag("send_button").performClick()
            compose.onNode((hasText("Delete everything") or hasText("모두 삭제")) and hasClickAction()).performClick()
        }
        try {
            compose.waitUntil(10_000) { room.state.value.loaded }
            compose.runOnIdle { room.setTerminalChat(true); room.setConsent(ConsentScope.HISTORY, true) }
            compose.waitUntil(10_000) { room.state.value.data.consent.history }
            compose.runOnIdle { room.setDemo(true) }
            compose.waitUntil(10_000) { room.state.value.demo }
            ready()
            compose.onNodeWithTag("chat_input").performTextInput("Synthetic title statement")
            compose.onNodeWithTag("send_button").performClick()
            compose.waitUntil(15_000) { title() == "Synthetic title statement" && !room.state.value.busy }
            assertTrue(titles.getBoolean(id, false))

            runBlocking { room.exportEncryptedBackup(null) }
            check(blocker.parentFile!!.mkdir())
            blocker.writeText("fixture")
            clearThroughDialog()
            waitForTag("backup_deletion_error")
            compose.waitForIdle()
            org.junit.Assert.assertEquals("Synthetic title statement", title())
            assertTrue(titles.getBoolean(id, false))

            assertTrue(blocker.delete())
            compose.onNode((hasText("OK") or hasText("확인")) and hasClickAction()).performClick()
            clearThroughDialog()
            compose.waitUntil(10_000) { title() == null && !titles.contains(id) }
        } finally {
            blocker.delete()
            titles.edit().putBoolean(id, true).commit()
            compose.runOnIdle { navigation.select(DEFAULT_ROOM, room) }
            compose.waitUntil(10_000) { navigation.state.value.index?.activeId == DEFAULT_ROOM }
            compose.runOnIdle { navigation.delete(id) }
            compose.waitUntil(10_000) {
                !navigation.state.value.working && navigation.state.value.index?.rooms?.none { it.id == id } == true
            }
        }
        assertFalse("Deleting a room must drop its title marker", titles.contains(id))
    }

    @Test fun deletingConversationRemovesItsEncryptedBackupFile() {
        verifyBackupDeletion(blockFirstAttempt = false)
    }

    @Test fun failedBackupDeletionIsShownAndRetryFinishesDeletingTheConversation() {
        verifyBackupDeletion(blockFirstAttempt = true)
    }

    private fun verifyBackupDeletion(blockFirstAttempt: Boolean) {
        val app = compose.activity.application as MiraApplication
        lateinit var navigation: ConversationRooms
        lateinit var primary: MiraViewModel
        compose.runOnIdle {
            val provider = ViewModelProvider(compose.activity)
            navigation = provider[ConversationRooms::class.java]
            primary = provider[MiraViewModel::class.java]
        }
        compose.waitUntil(10_000) { navigation.state.value.index?.activeId == DEFAULT_ROOM }
        compose.runOnIdle { navigation.create(primary) }
        compose.waitUntil(10_000) { navigation.state.value.index?.activeId?.let { it != DEFAULT_ROOM } == true }
        val roomId = requireNotNull(navigation.state.value.index).activeId
        lateinit var room: MiraViewModel
        compose.runOnIdle { room = navigation.model(roomId, primary.avatarController) }
        if (!blockFirstAttempt) verifyMemoryAndClearBackups(app, room)
        val info = app.roomBackups.exportRoom(roomId, null, listOf(Message("fixture", 1, Role.USER, "Test message")), emptyList())
        val directory = File(app.noBackupFilesDir, "mira-room-backups/$roomId")
        val backup = File(directory, info.fileName)
        assertTrue(backup.isFile)
        val blockingDirectory = File(directory, "blocked")
        val blocker = File(blockingDirectory, "fixture")
        try {
            if (blockFirstAttempt) {
                check(blockingDirectory.mkdir())
                blocker.writeText("fixture")
            }
            compose.runOnIdle { navigation.select(DEFAULT_ROOM, room) }
            compose.waitUntil(10_000) { navigation.state.value.index?.activeId == DEFAULT_ROOM }
            compose.runOnIdle { navigation.delete(roomId) }
            if (blockFirstAttempt) {
                waitForTag("conversation_storage_error")
                assertTrue(navigation.state.value.backupDeletionFailed)
                assertTrue(blocker.isFile)
                assertTrue(blocker.delete())
                compose.onNodeWithTag("conversation_storage_retry").performClick()
            }
            compose.waitUntil(10_000) {
                val index = navigation.state.value.index
                index != null && !navigation.state.value.working &&
                    index.pendingDeletion == null && index.rooms.none { it.id == roomId }
            }
            assertFalse(backup.exists())
            assertFalse(directory.exists())
        } finally {
            blocker.delete()
            app.roomBackups.clearBackups(roomId)
        }
    }

    private fun verifyMemoryAndClearBackups(app: MiraApplication, room: MiraViewModel) {
        val roomId = room.roomId
        compose.waitUntil(10_000) { room.state.value.loaded }
        val source = Message("backup-memory-source", 1, Role.USER, "Synthetic source")
        val memory = Memory("backup-memory", "local", source.id, source.text)
        val fixture = Room.databaseBuilder(app, MiraDatabase::class.java, "mira-room-$roomId.db")
            .addMigrations(MiraDatabase.MIGRATION_1_2, MiraDatabase.MIGRATION_2_3).build()
        try {
            runBlocking {
                RoomLocalStore(fixture, KeystoreCipher("mira_fields_room_$roomId")).save(StoredData(
                    messages = listOf(source), memories = listOf(memory),
                    consent = Consent(history = true, memory = true), nextTurn = 2,
                ))
            }
        } finally {
            fixture.close()
        }
        compose.runOnIdle { room.retryOpen() }
        compose.waitUntil(10_000) { room.state.value.data.memories.any { it.id == memory.id } }
        val backup = runBlocking { room.exportEncryptedBackup(null) }
        val file = File(app.noBackupFilesDir, "mira-room-backups/$roomId/${backup.fileName}")
        assertTrue(file.isFile)

        var currentId = memory.id
        val snapshots = mutableListOf(backup)
        for (text in listOf("Synthetic revision one", "Synthetic revision two")) {
            org.junit.Assert.assertEquals(MemoryCorrection.SAVED,
                runBlocking { withContext(Dispatchers.Main) { room.correctMemory(currentId, text) } })
            currentId = room.state.value.data.memories.single().id
            snapshots.forEach {
                val archived = runBlocking { room.readEncryptedBackup(it.fileName) }
                org.junit.Assert.assertEquals(text, archived.memories.single().text)
            }
            snapshots += runBlocking { room.exportEncryptedBackup(null) }
        }
        assertTrue(snapshots.map { it.fileName }.distinct().size == 3)
        compose.runOnIdle { room.deleteMemory(currentId) }
        compose.waitUntil(10_000) { room.state.value.data.memories.isEmpty() }
        snapshots.forEach {
            val archived = runBlocking { room.readEncryptedBackup(it.fileName) }
            assertTrue(archived.memories.isEmpty())
            org.junit.Assert.assertEquals(source.text, archived.messages.single().text)
        }

        val consentBackup = app.roomBackups.exportRoom(roomId, null, listOf(source), listOf(memory))
        val brokenBackup = File(file.parentFile, "mira-20260101-000000-000.enc")
        check(brokenBackup.mkdir())
        try {
            compose.runOnIdle { room.setConsent(ConsentScope.MEMORY, false) }
            compose.waitUntil(10_000) { room.backupDeletionFailure.value != null }
            assertFalse(room.state.value.data.consent.memory)
            assertTrue(app.backupCleanup.contains(roomId))
            assertTrue(runCatching { runBlocking { room.readEncryptedBackup(consentBackup.fileName) } }.isFailure)
            assertTrue(runCatching { runBlocking { room.exportEncryptedBackup(null) } }.isFailure)
            check(brokenBackup.delete())
            compose.runOnIdle { room.retryOpen() }
            compose.waitUntil(10_000) { !app.backupCleanup.contains(roomId) }
            val sanitized = runBlocking { room.readEncryptedBackup(consentBackup.fileName) }
            assertTrue(sanitized.memories.isEmpty())
            org.junit.Assert.assertEquals(source.text, sanitized.messages.single().text)
        } finally {
            brokenBackup.delete()
        }

        compose.runOnIdle { room.setConsent(ConsentScope.HISTORY, false) }
        compose.waitUntil(10_000) { !file.exists() && !app.backupCleanup.contains(roomId) }
        assertFalse(room.state.value.data.consent.history)
        assertTrue(room.state.value.data.messages.isEmpty())
        assertFalse(file.parentFile?.exists() == true)
        verifyRecoveryFromUnreadableBackups(app, room)
    }

    private fun verifyRecoveryFromUnreadableBackups(app: MiraApplication, room: MiraViewModel) {
        val roomId = room.roomId
        val source = Message("recovery-source", 1, Role.USER, "Synthetic recovery source")
        val memory = Memory("recovery-memory", "local", source.id, source.text)
        val fixture = Room.databaseBuilder(app, MiraDatabase::class.java, "mira-room-$roomId.db")
            .addMigrations(MiraDatabase.MIGRATION_1_2, MiraDatabase.MIGRATION_2_3).build()
        try {
            runBlocking {
                RoomLocalStore(fixture, KeystoreCipher("mira_fields_room_$roomId")).save(StoredData(
                    messages = listOf(source), memories = listOf(memory),
                    consent = Consent(history = true, memory = true, recall = true), nextTurn = 2,
                ))
            }
        } finally {
            fixture.close()
        }
        compose.runOnIdle { room.retryOpen() }
        compose.waitUntil(10_000) { room.state.value.data.memories.any { it.id == memory.id } }
        val directory = File(app.noBackupFilesDir, "mira-room-backups/$roomId")
        fun breakBackups() {
            runBlocking { room.exportEncryptedBackup(null) }
            File(directory, "mira-20260101-000000-000.enc").writeBytes(ByteArray(40) { 1 })
        }

        // A cancelled deletion must not run when a different failure is recovered later.
        breakBackups()
        compose.runOnIdle { room.deleteMemory(memory.id) }
        compose.waitUntil(10_000) { room.backupDeletionFailure.value == BackupDeletionFailure.MEMORY }
        compose.runOnIdle { room.dismissBackupDeletionFailure() }

        // A correction that cannot clean the backups changes nothing and offers recovery.
        org.junit.Assert.assertEquals(MemoryCorrection.BACKUP_FAILED,
            runBlocking { withContext(Dispatchers.Main) { room.correctMemory(memory.id, "Synthetic edit") } })
        org.junit.Assert.assertEquals(BackupDeletionFailure.CORRECTION, room.backupDeletionFailure.value)
        org.junit.Assert.assertEquals(listOf(memory), room.state.value.data.memories)

        // Erasing backups stores a pending withdrawal before dropping its marker.
        check(app.backupCleanup.edit().putString(roomId, ConsentScope.RECALL.name).commit())
        compose.runOnIdle { room.clearCorruptedBackupsAndResume() }
        compose.waitUntil(10_000) { !app.backupCleanup.contains(roomId) && room.backupDeletionFailure.value == null }
        assertFalse(room.state.value.data.consent.recall)
        assertFalse(directory.exists())
        org.junit.Assert.assertEquals(listOf(memory), room.state.value.data.memories)

        check(app.backupCleanup.edit().putString(roomId, ConsentScope.MEMORY.name).commit())
        runBlocking { withContext(Dispatchers.Main) { room.clearEncryptedBackups() } }
        assertFalse(room.state.value.data.consent.memory)
        assertFalse(app.backupCleanup.contains(roomId))

        check(app.backupCleanup.edit().putString(roomId, ConsentScope.HISTORY.name).commit())
        compose.runOnIdle { room.clear() }
        compose.waitUntil(10_000) { !app.backupCleanup.contains(roomId) }
        assertFalse(room.state.value.data.consent.history)
    }

    @Test fun roomsKeepMessagesAndDraftsSeparateWhileSwitching() {
        ready()
        compose.onNodeWithTag("mode_button").performClick()
        compose.onNodeWithTag("demo_switch").performClick()
        compose.onNodeWithTag("chat_input").performTextInput("Sample in the main conversation")
        compose.onNodeWithTag("send_button").performClick()
        waitForTag("provider_SCRIPTED_DEMO")
        compose.onNodeWithTag("chat_input").performTextInput("Draft in the main conversation")

        compose.onNodeWithTag("conversation_rooms_button").performClick()
        compose.onNodeWithTag("conversation_create").performClick()
        waitForTag("conversation_rooms", present = false)
        ready()
        compose.onAllNodesWithText("Sample in the main conversation").assertCountEquals(0)
        compose.onAllNodesWithText("Draft in the main conversation").assertCountEquals(0)
        compose.onNodeWithTag("mode_button").performClick()
        compose.onNodeWithTag("demo_switch").performClick()
        compose.onNodeWithTag("chat_input").performTextInput("Sample in the second conversation")
        compose.onNodeWithTag("send_button").performClick()
        waitForTag("provider_SCRIPTED_DEMO")

        compose.onNodeWithTag("conversation_rooms_button").performClick()
        compose.onNodeWithTag("conversation_room_actions_1").performClick()
        compose.onNodeWithTag("conversation_rename").performClick()
        compose.onNodeWithTag("conversation_name").performTextInput("Renamed conversation")
        compose.onNodeWithTag("conversation_confirm_rename").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Renamed conversation").fetchSemanticsNodes().isNotEmpty() }
        compose.activityRule.scenario.recreate()
        ready()
        compose.onNodeWithTag("mode_button").assertTextContains("Renamed conversation")
        compose.onNodeWithText("Sample in the second conversation").assertIsDisplayed()

        compose.onNodeWithTag("conversation_rooms_button").performClick()
        compose.onNodeWithTag("conversation_room_0").performClick()
        waitForTag("conversation_rooms", present = false)
        compose.onNodeWithTag("chat_input").assertTextEquals("Draft in the main conversation")
        compose.onNodeWithText("Sample in the main conversation").assertIsDisplayed()
        compose.onAllNodesWithText("Sample in the second conversation").assertCountEquals(0)

        compose.onNodeWithTag("conversation_rooms_button").performClick()
        compose.onNodeWithTag("conversation_room_actions_1").performClick()
        compose.onNodeWithTag("conversation_delete").performClick()
        compose.onNodeWithTag("conversation_confirm_delete").performClick()
        waitForTag("conversation_room_1", present = false)
    }

    @Test fun searchOpensAnOlderSavedMessageAcrossConversations() {
        ready()
        lateinit var navigation: ConversationRooms
        lateinit var primary: MiraViewModel
        compose.runOnIdle {
            val provider = ViewModelProvider(compose.activity)
            navigation = provider[ConversationRooms::class.java]
            primary = provider[MiraViewModel::class.java]
            navigation.create(primary)
        }
        compose.waitUntil(10_000) { navigation.state.value.index?.activeId?.let { it != DEFAULT_ROOM } == true }
        val roomId = requireNotNull(navigation.state.value.index).activeId
        lateinit var savedRoom: MiraViewModel
        compose.runOnIdle { savedRoom = navigation.model(roomId, primary.avatarController) }
        val token = UUID.randomUUID().toString().take(8)
        val target = Message("history-target", 1, Role.USER, "Local search evidence $token")
        val filler = (2L..46L).map { Message("later-$it", it, Role.USER, "Later message $it") }
        try {
            val fixture = Room.databaseBuilder(compose.activity.application, MiraDatabase::class.java, "mira-room-$roomId.db")
                .addMigrations(MiraDatabase.MIGRATION_1_2, MiraDatabase.MIGRATION_2_3).build()
            try {
                runBlocking {
                    RoomLocalStore(fixture, KeystoreCipher("mira_fields_room_$roomId")).save(StoredData(
                        messages = listOf(target) + filler,
                        consent = Consent(history = true),
                        nextTurn = 47,
                    ))
                }
            } finally {
                fixture.close()
            }
            compose.runOnIdle { savedRoom.retryOpen() }
            compose.waitUntil(10_000) { savedRoom.state.value.data.messages.any { it.id == target.id } }
            compose.runOnIdle { navigation.select(DEFAULT_ROOM, savedRoom) }
            compose.waitUntil(10_000) { navigation.state.value.index?.activeId == DEFAULT_ROOM }
            compose.onNodeWithTag("conversation_rooms_button").performClick()
            compose.onNodeWithTag("conversation_search_open").performClick()
            compose.onNodeWithTag("conversation_search_query").performTextInput("evidence $token")
            waitForTag("conversation_search_hit")
            compose.onAllNodesWithTag("conversation_search_hit").assertCountEquals(1)
            compose.onNodeWithTag("conversation_search_hit").performClick()
            compose.waitUntil(10_000) { navigation.state.value.index?.activeId == roomId }
            waitForTag("conversation_search_target")
            compose.onNodeWithText(target.text).assertIsDisplayed()
            compose.onNodeWithTag("scroll_to_latest").performClick()
            compose.waitUntil(10_000) { compose.onNodeWithText(filler.last().text).isDisplayed() }
            compose.onNodeWithTag("conversation_search_target").assertDoesNotExist()

            compose.onNodeWithTag("conversation_rooms_button").performClick()
            compose.onNodeWithTag("conversation_search_open").performClick()
            compose.onNodeWithTag("conversation_search_query").performTextInput(filler.last().text)
            waitForTag("conversation_search_hit")
            compose.onNodeWithTag("conversation_search_hit").performClick()
            waitForTag("conversation_search_target")
            compose.mainClock.advanceTimeBy(2500)
            waitForTag("conversation_search_target", present = false)
            compose.runOnIdle { savedRoom.setDemo(true) }
            compose.waitUntil(10_000) { savedRoom.state.value.demo }
            compose.runOnIdle { savedRoom.send("A new line.\n".repeat(45).trimEnd()) }
            compose.waitUntil(15_000) { savedRoom.state.value.data.messages.lastOrNull()?.role == Role.MIRA }
            val reply = savedRoom.state.value.data.messages.last().text
            compose.waitUntil(10_000) { compose.onNodeWithText(reply).isDisplayed() }
            compose.onNodeWithTag("scroll_to_latest").assertDoesNotExist()

            // Keep the same query open while the next scripted reply is committed.
            val phrase = if (savedRoom.state.value.data.language == Language.KO) "써 보니까" else "How did you find it"
            val previousHits = runBlocking { navigation.searchSavedConversations(phrase).hits.size }
            compose.onNodeWithTag("conversation_rooms_button").performClick()
            compose.onNodeWithTag("conversation_search_open").performClick()
            compose.onNodeWithTag("conversation_search_query").performTextInput(phrase)
            waitForTag(if (previousHits == 0) "conversation_search_empty" else "conversation_search_hit")
            compose.runOnIdle { savedRoom.send("I used ChatGPT yesterday.") }
            compose.waitUntil(15_000) {
                savedRoom.state.value.data.messages.lastOrNull()?.let { it.role == Role.MIRA && it.text.contains(phrase) } == true
            }
            val newReply = savedRoom.state.value.data.messages.last()
            check(runBlocking { navigation.searchSavedConversations(phrase) }.hits.any { it.message.id == newReply.id })
            compose.waitUntil(15_000) {
                compose.onAllNodesWithTag("conversation_search_hit").fetchSemanticsNodes().size > previousHits
            }
            compose.onNodeWithTag("conversation_search_query").assertTextContains(phrase)
            compose.onNode(hasText("Close") or hasText("닫기")).performClick()
        } finally {
            if (navigation.state.value.index?.activeId == roomId) {
                compose.runOnIdle { navigation.select(DEFAULT_ROOM, savedRoom) }
                compose.waitUntil(10_000) { navigation.state.value.index?.activeId == DEFAULT_ROOM }
            }
            compose.runOnIdle { navigation.delete(roomId) }
            compose.waitUntil(10_000) { navigation.state.value.index?.rooms?.none { it.id == roomId } == true }
        }
    }

    @Test fun composerToolsOpenDocumentsWithoutChangingDraftOrHistory() {
        ready()
        compose.onNodeWithTag("chat_input").performTextInput("A local draft")
        compose.onNodeWithTag("chat_tools").performClick()
        compose.onNodeWithTag("chat_open_secure_document").performClick()
        compose.onNodeWithTag("secure_document_choose").assertIsDisplayed()
        compose.onNodeWithTag("secure_document_close").performClick()
        compose.onNodeWithTag("chat_input").assertTextEquals("A local draft")
        compose.onAllNodesWithTag("message_USER").assertCountEquals(0)
    }

    @Test fun roomChooserExplainsWhetherChatAndRecallAreEnabled() {
        ready()
        compose.onNodeWithTag("conversation_rooms_button").performClick()
        compose.onNodeWithTag("room_privacy_status").assertIsDisplayed()
        compose.onNodeWithTag("new_room_privacy_defaults").assertIsDisplayed()
    }

    @Test fun selectedMemoryOpensItsManagerAndRecallWithdrawalHidesTheSource() {
        ready()
        lateinit var navigation: ConversationRooms
        lateinit var primary: MiraViewModel
        compose.runOnIdle {
            val provider = ViewModelProvider(compose.activity)
            navigation = provider[ConversationRooms::class.java]
            primary = provider[MiraViewModel::class.java]
            navigation.create(primary)
        }
        compose.waitUntil(10_000) { navigation.state.value.index?.activeId?.let { it != DEFAULT_ROOM } == true }
        val id = requireNotNull(navigation.state.value.index).activeId
        lateinit var room: MiraViewModel
        compose.runOnIdle { room = navigation.model(id, primary.avatarController) }
        try {
            val source = Message("fixture-source", 1, Role.USER, "I use a green notebook.")
            val memory = Memory("fixture-memory", "local", source.id, source.text)
            val answer = Message("fixture-reply", 2, Role.MIRA, "You mentioned a notebook.", Provider.ON_DEVICE, listOf(memory.id))
            val app = compose.activity.application
            val fixtureDb = Room.databaseBuilder(app, MiraDatabase::class.java, "mira-room-$id.db")
                .addMigrations(MiraDatabase.MIGRATION_1_2, MiraDatabase.MIGRATION_2_3).build()
            try {
                runBlocking {
                    RoomLocalStore(fixtureDb, KeystoreCipher("mira_fields_room_$id")).save(StoredData(
                        messages = listOf(source, answer), memories = listOf(memory),
                        consent = Consent(history = true, memory = true, recall = true), nextTurn = 3,
                    ))
                }
            } finally {
                fixtureDb.close()
            }
            compose.runOnIdle { room.retryOpen() }
            waitForTag("memory_sources")
            compose.onNodeWithTag("memory_sources").performScrollTo().performClick()
            compose.onNodeWithTag("manage_source_memory").performClick()
            compose.onNodeWithTag("memory_fixture-memory").assertTextEquals(source.text).assertIsDisplayed()
            compose.runOnIdle { room.setConsent(ConsentScope.RECALL, false) }
            compose.waitUntil(10_000) { !room.state.value.data.consent.recall }
            compose.onNodeWithTag("memory_fixture-memory").assertExists()
            compose.onNodeWithTag("settings_close").performClick()
            waitForTag("memory_sources", present = false)
        } finally {
            compose.runOnIdle { navigation.select(DEFAULT_ROOM, room) }
            compose.waitUntil(10_000) { navigation.state.value.index?.activeId == DEFAULT_ROOM }
            compose.runOnIdle { navigation.delete(id) }
            compose.waitUntil(10_000) { navigation.state.value.index?.rooms?.none { it.id == id } == true }
        }
    }

    @Test fun settingsOpenDiagnosticsAndIsolatedDocumentReview() {
        ready()
        compose.onNodeWithTag("settings_button").performClick()
        compose.onNodeWithTag("settings_diagnostics").performScrollTo().performClick()
        compose.onNodeWithTag("diagnostics_ai_check").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("settings_back").performClick()
        compose.onNodeWithTag("settings_privacy").performScrollTo().performClick()
        compose.onNodeWithTag("open_secure_document").performScrollTo().performClick()
        compose.onNodeWithTag("secure_document_choose").assertIsDisplayed()
        compose.onNodeWithTag("secure_document_close").performClick()
        compose.onNodeWithTag("open_secure_document").performScrollTo().assertIsDisplayed()
    }

    @Test fun activeNonDefaultRoomCanBeDeletedDirectlyBelowRename() {
        ready()
        lateinit var navigation: ConversationRooms
        compose.runOnIdle { navigation = ViewModelProvider(compose.activity)[ConversationRooms::class.java] }
        compose.onNodeWithTag("conversation_rooms_button").performClick()
        compose.onNodeWithTag("conversation_create").performClick()
        waitForTag("conversation_rooms", present = false)
        compose.waitUntil(10_000) { navigation.state.value.index?.activeId?.let { it != DEFAULT_ROOM } == true }
        val activeId = requireNotNull(navigation.state.value.index).activeId
        val position = requireNotNull(navigation.state.value.index).rooms.indexOfFirst { it.id == activeId }
        assertTrue("Active non-default room must exist", position > 0)

        compose.onNodeWithTag("conversation_rooms_button").performClick()
        compose.onNodeWithTag("conversation_room_actions_$position").performClick()
        compose.onNodeWithTag("conversation_rename").assertIsDisplayed()
        compose.onNodeWithTag("conversation_delete").assertIsDisplayed().performClick()
        compose.onNodeWithTag("conversation_confirm_delete").performClick()

        compose.waitUntil(10_000) {
            val idx = navigation.state.value.index
            idx != null && idx.activeId == DEFAULT_ROOM && idx.rooms.none { it.id == activeId }
        }
        waitForTag("conversation_rooms", present = false)
    }
}
