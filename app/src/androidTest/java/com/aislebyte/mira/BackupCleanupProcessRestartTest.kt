package com.aislebyte.mira

import android.os.Process
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.ConsentScope
import com.aislebyte.core.Memory
import com.aislebyte.core.Message
import com.aislebyte.core.Role
import com.aislebyte.mira.rooms.DEFAULT_ROOM
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run these phases separately on a clean test emulator, with am force-stop between them. */
@RunWith(AndroidJUnit4::class)
class BackupCleanupProcessRestartTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MiraApplication
    private val args = InstrumentationRegistry.getArguments()
    private val fixture = app.getSharedPreferences("test-backup-restart", 0)
    private val directory = File(app.noBackupFilesDir, "mira-room-backups/$DEFAULT_ROOM")
    private val obstruction = File(directory, "mira-20260101-000000-000.enc")
    private val source = Message("restart-source", 1, Role.USER, "Synthetic conversation for restart verification")

    @Test fun leavesPendingCleanupForProcessRestart() {
        assumeTrue(args.getString("backupRestartPhase") == "seed")
        val scope = ConsentScope.valueOf(requireNotNull(args.getString("backupRestartScope")))
        check(scope == ConsentScope.HISTORY || scope == ConsentScope.MEMORY)
        check(!directory.exists() && !app.backupCleanup.contains(DEFAULT_ROOM))
        check(obstruction.mkdirs())
        File(obstruction, "fixture").writeText("Synthetic obstruction")
        val memory = Memory("restart-memory", "local", source.id, source.text)
        val backup = app.roomBackups.exportRoom(DEFAULT_ROOM, null, listOf(source), listOf(memory))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var model: MiraViewModel
            scenario.onActivity { model = ViewModelProvider(it)[MiraViewModel::class.java] }
            runBlocking {
                await { model.state.value.loaded }
                withContext(Dispatchers.Main) { model.setConsent(ConsentScope.HISTORY, true) }
                await { model.state.value.data.consent.history }
                if (scope == ConsentScope.MEMORY) {
                    withContext(Dispatchers.Main) { model.setConsent(ConsentScope.MEMORY, true) }
                    await { model.state.value.data.consent.memory }
                }
                withContext(Dispatchers.Main) { model.setConsent(scope, false) }
                await { model.backupDeletionFailure.value != null }
            }
            val consent = model.state.value.data.consent
            assertFalse(if (scope == ConsentScope.HISTORY) consent.history else consent.memory)
            assertEquals(scope.name, app.backupCleanup.getString(DEFAULT_ROOM, null))
            assertTrue(fixture.edit().putInt("pid", Process.myPid())
                .putString("scope", scope.name).putString("backup", backup.fileName).commit())
        }
    }

    @Test fun startupResumesPendingCleanupInNewProcess() {
        assumeTrue(args.getString("backupRestartPhase") == "resume")
        val scope = ConsentScope.valueOf(requireNotNull(fixture.getString("scope", null)))
        val backup = requireNotNull(fixture.getString("backup", null))
        assertNotEquals("The previous app process must be stopped between phases", fixture.getInt("pid", -1), Process.myPid())
        assertEquals(scope.name, app.backupCleanup.getString(DEFAULT_ROOM, null))
        check(File(obstruction, "fixture").delete())
        check(obstruction.delete())
        ActivityScenario.launch(MainActivity::class.java).use {
            runBlocking { await { !app.backupCleanup.contains(DEFAULT_ROOM) } }
            if (scope == ConsentScope.HISTORY) {
                assertFalse(directory.exists())
            } else {
                val sanitized = app.roomBackups.readBackup(DEFAULT_ROOM, backup)
                assertTrue(sanitized.memories.isEmpty())
                assertEquals(source.text, sanitized.messages.single().text)
            }
        }
    }

    private suspend fun await(predicate: () -> Boolean) = withTimeout(15_000L) {
        while (!predicate()) delay(50)
    }
}
