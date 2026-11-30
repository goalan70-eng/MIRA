package com.aislebyte.mira.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aislebyte.mira.briefing.BriefingPriority
import com.aislebyte.mira.briefing.FocusBriefing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun FocusBriefingPanel(t: MiraCopy) {
    val context = LocalContext.current
    val focus = remember(context) { FocusBriefing.get(context) }
    val state by focus.state.collectAsStateWithLifecycle()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val resumed = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    var choosing by remember { mutableStateOf(false) }
    var settingsFailed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val unsorted = state.entries.filter { it.priority == BriefingPriority.UNSORTED }
    LaunchedEffect(focus, resumed) { if (resumed) focus.refreshAccess() }
    LaunchedEffect(focus, resumed, state.enabled, state.accessGranted, attempt) {
        if (resumed && state.enabled && state.accessGranted) focus.classifyWhileVisible()
    }
    var applications by remember { mutableStateOf<Map<String,String>>(emptyMap()) }
    LaunchedEffect(choosing, resumed, state.enabled, state.selectedPackages) {
        if (resumed && state.enabled && (choosing || state.selectedPackages.isNotEmpty())) {
            applications = withContext(Dispatchers.IO) {
                val manager = context.packageManager
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                manager.queryIntentActivities(intent, 0).associate { app ->
                    app.activityInfo.packageName to app.loadLabel(manager).toString()
                } - context.packageName
            }
        }
    }

    val terminal = LocalAppearanceSettings.current.terminalChat
    val cardShape = RoundedCornerShape(if (terminal) 4.dp else 16.dp)
    LazyColumn(Modifier.fillMaxSize().testTag("briefing_panel"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Surface(
                shape = cardShape,
                color = MiraPalette.Card,
                border = BorderStroke(.5.dp, MiraPalette.Line.copy(alpha = .5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth().toggleable(state.enabled, role = Role.Switch, onValueChange = {
                        focus.setEnabled(it)
                        if (!it) choosing = false
                    }).testTag("briefing_enable").padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t("코딩 집중 브리핑", "Focus briefing"), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(state.enabled, onCheckedChange = null, colors = MiraPalette.switchColors())
                    }
                    HorizontalDivider(thickness = .5.dp, color = MiraPalette.Line.copy(alpha = .5f))
                    Text(t("선택한 앱의 알림만 기기에서 중요도별로 정리해요. 최근 30분간 최대 12개를 메모리에 두고, 끄면 지워져요.",
                        "Sorts notifications from selected apps by priority on this device. Keeps up to 12 in memory for 30 minutes, and clears them when turned off."),
                        style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted,
                        modifier = Modifier.testTag("briefing_disclosure"))
                }
            }
        }
        if (state.enabled) {
            item {
                OutlinedButton({ choosing = !choosing }, Modifier.testTag("briefing_choose")) {
                    Text(if (choosing) t("앱 선택 마치기", "Done selecting apps")
                        else t("앱 선택 · ${state.selectedPackages.size}개", "Select apps · ${state.selectedPackages.size}"))
                }
            }
            if (choosing) {
                val packages = (applications.keys + state.selectedPackages).sortedBy { applications[it] ?: it }
                items(packages, key = { "pkg:$it" }) { pkg ->
                    val selected = pkg in state.selectedPackages
                    Row(Modifier.fillMaxWidth().toggleable(selected, role = Role.Checkbox, onValueChange = { checked ->
                        val previous = focus.state.value.selectedPackages
                        focus.setSelectedPackages(if (checked) previous + pkg else previous - pkg)
                    }).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(selected, onCheckedChange = null)
                        Text(applications[pkg] ?: pkg, Modifier.padding(start = 12.dp))
                    }
                }
            }
            if (!state.accessGranted) item {
                OutlinedButton({
                    try {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        settingsFailed = false
                    } catch (_: ActivityNotFoundException) { settingsFailed = true }
                    catch (_: SecurityException) { settingsFailed = true }
                }, enabled = state.selectedPackages.isNotEmpty(), modifier = Modifier.testTag("briefing_access")) {
                    Text(t("Android 알림 접근 허용", "Allow Android notification access"))
                }
                if (settingsFailed) Text(t("Android 설정에서 ‘알림 접근’을 검색해 주세요.", "Search for notification access in Android settings."))
            }
            if (state.accessGranted && !choosing) {
                if (state.entries.isEmpty()) item {
                    Text(t("선택한 앱에 새 알림이 오면 여기에 표시돼요.", "New alerts from selected apps will appear here."))
                }
                if (state.classifying) item { Text(t("기기 AI가 분류 중이에요…", "Classifying on device…")) }
                for (priority in listOf(BriefingPriority.NOW, BriefingPriority.UNSORTED, BriefingPriority.LATER)) {
                    val group = state.entries.filter { it.priority == priority }
                    if (group.isNotEmpty()) {
                        item {
                            Text(when (priority) {
                                BriefingPriority.NOW -> t("지금 확인", "Review now")
                                BriefingPriority.LATER -> t("나중에 보기", "Review later")
                                BriefingPriority.UNSORTED -> t("미분류 · 직접 확인", "Unsorted · review manually")
                            }, style = MaterialTheme.typography.titleMedium)
                        }
                        items(group, key = { "alert:" + it.key }) { alert ->
                            Column {
                                Text(applications[alert.packageName] ?: alert.packageName, style = MaterialTheme.typography.labelSmall)
                                if (alert.title.isNotEmpty()) Text(alert.title, style = MaterialTheme.typography.titleSmall)
                                if (alert.text.isNotEmpty()) Text(alert.text)
                            }
                        }
                    }
                }
                if (unsorted.isNotEmpty() && !state.classifying) item {
                    TextButton({ attempt++ }) { Text(t("기기 AI 분류 다시 시도", "Retry on-device classification")) }
                }
            }
        }
    }
}
