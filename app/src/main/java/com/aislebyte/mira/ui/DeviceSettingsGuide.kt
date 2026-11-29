package com.aislebyte.mira.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.aislebyte.core.DeviceSetting
import com.aislebyte.core.DeviceSettingsHelp

@Composable
internal fun DeviceSettingsGuide(
    suggestions: List<DeviceSetting>,
    ko: Boolean,
    onClose: () -> Unit,
) {
    val t = MiraCopy(ko)
    val context = LocalContext.current
    val systemKo = Resources.getSystem().configuration.locales[0].language == "ko"
    var selected by remember(suggestions) { mutableStateOf(suggestions.singleOrNull()) }
    var showScreenshot by remember { mutableStateOf(false) }
    var feedback by remember(selected) { mutableStateOf<String?>(null) }
    val setting = selected

    if (showScreenshot && setting != null) {
        SettingsScreenshotGuide(
            targetLabel = DeviceSettingsHelp.label(setting, ko),
            aliases = DeviceSettingsHelp.aliases(setting),
            ko = ko,
            onClose = { showScreenshot = false },
        )
        return
    }

    AlertDialog(
        modifier = Modifier.testTag("settings_help"),
        onDismissRequest = onClose,
        title = { Text(t("설정 도우미", "Settings guide")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (setting == null) {
                    Text(t("어떤 설정을 찾고 있나요?", "Which setting are you looking for?"))
                    val choices = suggestions.ifEmpty {
                        listOf(DeviceSetting.INTERNET, DeviceSetting.SOUND, DeviceSetting.DISPLAY, DeviceSetting.MIRA_NOTIFICATIONS)
                    }
                    choices.forEach { choice ->
                        OutlinedButton(
                            onClick = { selected = choice },
                            modifier = Modifier.fillMaxWidth().testTag("settings_choice_${choice.name}"),
                        ) { Text(DeviceSettingsHelp.label(choice, ko)) }
                    }
                } else {
                    val label = DeviceSettingsHelp.label(setting, ko)
                    val term = DeviceSettingsHelp.searchTerm(setting, systemKo, Build.MANUFACTURER)
                    val direct = directSettingsIntents(setting, context.packageName)
                    Text(label)
                    DeviceSettingsHelp.menuPath(setting, Build.MANUFACTURER, ko)?.let { Text(it) }
                    if (direct.isNotEmpty()) {
                        Button(
                            onClick = {
                                feedback = settingsLaunchFeedback(context, direct, t)
                            },
                            modifier = Modifier.fillMaxWidth().testTag("settings_direct_open"),
                        ) {
                            Text(if (setting == DeviceSetting.USB_DEBUGGING)
                                t("개발자 옵션 열기", "Open developer options")
                            else t("관련 설정 열기", "Open related settings"))
                        }
                    }
                    if (setting == DeviceSetting.DEVELOPER_OPTIONS || setting == DeviceSetting.USB_DEBUGGING) {
                        val buildNumberPath = if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) {
                            t("휴대전화 정보 → 소프트웨어 정보 → 빌드번호", "About phone → Software information → Build number")
                        } else {
                            t("휴대전화 정보 → 빌드번호", "About phone → Build number")
                        }
                        Text(t(
                            "개발자 옵션이 보이지 않으면 $buildNumberPath 경로에서 빌드번호를 7번 탭하세요.",
                            "If Developer options is hidden, follow $buildNumberPath and tap Build number seven times.",
                        ))
                        OutlinedButton(
                            onClick = {
                                feedback = settingsLaunchFeedback(context, listOf(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)), t)
                            },
                            modifier = Modifier.fillMaxWidth().testTag("settings_about_phone_open"),
                        ) { Text(t("휴대전화 정보 열기", "Open About phone")) }
                    }
                    Text(t("설정 검색에서 ‘$term’을 찾아보세요.", "Look for “$term” in Settings search."))
                    OutlinedButton(
                        onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText(t("설정 검색어", "Settings search term"), term))
                            feedback = t("검색어를 복사했어요.", "Search term copied.")
                        },
                        modifier = Modifier.fillMaxWidth().testTag("settings_search_copy"),
                    ) { Text(t("검색어 복사", "Copy search term")) }
                    OutlinedButton(
                        onClick = { feedback = settingsLaunchFeedback(context, emptyList(), t) },
                        modifier = Modifier.fillMaxWidth().testTag("settings_search_open"),
                    ) { Text(t("설정 검색 열기", "Open Settings search")) }
                    OutlinedButton(
                        onClick = { showScreenshot = true },
                        modifier = Modifier.fillMaxWidth().testTag("settings_screenshot_open"),
                    ) { Text(t("설정 스크린샷에서 찾기", "Find in a Settings screenshot")) }
                    feedback?.let { Text(it) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(t("닫기", "Close")) } },
        dismissButton = {
            if (setting != null && suggestions.size != 1) {
                TextButton(onClick = { selected = null }) { Text(t("항목 선택", "Choose a setting")) }
            }
        },
    )
}

private fun directSettingsIntents(setting: DeviceSetting, packageName: String): List<Intent> = when (setting) {
    DeviceSetting.INTERNET -> listOf(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY), Intent(Settings.ACTION_WIFI_SETTINGS))
    DeviceSetting.WIFI -> listOf(Intent(Settings.ACTION_WIFI_SETTINGS))
    DeviceSetting.BLUETOOTH -> listOf(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    DeviceSetting.VOLUME -> listOf(Intent(Settings.Panel.ACTION_VOLUME), Intent(Settings.ACTION_SOUND_SETTINGS))
    DeviceSetting.SOUND -> listOf(Intent(Settings.ACTION_SOUND_SETTINGS))
    DeviceSetting.DISPLAY -> listOf(Intent(Settings.ACTION_DISPLAY_SETTINGS))
    DeviceSetting.MIRA_NOTIFICATIONS -> listOf(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
    )
    DeviceSetting.DEVELOPER_OPTIONS, DeviceSetting.USB_DEBUGGING -> listOf(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
    DeviceSetting.BATTERY_SAVER -> listOf(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
    DeviceSetting.AOD, DeviceSetting.LOCK_SCREEN_NOTIFICATIONS -> emptyList()
}

private fun settingsLaunchFeedback(context: Context, direct: List<Intent>, t: MiraCopy): String? {
    if (direct.any { context.tryOpenSettings(it) }) return null
    if (context.tryOpenSettings(Intent(Settings.ACTION_APP_SEARCH_SETTINGS))) {
        return if (direct.isEmpty()) null else t("대신 설정 검색을 열었어요.", "Opened Settings search.")
    }
    if (context.tryOpenSettings(Intent(Settings.ACTION_SETTINGS))) {
        return t("설정 앱을 열었어요. 상단 검색을 이용해 주세요.", "Opened Settings. Use the search bar at the top.")
    }
    return t("설정 앱을 열 수 없어요. 기기의 설정을 직접 열어 주세요.", "Could not open Settings. Open it manually.")
}

private fun Context.tryOpenSettings(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
