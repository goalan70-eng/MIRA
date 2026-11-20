package com.aislebyte.core

import com.aislebyte.core.DeviceSetting.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceSettingsHelpTest {
    @Test fun routesExplicitRequestsAndSpecificSymptomsInKorean() {
        mapOf(
            "휴대폰 인터넷이 안 돼" to INTERNET,
            "와이파이가 계속 끊겨" to WIFI,
            "와이파이 설정 열어 줘" to WIFI,
            "와이파이 켜줘" to WIFI,
            "블루투스 설정 어디 있어?" to BLUETOOTH,
            "이어폰 연결이 안 돼" to BLUETOOTH,
            "미디어 음량 좀 높여줘" to VOLUME,
            "동영상 소리가 안 들려" to VOLUME,
            "폰 소리가 안 나" to SOUND,
            "화면이 너무 어두워" to DISPLAY,
            "밝기 설정 열어줘" to DISPLAY,
            "절전 모드 어떻게 켜?" to BATTERY_SAVER,
            "미라 알림이 안 와" to MIRA_NOTIFICATIONS,
            "잠금 화면에서 알림이 안 보여" to LOCK_SCREEN_NOTIFICATIONS,
            "AOD 어디서 켜?" to AOD,
            "개발자 옵션이 안 보여" to DEVELOPER_OPTIONS,
            "USB 디버깅 켜는 법 알려줘" to USB_DEBUGGING,
        ).forEach { (message, target) ->
            assertEquals(message, listOf(target), DeviceSettingsHelp.match(message))
        }
    }

    @Test fun infersAodFromARequestToShowTheClockWithTheScreenOff() {
        listOf(
            "화면이 꺼져도 시계가 보이게 하고 싶어",
            "화면이 꺼졌을 때도 시간을 보고 싶어",
            "Show the clock when the screen is off",
            "Keep showing the time even when my screen is off",
        ).forEach { message -> assertEquals(message, listOf(AOD), DeviceSettingsHelp.match(message)) }
    }

    @Test fun routesExplicitRequestsAndSpecificSymptomsInEnglish() {
        mapOf(
            "My mobile data isn't working" to INTERNET,
            "My Wi‑Fi keeps disconnecting" to WIFI,
            "Open Bluetooth settings, please" to BLUETOOTH,
            "My earbuds won't pair" to BLUETOOTH,
            "Could you lower the media volume?" to VOLUME,
            "Open sound settings" to SOUND,
            "My screen is too dim" to DISPLAY,
            "Turn on battery saver" to BATTERY_SAVER,
            "MIRA notifications never show up" to MIRA_NOTIFICATIONS,
            "Notifications don't show on the lock screen" to LOCK_SCREEN_NOTIFICATIONS,
            "Where is the Always-On Display setting?" to AOD,
            "Developer options settings" to DEVELOPER_OPTIONS,
            "How do I turn on USB debugging?" to USB_DEBUGGING,
        ).forEach { (message, target) ->
            assertEquals(message, listOf(target), DeviceSettingsHelp.match(message))
        }
    }

    @Test fun offersChoicesForMultipleSettingsAndLeavesBroadTroubleUnresolved() {
        assertEquals(
            listOf(BLUETOOTH, WIFI),
            DeviceSettingsHelp.match("블루투스랑 와이파이 설정 열어줘"),
        )
        assertEquals(
            listOf(USB_DEBUGGING, MIRA_NOTIFICATIONS, AOD, DISPLAY),
            DeviceSettingsHelp.match("Open USB debugging, MIRA notifications, AOD, brightness and Wi-Fi settings"),
        )
        assertEquals(
            listOf(MIRA_NOTIFICATIONS, LOCK_SCREEN_NOTIFICATIONS),
            DeviceSettingsHelp.match("알림이 안 와"),
        )
        assertEquals(emptyList<DeviceSetting>(), DeviceSettingsHelp.match("휴대폰이 이상해"))
        assertEquals(emptyList<DeviceSetting>(), DeviceSettingsHelp.match("Help me with my phone settings"))
    }

    @Test fun leavesQuotesHypotheticalsAndOrdinaryQuestionsInChat() {
        listOf(
            "와이파이",
            "AOD가 뭐야?",
            "와이파이랑 블루투스의 차이가 뭐야?",
            "What is USB debugging for?",
            "Does Wi-Fi use less battery than Bluetooth?",
            "Where can I buy Bluetooth earbuds?",
            "Turn on the news about Wi-Fi",
            "블루투스 이어폰 추천해 줘",
            "유선 이어폰 연결이 안 돼",
            "카카오톡 알림이 안 와",
            "인터넷으로 재미있는 영상 찾고 있어",
            "와이파이 소개 문장을 써줘",
            "‘와이파이 설정 열어줘’를 영어로 번역해줘",
            "I wrote \"open Wi-Fi settings\" in the guide",
            "Don't open Wi-Fi settings",
            "만약 와이파이가 안 되면 어떻게 해?",
            "If my Bluetooth won't connect, what could happen?",
            "폰에서 \"와이파이\" 설정 열어줘",
            "휴대폰 설정이 개인정보를 모아?",
            "Does my phone settings page collect any data?",
            "What clock is on the screen when it is off?",
            "화면이 꺼져도 시계가 보이게 하는 장면을 그려줘",
            "오늘 날씨 어때?",
        ).forEach { message -> assertNull(message, DeviceSettingsHelp.match(message)) }
    }

    @Test fun offersManufacturerSpecificPathsForAod() {
        assertEquals(
            "설정 → 잠금화면 및 AOD → Always On Display",
            DeviceSettingsHelp.menuPath(AOD, "Samsung", ko = true),
        )
        assertEquals(
            "설정 → 디스플레이 및 터치 → 화면 항상 켜기",
            DeviceSettingsHelp.menuPath(AOD, "Google", ko = true),
        )
        assertNull(DeviceSettingsHelp.menuPath(AOD, "unknown", ko = true))
        assertEquals("USB 디버깅", DeviceSettingsHelp.searchTerm(USB_DEBUGGING, ko = true))
    }
}

