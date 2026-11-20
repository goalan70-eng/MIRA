package com.aislebyte.mira

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.core.*
import com.aislebyte.mira.appearance.*
import com.aislebyte.mira.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppearancePersistenceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun concurrentFieldsPersistWhenStoreIsReopened() = runBlocking {
        val name = "appearance-test-${java.util.UUID.randomUUID()}"
        try {
            val store = AppearanceStore(context, name)
            coroutineScope {
                launch { store.setFont(FontChoice.SERIF) }; launch { store.setBackground("#f5f0e7") }
                launch { store.adjustSize(5) }; launch { store.adjustSize(5) }
            }
            val restored = AppearanceStore(context, name).state.value
            assertEquals(AppearanceSettings(FontChoice.SERIF, 110, "#F5F0E7"), restored)
            assertFalse(store.setBackground("not-a-color")); assertEquals(restored, store.state.value)
        } finally { context.getSharedPreferences(name, 0).edit().clear().commit() }
    }
    @Test fun corruptOrFutureSettingsRecoverWithoutCrashing() {
        val name = "appearance-test-${java.util.UUID.randomUUID()}"
        val prefs = context.getSharedPreferences(name, 0)
        try {
            prefs.edit().putString("font", "FUTURE_FONT").putInt("fontSize", 999).putString("background", "#NOPE00").commit()
            assertEquals(AppearanceSettings(fontSizePercent = 140), AppearanceStore(context, name).state.value)
            prefs.edit().putInt("font", 3).putString("fontSize", "wrong-type").commit()
            assertEquals(AppearanceSettings(), AppearanceStore(context, name).state.value)
        } finally { prefs.edit().clear().commit() }
    }
    @Test fun appearanceResetPreservesEncryptedConversationAndConsent() = runBlocking {
        val name = "appearance-test-${java.util.UUID.randomUUID()}"
        val db = Room.inMemoryDatabaseBuilder(context, MiraDatabase::class.java).build()
        try {
            val chat = RoomLocalStore(db, KeystoreCipher("mira_instrumentation"))
            val data = StoredData(messages = listOf(Message("synthetic-appearance-source", 1, Role.USER, "합성 화면 설정 테스트")), consent = Consent(history = true, memory = true, recall = true))
            chat.save(data)
            val appearance = AppearanceStore(context, name)
            appearance.setFont(FontChoice.MONO); appearance.setBackground("#FAFAFA"); appearance.reset()
            assertEquals(AppearanceSettings(), appearance.state.value)
            assertEquals(data, chat.load())
        } finally { db.close(); context.getSharedPreferences(name, 0).edit().clear().commit() }
    }
}
