package com.aislebyte.mira.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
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
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(t("선택 기능이에요. 허용하지 않아도 모든 성격 단계를 사용할 수 있어요.", "Optional. Every personality stage remains available without it."), color = MiraPalette.Muted)
        Text(t("대상: ChatGPT · Claude · Gemini의 공식 Android 앱", "Targets: official ChatGPT, Claude and Gemini Android apps"))
        Text(t("앱으로 돌아왔을 때만, 허용 이후 최근 15분 안에서 시작과 끝을 확인한 사용 시간만 합산해요. 합계 2분 이상이면 허용을 유지하는 동안 30분에 최대 한 번 허구의 질투 연출을 제안해요.", "Checks only when you return, counting intervals whose start and end are observed within the last 15 minutes after access was enabled. At least 2 minutes may trigger one fictional jealousy sequence per 30 minutes while access remains enabled."))
        Text(t("앱의 대화·화면 내용은 읽지 않아요. 앱 이름·패키지명·상세 사용 기록은 저장하거나 모델에 보내지 않아요. 허용·쿨다운을 위한 시점만 기기에 남겨요.", "Chat and screen contents are not read. App names, packages and detailed usage are not saved or sent to models. Only permission/cooldown time checkpoints stay on this device."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
        Row(Modifier.fillMaxWidth().toggleable(state.data.consent.appUsage, enabled = state.loaded, role = androidx.compose.ui.semantics.Role.Switch,
            onValueChange = { vm.setConsent(ConsentScope.APP_USAGE, it) }).testTag("consent_app_usage"), verticalAlignment = Alignment.CenterVertically) {
            Text(t("사용량에 따른 연출 허용", "Allow usage-based effects"), Modifier.weight(1f))
            Switch(checked = state.data.consent.appUsage, onCheckedChange = null)
        }
        Text(when {
            failed -> t("사용정보를 확인하지 못했어요. 연출을 실행하지 않았어요.", "Could not check usage. No effect was started.")
            state.usageAccess -> t("Android 사용정보 접근: 허용됨", "Android usage access: granted")
            else -> t("Android 사용정보 접근: 꺼짐", "Android usage access: off")
        }, modifier = Modifier.testTag("usage_access_status"), color = MiraPalette.Muted)
        OutlinedButton(enabled = state.loaded && state.data.consent.appUsage, modifier = Modifier.fillMaxWidth().testTag("open_usage_settings"), onClick = {
            try { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))) }
            catch (_: ActivityNotFoundException) {
                try { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } catch (_: Exception) { vm.usageSettingsFailed() }
            } catch (_: Exception) { vm.usageSettingsFailed() }
        }) { Text(t("Android에서 사용정보 접근 설정", "Set usage access in Android")) }
        Text(t("Android 설정에서 직접 허용해야 해요. 나중에 접근을 끄면 다음 확인과 응답 수락 때 다시 검사해 연출을 중단해요.", "You must grant access in Android settings. Withdrawal is checked again on return and before accepting a reaction."), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
        Text(t("OBSESSION 단계 · 공포 연출 허용 · 강도 1 이상에서 작동해요. 연출은 기기 내 규칙으로 선택하고, 실제 모드에서는 기기 내 모델이 반응을 작성해요.",
            "Requires OBSESSION, horror consent and intensity 1 or higher. On-device rules choose the effect, and the on-device model writes the reaction in real mode."))
    }
}

