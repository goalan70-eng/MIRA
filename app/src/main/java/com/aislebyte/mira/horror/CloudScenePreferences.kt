package com.aislebyte.mira.horror

import androidx.core.content.edit
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.aislebyte.core.CloudSceneSpacing

internal fun cloudSceneSpacing(context: Context): CloudSceneSpacing {
    val prefs = context.getSharedPreferences("mira-cloud-scene-spacing", Context.MODE_PRIVATE)
    val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    val elapsed = when {
        !prefs.contains("lastWall") -> null
        boot >= 0 && boot == prefs.getInt("boot", -1) ->
            SystemClock.elapsedRealtime() - prefs.getLong("lastElapsed", 0)
        else -> System.currentTimeMillis() - prefs.getLong("lastWall", 0)
    }
    return CloudSceneSpacing(
        SystemClock::elapsedRealtime, prefs.getInt("minutes", CloudSceneSpacing.DEFAULT_MINUTES), elapsed,
        saveMinutes = { minutes -> prefs.edit { putInt("minutes", minutes) } },
        saveStart = { startedAt ->
            prefs.edit {
                putLong("lastElapsed", startedAt)
                putLong("lastWall", System.currentTimeMillis())
                putInt("boot", boot)
            }
        },
    )
}
