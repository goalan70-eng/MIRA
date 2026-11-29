package com.aislebyte.mira.voice

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import androidx.core.content.ContextCompat

object AndroidMicrophoneAccess {
    fun runtimeGranted(context: Context): Boolean = try {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    } catch (_: RuntimeException) {
        false
    }

    /** Foreground lifecycle is checked separately by the voice controller. */
    fun canRecord(context: Context): Boolean {
        if (!runtimeGranted(context)) return false
        if (context.getSystemService(android.media.AudioManager::class.java)?.isMicrophoneMute == true) return false
        return try {
            val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
            when (appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_RECORD_AUDIO, Process.myUid(), context.opPackageName)) {
                AppOpsManager.MODE_ALLOWED, AppOpsManager.MODE_FOREGROUND -> true
                else -> false
            }
        } catch (_: RuntimeException) {
            false
        }
    }
}
