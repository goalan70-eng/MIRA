package com.aislebyte.mira.usage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsageEventsReducerTest {
    private val chat = AiApp.CHATGPT
    private val claude = AiApp.CLAUDE
    private fun reducer() = UsageEventsReducer(100, 1_000)

    @Test fun countsOnlyExplicitlyCompletedIntervals() {
        val r = reducer()
        r.accept(200, UsageEventKind.RESUMED, chat, 1)
        r.accept(350, UsageEventKind.PAUSED, chat, 1)
        r.accept(500, UsageEventKind.RESUMED, claude, 2)
        r.accept(700, UsageEventKind.STOPPED, claude, 2)
        assertEquals(350L, r.totalMillis())
    }

    @Test fun missingStartAndOpenEndContributeNothing() {
        val r = reducer()
        r.accept(200, UsageEventKind.PAUSED, chat, 1)
        r.accept(300, UsageEventKind.RESUMED, chat, 1)
        assertEquals(0L, r.totalMillis())
    }

    @Test fun anotherAppResumeClosesTargetWithoutExposingItsIdentifier() {
        val r = reducer()
        r.accept(200, UsageEventKind.RESUMED, chat, 1)
        r.accept(400, UsageEventKind.RESUMED, null, 90)
        r.accept(700, UsageEventKind.PAUSED, chat, 1)
        assertEquals(200L, r.totalMillis())
    }

    @Test fun repeatedResumesDoNotResetStartOrDoubleCount() {
        val r = reducer()
        r.accept(200, UsageEventKind.RESUMED, chat, 1)
        r.accept(300, UsageEventKind.RESUMED, chat, 1)
        r.accept(400, UsageEventKind.PAUSED, chat, 1)
        r.accept(450, UsageEventKind.STOPPED, chat, 1)
        assertEquals(200L, r.totalMillis())
    }

    @Test fun overlappingTargetsCountTheirUnionOnly() {
        val r = reducer()
        r.accept(200, UsageEventKind.RESUMED, chat, 1)
        r.accept(300, UsageEventKind.RESUMED, claude, 2)
        r.accept(500, UsageEventKind.PAUSED, chat, 1)
        r.accept(600, UsageEventKind.PAUSED, claude, 2)
        assertEquals(400L, r.totalMillis())
    }

    @Test fun laterPauseOfRemainingSplitScreenAppCountsItsTailOnce() {
        val r = reducer()
        r.accept(200, UsageEventKind.RESUMED, chat, 1)
        r.accept(300, UsageEventKind.RESUMED, claude, 2)
        r.accept(400, UsageEventKind.PAUSED, claude, 2)
        r.accept(700, UsageEventKind.PAUSED, chat, 1)
        assertEquals(500L, r.totalMillis())
    }

    @Test fun stalePauseFromDifferentActivityCannotEndCurrentActivity() {
        val r = reducer()
        r.accept(200, UsageEventKind.RESUMED, chat, 1)
        r.accept(300, UsageEventKind.RESUMED, chat, 2)
        r.accept(400, UsageEventKind.PAUSED, chat, 1)
        r.accept(700, UsageEventKind.STOPPED, chat, 2)
        assertEquals(500L, r.totalMillis())
    }

    @Test fun screenOffEndsObservedIntervalAndLaterPauseDoesNotExtendIt() {
        val r = reducer()
        r.accept(200, UsageEventKind.RESUMED, chat, 1)
        r.accept(300, UsageEventKind.SCREEN_OFF)
        r.accept(800, UsageEventKind.PAUSED, chat, 1)
        assertEquals(100L, r.totalMillis())
    }

    @Test fun keyguardEndsObservedInterval() {
        val r = reducer()
        r.accept(200, UsageEventKind.RESUMED, chat, 1)
        r.accept(450, UsageEventKind.KEYGUARD_SHOWN)
        assertEquals(250L, r.totalMillis())
    }

    @Test fun resumesWhileScreenOffOrLockedCannotAccumulateUsage() {
        val r = reducer()
        r.accept(110, UsageEventKind.SCREEN_OFF)
        r.accept(120, UsageEventKind.KEYGUARD_SHOWN)
        r.accept(200, UsageEventKind.RESUMED, chat, 1)
        r.accept(300, UsageEventKind.PAUSED, chat, 1)
        r.accept(400, UsageEventKind.SCREEN_ON)
        r.accept(450, UsageEventKind.RESUMED, chat, 1)
        r.accept(500, UsageEventKind.PAUSED, chat, 1)
        r.accept(600, UsageEventKind.KEYGUARD_HIDDEN)
        r.accept(700, UsageEventKind.RESUMED, chat, 1)
        r.accept(800, UsageEventKind.PAUSED, chat, 1)
        assertEquals(100L, r.totalMillis())
    }

    @Test fun moreThanFiveThousandEventsFailsClosed() {
        val r = reducer()
        r.accept(100, UsageEventKind.RESUMED, chat, 1)
        r.accept(200, UsageEventKind.PAUSED, chat, 1)
        repeat(4_999) { r.accept(300, UsageEventKind.OTHER) }
        assertNull(r.totalMillis())
    }

    @Test fun exactWindowAndEventLimitsStillAllowCompletedUsage() {
        val r = UsageEventsReducer(0, 900_000)
        r.accept(0, UsageEventKind.RESUMED, chat, 1)
        repeat(4_998) { r.accept(400_000, UsageEventKind.OTHER) }
        r.accept(900_000, UsageEventKind.PAUSED, chat, 1)
        assertEquals(900_000L, r.totalMillis())
    }

    @Test fun shutdownDiscardsOpenIntervalAndIgnoresEventsUntilStartup() {
        val r = reducer()
        r.accept(120, UsageEventKind.RESUMED, chat, 1)
        r.accept(150, UsageEventKind.PAUSED, chat, 1)
        r.accept(200, UsageEventKind.RESUMED, chat, 1)
        r.accept(300, UsageEventKind.SHUTDOWN)
        r.accept(400, UsageEventKind.RESUMED, chat, 1)
        r.accept(500, UsageEventKind.PAUSED, chat, 1)
        r.accept(600, UsageEventKind.STARTUP)
        r.accept(650, UsageEventKind.PAUSED, chat, 1)
        r.accept(700, UsageEventKind.RESUMED, claude, 2)
        r.accept(800, UsageEventKind.PAUSED, claude, 2)
        assertEquals(130L, r.totalMillis())
    }

    @Test fun startupWithoutShutdownAlsoDiscardsUnknownOpenInterval() {
        val r = reducer()
        r.accept(200, UsageEventKind.RESUMED, chat, 1)
        r.accept(300, UsageEventKind.STARTUP)
        r.accept(400, UsageEventKind.PAUSED, chat, 1)
        assertEquals(0L, r.totalMillis())
    }

    @Test fun outOfOrderStreamFailsClosedEvenAfterACompletedInterval() {
        val r = reducer()
        r.accept(200, UsageEventKind.RESUMED, chat, 1)
        r.accept(400, UsageEventKind.PAUSED, chat, 1)
        r.accept(300, UsageEventKind.OTHER)
        assertNull(r.totalMillis())
    }

    @Test fun outsideWindowEventsFailClosedInsteadOfExtendingInterval() {
        for (outside in listOf(99L, 1_001L)) {
            val r = reducer()
            r.accept(200, UsageEventKind.RESUMED, chat, 1)
            r.accept(outside, UsageEventKind.PAUSED, chat, 1)
            assertNull(r.totalMillis())
        }
    }

    @Test fun invalidOrUnboundedWindowsFailClosed() {
        assertNull(UsageEventsReducer(-1, 100).totalMillis())
        assertNull(UsageEventsReducer(100, 100).totalMillis())
        assertNull(UsageEventsReducer(200, 100).totalMillis())
        assertNull(UsageEventsReducer(0, 900_001).totalMillis())
        assertNull(UsageEventsReducer(Long.MIN_VALUE, Long.MAX_VALUE).totalMillis())
    }

    @Test fun boundaryAndEqualTimestampEventsDoNotInflateDuration() {
        val r = reducer()
        r.accept(100, UsageEventKind.RESUMED, chat, 1)
        r.accept(100, UsageEventKind.PAUSED, chat, 1)
        r.accept(100, UsageEventKind.RESUMED, claude, 2)
        r.accept(1_000, UsageEventKind.STOPPED, claude, 2)
        assertEquals(900L, r.totalMillis())
    }
}
