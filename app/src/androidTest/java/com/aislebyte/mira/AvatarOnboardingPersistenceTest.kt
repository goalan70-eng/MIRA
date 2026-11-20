package com.aislebyte.mira

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aislebyte.mira.avatar.PreferencesAvatarOnboardingStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AvatarOnboardingPersistenceTest {
    @Test fun firstRunCompletionReopensWithoutStoringAppearanceAnswers()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="onboarding-test-${UUID.randomUUID()}"
        try {
            val subject=PreferencesAvatarOnboardingStore(context,name)
            assertFalse(subject.read());subject.write(true)
            assertTrue(PreferencesAvatarOnboardingStore(context,name).read())
            val stored=context.getSharedPreferences(name,android.content.Context.MODE_PRIVATE).all
            assertEquals(setOf("completed"),stored.keys);assertEquals(true,stored["completed"])
        } finally { context.deleteSharedPreferences(name) }
    }
}
