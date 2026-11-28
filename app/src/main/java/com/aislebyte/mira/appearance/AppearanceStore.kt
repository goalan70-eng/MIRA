package com.aislebyte.mira.appearance

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Contains display preferences only. No conversation, memory, consent or model input is stored here. */
class AppearanceStore(context: Context, name: String = "mira-appearance-v1") {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val lock = Mutex()
    private fun read(): AppearanceSettings {
        fun string(key: String, default: String) = runCatching { prefs.getString(key, default) ?: default }.getOrDefault(default)
        val font = runCatching { FontChoice.valueOf(string("font", FontChoice.SANS.name)) }.getOrDefault(FontChoice.SANS)
        val size = runCatching { prefs.getInt("fontSize", 100) }.getOrDefault(100)
        val reduceMotion = runCatching { prefs.getBoolean("reduceMotion", false) }.getOrDefault(false)
        val name = string("editorTheme", "")
        val theme = EditorTheme.entries.firstOrNull { it.name == name }
        val terminalChat = runCatching { prefs.getBoolean("terminalChat", true) }.getOrDefault(true)
        return AppearanceSettings(font, size, string("background", BackgroundPreset.INK.hex), reduceMotion, theme, terminalChat).normalized()
    }
    private val mutable = MutableStateFlow(read())
    val state = mutable.asStateFlow()
    suspend fun setReduceMotion(reduce: Boolean) = update { it.copy(reduceMotion = reduce) }
    suspend fun setTerminalChat(enabled: Boolean) = update { it.copy(terminalChat = enabled) }
    suspend fun setFont(font: FontChoice) = update { it.copy(font = font) }
    suspend fun setEditorTheme(theme: EditorTheme?) = update { it.copy(editorTheme = theme) }
    suspend fun setStyle(style: AppearanceStyle) = update(style::applyTo)
    suspend fun setSize(percent: Int) = update { it.copy(fontSizePercent = percent) }
    suspend fun adjustSize(delta: Int) = update { it.copy(fontSizePercent = it.fontSizePercent + delta) }
    suspend fun setBackground(hex: String): Boolean {
        val normalized = AppearancePolicy.normalizeHex(hex) ?: return false
        update { it.copy(backgroundHex = normalized, editorTheme = null) }
        return true
    }
    suspend fun reset() = update { AppearanceSettings() }
    private suspend fun update(transform: (AppearanceSettings) -> AppearanceSettings) = lock.withLock {
        val next = transform(mutable.value).normalized()
        withContext(Dispatchers.IO) {
            check(prefs.edit().putString("font", next.font.name).putInt("fontSize", next.fontSizePercent).putString("background", next.backgroundHex).putBoolean("reduceMotion", next.reduceMotion).putString("editorTheme", next.editorTheme?.name).putBoolean("terminalChat", next.terminalChat).commit()) { "Appearance preferences could not be saved" }
        }
        mutable.value = next
    }
}
