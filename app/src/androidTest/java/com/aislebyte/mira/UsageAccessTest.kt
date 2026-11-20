package com.aislebyte.mira

import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.usage.AndroidAiUsageReader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run only on the dedicated emulator. Changes AppOps solely for this application's package. */
@RunWith(AndroidJUnit4::class)
class UsageAccessTest {
    @Test fun denialGrantBoundedReadAndRevocation() = runBlocking {
        assumeTrue("Usage AppOps test requires the dedicated Android emulator",
            Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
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
        // Read the package entry, not an optional "Uid mode:" override (which we never alter).
        val originalMode = Regex("(?m)^\\s*GET_USAGE_STATS:\\s*(allow|ignore|deny|default|foreground)\\b")
            .find(original)?.groupValues?.get(1)
            ?: if (original.contains("No operations.")) "default" else error("Cannot determine original usage AppOps mode")
        val reader = AndroidAiUsageReader(context)
        try {
            access("ignore")
            assertFalse(reader.hasAccess())
            val end = System.currentTimeMillis()
            assertNull(reader.foregroundMillis(end - 60_000, end))
            access("allow")
            assertTrue(reader.hasAccess())
            // Dedicated emulator has none of the three allowlisted AI applications installed.
            assertEquals(0L, reader.foregroundMillis(end - 60_000, end))
            assertNull(reader.foregroundMillis(end - 900_001, end))
            assertNull(reader.foregroundMillis(end, end))
            access("ignore")
            assertFalse(reader.hasAccess())
            assertNull(reader.foregroundMillis(end - 60_000, end))
        } finally {
            access(originalMode)
        }
    }
}
