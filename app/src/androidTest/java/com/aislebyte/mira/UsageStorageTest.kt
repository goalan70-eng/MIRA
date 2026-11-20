package com.aislebyte.mira

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.ai.DemoAwareDialogueEngine
import com.aislebyte.mira.data.*
import com.aislebyte.mira.usage.*
import kotlinx.coroutines.*
import android.os.ParcelFileDescriptor
import android.os.Build
import org.junit.Assume.assumeTrue
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class UsageStorageTest {
    @Test fun oldSettingsDefaultOffAndUsageConsentSurvivesEncryptedStoreReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "usage-compat-${UUID.randomUUID()}.db"
        var db = Room.databaseBuilder(context, MiraDatabase::class.java, name).build()
        try {
            val cipher = KeystoreCipher("mira_instrumentation")
            RoomLocalStore(db, cipher).save(StoredData())
            val oldSettings = JSONObject(db.dao().settings()!!.payload).apply { remove("appUsage") }
            db.dao().setSettings(SettingsEntity(payload = oldSettings.toString()))
            val old = RoomLocalStore(db, cipher).load(); assertFalse(old.consent.appUsage)
            RoomLocalStore(db, cipher).save(old.copy(consent = old.consent.copy(appUsage = true)))
            db.close(); db = Room.databaseBuilder(context, MiraDatabase::class.java, name).build()
            val session = ChatSession(RoomLocalStore(db, cipher), unavailable())
            session.initialize(); assertTrue(session.state.value.data.consent.appUsage); assertFalse(session.state.value.usageAccess)
        } finally { db.close(); context.deleteDatabase(name) }
    }
    @Test fun syntheticUsageSignalRunsScriptedSequenceAndCheckpointPreventsReplay() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val checkpoints = PreferencesUsageCheckpointStore(context)
        val name = "usage-flow-${UUID.randomUUID()}.db"
        var db = Room.databaseBuilder(context, MiraDatabase::class.java, name).build()
        try {
            checkpoints.clear(); var time = 10_000L
            val monitor = UsageMonitor(AiUsageReader { _, _ -> 120_000L }, checkpoints, { time })
            assertNull(monitor.poll(true, true, true)); time += 120_000
            val signal = monitor.poll(true, true, true)!!
            val persisted = context.getSharedPreferences("mira-usage-v1", 0).all
            assertEquals(setOf("armedAt", "lastSignalAt"), persisted.keys)
            assertTrue(persisted.values.all { it is Long })
            val cipher = KeystoreCipher("mira_instrumentation")
            val store = RoomLocalStore(db, cipher)
            store.save(StoredData(stage = Stage.OBSESSION, intensity = 1, consent = Consent(history = true, horror = true, appUsage = true)))
            val session = ChatSession(store, DemoAwareDialogueEngine(unavailable()))
            session.initialize(); session.setDemo(true); session.setUsageAccess(true); session.onAiUsage(signal)
            val effect = session.state.value.effect!!
            assertEquals(EventTrigger.APP_USAGE, effect.envelope.trigger); assertEquals(StorySource.SCRIPTED_DEMO, effect.envelope.source)
            assertEquals(listOf(Role.MIRA), store.load().messages.map { it.role })
            val original = store.load().messages.single().text
            assertNotEquals(original, HorrorDirector.render(original, EffectPhase.DISTORT, 1))
            assertEquals(original, store.load().messages.single().text)
            session.stopEffect(); assertNull(session.state.value.effect)
            session.send("다음 이야기를 이어 가자", "usage-next")
            assertEquals(listOf(Role.MIRA, Role.USER, Role.MIRA), session.state.value.data.messages.map { it.role })
            db.close(); db = Room.databaseBuilder(context, MiraDatabase::class.java, name).build()
            val reopened = ChatSession(RoomLocalStore(db, cipher), DemoAwareDialogueEngine(unavailable())); reopened.initialize()
            assertNull(reopened.state.value.effect); assertFalse(reopened.state.value.usageAccess)
            val newMonitor = UsageMonitor(AiUsageReader { _, _ -> error("Cooldown must not query") }, checkpoints, { time + 1000 })
            assertNull(newMonitor.poll(true, true, true))
            assertTrue(RoomLocalStore(db, cipher).load().messages.none { it.text.contains("⟦̷") })
        } finally { checkpoints.clear(); db.close(); context.deleteDatabase(name) }
    }
    private fun unavailable() = object : PrivateDialogueEngine {
        override suspend fun status() = Availability.NOT_CONFIGURED
        override suspend fun reply(context: DialogueContext): DialogueResult = error("Real inference is forbidden in this test")
    }
    @Test fun actualOsRevocationDuringEncryptedReplyWriteRemovesUnacceptedReactionAfterReopen() = runBlocking {
        assumeTrue("Usage AppOps test requires the dedicated emulator", Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
        val instrumentation = InstrumentationRegistry.getInstrumentation(); val context = instrumentation.targetContext
        assertEquals("com.aislebyte.mira", context.packageName)
        fun shell(command: String): String {
            val descriptor = instrumentation.uiAutomation.executeShellCommand(command)
            return ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
        }
        fun access(mode: String) {
            require(mode in setOf("allow", "ignore", "deny", "default", "foreground"))
            shell("appops set ${context.packageName} GET_USAGE_STATS $mode")
        }
        val original = shell("appops get ${context.packageName} GET_USAGE_STATS")
        val originalMode = Regex("(?m)^\\s*GET_USAGE_STATS:\\s*(allow|ignore|deny|default|foreground)\\b").find(original)?.groupValues?.get(1)
            ?: if (original.contains("No operations.")) "default" else error("Cannot determine original usage mode")
        val name = "usage-revoke-${UUID.randomUUID()}.db"
        var db = Room.databaseBuilder(context, MiraDatabase::class.java, name).build()
        val written = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>(); var job: Job? = null
        try {
            access("allow"); val reader = AndroidAiUsageReader(context); assertTrue(reader.hasAccess())
            val cipher = KeystoreCipher("mira_instrumentation"); val actual = RoomLocalStore(db, cipher)
            actual.save(StoredData(stage = Stage.OBSESSION, intensity = 1, consent = Consent(history = true, horror = true, appUsage = true)))
            var paused = false
            val boundary = object : LocalStore {
                override suspend fun load() = actual.load()
                override suspend fun save(data: StoredData) {
                    actual.save(data)
                    if (!paused && data.messages.any { it.role == Role.MIRA }) { paused = true; written.complete(Unit); release.await() }
                }
            }
            val session = ChatSession(boundary, DemoAwareDialogueEngine(unavailable()), usageAccessCheck = reader::hasAccess)
            session.initialize(); session.setDemo(true); session.setUsageAccess(true)
            job = launch { session.onAiUsage(AiUsageSignal("os-revoke-on-disk")) }
            withTimeout(10_000) { written.await() }
            access("ignore"); assertFalse(reader.hasAccess()); release.complete(Unit); job.join()
            assertNull(session.state.value.effect); assertFalse(session.state.value.busy); assertTrue(session.state.value.data.messages.isEmpty())
            db.close(); db = Room.databaseBuilder(context, MiraDatabase::class.java, name).build()
            val restored = RoomLocalStore(db, cipher).load()
            assertTrue(restored.messages.isEmpty()); assertEquals(1L, restored.nextEventSequence)
        } finally { release.complete(Unit); job?.cancelAndJoin(); access(originalMode); db.close(); context.deleteDatabase(name) }
    }
}
