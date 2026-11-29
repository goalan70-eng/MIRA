package com.aislebyte.mira

import android.os.ParcelFileDescriptor
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.Availability
import com.aislebyte.core.Consent
import com.aislebyte.core.Stage
import com.aislebyte.core.StoredData
import com.aislebyte.mira.data.KeystoreCipher
import com.aislebyte.mira.data.MiraDatabase
import com.aislebyte.mira.data.RoomLocalStore
import com.aislebyte.mira.usage.PreferencesUsageCheckpointStore
import com.aislebyte.mira.usage.UsageCheckpoint
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic room and watermark only. No model is called and no usage event is created. */
@RunWith(AndroidJUnit4::class)
class UsageArmingStartupTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as MiraApplication

    @Test fun pendingAvailabilityCheckKeepsTheArmedIntervalForAnEligibleResult() =
        verifyArmedInterval(Availability.AVAILABLE)

    @Test fun settledUnavailabilityStillDisarmsTheInterval() =
        verifyArmedInterval(Availability.UNAVAILABLE)

    private fun verifyArmedInterval(result: Availability) {
        val original = shell("appops get ${app.packageName} GET_USAGE_STATS")
        val originalMode = Regex("(?m)^\\s*GET_USAGE_STATS:\\s*(allow|ignore|deny|default|foreground)\\b")
            .find(original)?.groupValues?.get(1) ?: "default"
        val room = UUID.randomUUID().toString().replace("-", "")
        val database = "mira-room-$room.db"
        val checkpoints = PreferencesUsageCheckpointStore(app, "mira-usage-$room")
        val owner = ViewModelStore()
        try {
            shell("appops set ${app.packageName} GET_USAGE_STATS allow")
            val fixture = Room.databaseBuilder(app, MiraDatabase::class.java, database)
                .addMigrations(MiraDatabase.MIGRATION_1_2, MiraDatabase.MIGRATION_2_3).build()
            val armed = System.currentTimeMillis() - 10_000
            try {
                runBlocking {
                    RoomLocalStore(fixture, KeystoreCipher("mira_fields_room_$room")).save(StoredData(
                        consent = Consent(history = true, horror = true, appUsage = true),
                        stage = Stage.OBSESSION, intensity = 1,
                    ))
                    checkpoints.save(UsageCheckpoint(armedAt = armed))
                }
            } finally {
                fixture.close()
            }
            val lookup = CompletableDeferred<Availability>()
            lateinit var model: MiraViewModel
            instrumentation.runOnMainSync {
                model = ViewModelProvider(owner, object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T =
                        MiraViewModel(app, room, availabilityLookup = { lookup.await() }) as T
                })[MiraViewModel::class.java]
            }
            runBlocking {
                await { model.state.value.loaded }
                instrumentation.runOnMainSync { model.onForeground() }
                delay(1_000)
                assertEquals("An unfinished check must not disarm", armed, checkpoints.load().armedAt)
                lookup.complete(result)
                await { !model.availabilityChecking.value }
                if (result == Availability.AVAILABLE) {
                    delay(1_000)
                    assertEquals(armed, checkpoints.load().armedAt)
                } else withTimeout(5_000) { while (checkpoints.load().armedAt != 0L) delay(50) }
                instrumentation.runOnMainSync { model.onBackground() }
            }
        } finally {
            instrumentation.runOnMainSync { owner.clear() }
            runBlocking { checkpoints.clear() }
            app.deleteDatabase(database)
            KeystoreCipher("mira_fields_room_$room").deleteKey()
            shell("appops set ${app.packageName} GET_USAGE_STATS $originalMode")
        }
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }

    private suspend fun await(predicate: () -> Boolean) = withTimeout(10_000L) {
        while (!predicate()) delay(50)
    }
}
