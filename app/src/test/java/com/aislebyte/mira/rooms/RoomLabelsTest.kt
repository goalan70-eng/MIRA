package com.aislebyte.mira.rooms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomLabelsTest {

    @Test fun autoTitlesShortAndLongFirstMessagesWhileSkippingCommands() {
        assertNull(autoRoomTitleFromMessage("   "))
        assertNull(autoRoomTitleFromMessage("/help"))
        assertEquals("오늘 일정 정리해줘", autoRoomTitleFromMessage("  오늘   일정\n정리해줘 "))
        val longTitle = requireNotNull(
            autoRoomTitleFromMessage("안드로이드 온디바이스 AI 앱에서 프라이버시 백업을 설계하는 방법을 알려줘"),
        )
        assertTrue(longTitle.endsWith("…"))
        assertTrue(longTitle.length <= 29)
    }
}
