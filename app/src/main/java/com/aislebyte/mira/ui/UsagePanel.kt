package com.aislebyte.mira.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aislebyte.core.*
import com.aislebyte.mira.MiraViewModel

@Composable
internal fun UsageSettingsContent(vm: MiraViewModel, state: ChatState) {
    val t = MiraCopy(state.data.language == Language.KO)
    val failed by vm.usageReadFailed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val terminal = LocalAppearanceSettings.current.terminalChat
    val cardShape = RoundedCornerShape(if (terminal) 4.dp else 16.dp)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            shape = cardShape,
            color = MiraPalette.Card,
            border = BorderStroke(.5.dp, MiraPalette.Line.copy(alpha = .5f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth().toggleable(state.data.consent.appUsage, enabled = state.loaded, role = androidx.compose.ui.semantics.Role.Switch,
                        onValueChange = { vm.setConsent(ConsentScope.APP_USAGE, it) }).testTag("consent_app_usage"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(t("사용량에 따른 연출 허용", "Allow usage-based effects"), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = state.data.consent.appUsage, onCheckedChange = null, colors = MiraPalette.switchColors())
                }
                HorizontalDivider(thickness = .5.dp, color = MiraPalette.Line.copy(alpha = .5f))
                Text(t("ChatGPT · Claude · Gemini를 최근 15분 내 2분 이상 사용한 뒤 돌아오면, 글리치 모드에서 화면 연출이 나타날 수 있어요. 최대 30분에 한 번이에요.", "When you return after using ChatGPT, Claude, or Gemini for 2+ minutes in the last 15 minutes, Glitch mode may show a screen effect, at most once every 30 minutes."),
                    style = MaterialTheme.typography.bodySmall)
                Text(t("선택 기능이며 다른 앱의 대화·화면은 읽지 않아요. 앱 이름·사용 기록은 저장하거나 모델에 보내지 않아요.", "Optional. Other apps' content is never read, and app names and usage logs are never saved or sent to any model."),
                    style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
            }
        }
        Surface(
            shape = cardShape,
            color = MiraPalette.Card,
            border = BorderStroke(.5.dp, MiraPalette.Line.copy(alpha = .5f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(when {
                    failed -> t("사용정보를 확인하지 못했어요.", "Couldn't check usage access.")
                    state.usageAccess -> t("Android 사용정보 접근: 허용됨", "Android usage access: granted")
                    else -> t("Android 사용정보 접근: 꺼짐", "Android usage access: off")
                }, modifier = Modifier.testTag("usage_access_status"), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                OutlinedButton(enabled = state.loaded && state.data.consent.appUsage, modifier = Modifier.fillMaxWidth().testTag("open_usage_settings"), onClick = {
                    try { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, "package:${context.packageName}".toUri())) }
                    catch (_: ActivityNotFoundException) {
                        try { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } catch (_: Exception) { vm.usageSettingsFailed() }
                    } catch (_: Exception) { vm.usageSettingsFailed() }
                }) { Text(t("Android에서 사용정보 접근 설정", "Open Android usage access settings")) }
            }
        }
    }
}

