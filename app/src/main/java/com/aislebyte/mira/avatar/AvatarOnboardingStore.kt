package com.aislebyte.mira.avatar

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Only a completion flag. Appearance preferences and prompts never enter preferences or backup. */
class PreferencesAvatarOnboardingStore(context:Context, name:String="mira-avatar-onboarding-v1") : AvatarOnboardingStore {
    private val preferences=context.getSharedPreferences(name,Context.MODE_PRIVATE)
    override suspend fun read():Boolean=withContext(Dispatchers.IO) { preferences.getBoolean("completed",false) }
    override suspend fun write(completed:Boolean):Unit=withContext(Dispatchers.IO) {
        check(preferences.edit().putBoolean("completed",completed).commit()) { "Avatar setup completion could not be saved" }
    }
}
