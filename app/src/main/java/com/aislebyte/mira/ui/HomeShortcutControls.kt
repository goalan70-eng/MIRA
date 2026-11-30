package com.aislebyte.mira.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.aislebyte.mira.shortcut.*

@Composable
internal fun HomeShortcutControls(state:HomeShortcutState,hasAvatar:Boolean,ko:Boolean,
    pin:()->Unit,allow:(Boolean)->Unit,preview:()->Unit,restore:()->Unit) {
    fun t(korean:String,english:String)=if(ko) korean else english
    HorizontalDivider(color=MiraPalette.Line)
    Text(t("홈 화면의 MIRA","MIRA on your home screen"),style=MaterialTheme.typography.titleSmall)
    Text(t("선택한 얼굴로 홈 화면 바로가기를 만들어요. 앱 목록의 기본 아이콘은 유지돼요. 아이콘에 쓰는 이미지는 홈 화면 앱에 표시됩니다.",
        "Create a home screen shortcut with your selected portrait. Your app drawer icon stays unchanged. Images used for the icon are shared with your home screen app."),
        style=MaterialTheme.typography.bodySmall,color=MiraPalette.Muted)
    Button(onClick=pin,enabled=state.checked && (state.supported || state.pinned) && hasAvatar && !state.busy,
        modifier=Modifier.fillMaxWidth().testTag("home_shortcut_pin")) {
        Text(if(state.pinned) t("선택한 이미지로 아이콘 갱신","Update shortcut portrait") else t("이 모습으로 홈 화면에 추가","Add this portrait to the home screen"))
    }
    Text(when {
        state.stopping -> t("아이콘 복구를 요청했어요. 홈 화면의 응답을 기다리고 있어요.","Restoring the icon…")
        state.restorePending || state.notice==HomeShortcutNotice.RECOVERY_PENDING -> t("아이콘 복구를 아직 확인하지 못했어요. 앱을 다시 열거나 아래 복구를 눌러 주세요.","Icon restore hasn't been confirmed yet. Reopen MIRA or tap Restore below.")
        state.notice==HomeShortcutNotice.FAILED -> t("홈 화면 아이콘을 변경하지 못했어요. 다시 시도해 주세요.","Couldn't update the home screen icon. Please try again.")
        !hasAvatar -> t("먼저 MIRA 외형을 선택하고 적용해 주세요.","Select and apply a MIRA portrait first.")
        !state.checked -> t("홈 화면 지원 여부 확인 중…","Checking home screen support…")
        !state.supported && !state.pinned -> t("현재 홈 화면 앱에서 바로가기 추가를 지원하지 않아요.","Your home screen app doesn't support shortcuts.")
        state.notice==HomeShortcutNotice.CONFIRM_ON_HOME -> t("휴대폰의 추가 확인 창에서 완료해 주세요. 취소하면 추가되지 않아요.","Confirm the prompt to add the shortcut. If you cancel, it won't be added.")
        state.pinned && state.look!=HomeIconLook.NORMAL -> t("일시적인 아이콘 연출 중이에요.","A temporary icon effect is active.")
        state.pinned -> t("홈 화면 바로가기가 추가되어 있어요.","Home screen shortcut added.")
        else -> t("추가 시 휴대폰에서 한 번 확인이 필요해요.","Your phone will ask you to confirm adding the shortcut.")
    },style=MaterialTheme.typography.bodySmall,color=MiraPalette.Muted,modifier=Modifier.testTag("home_shortcut_status"))
    val canToggle=state.allowed || (state.pinned && hasAvatar && !state.busy && !state.stopping)
    Row(Modifier.fillMaxWidth().toggleable(state.allowed,enabled=canToggle,
        role=Role.Switch,onValueChange=allow).testTag("home_shortcut_horror"),verticalAlignment=Alignment.CenterVertically) {
        Text(t("홈 화면 아이콘 공포 연출","Home icon glitch effects"),Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
        Switch(state.allowed,null,enabled=canToggle)
    }
    Text(t("이번 실행 동안만 글리치 장면에서 아이콘이 바뀌어요. 클라우드로 만든 공포 초상화가 있으면 그중 하나를 보여 주고, 없으면 선택한 얼굴에 효과를 입혀요. 모션 감소 중에는 바뀌지 않아요.",
        "For this session only, glitch scenes may show one of your cloud-made horror portraits, or add an effect to your portrait if there are none. Not while reduced motion is on."),
        style=MaterialTheme.typography.bodySmall,color=MiraPalette.Muted)
    Text(t("바뀐 아이콘은 약 1시간 유지해요. 아래 복구를 누르거나 연출 또는 글리치 모드를 끄면 바로 되돌려요. 홈 화면 반영 시점은 기기에 따라 달라요.",
        "A changed icon stays for about an hour. Restore below, or turn off the effect or Glitch mode, to undo it now. Timing depends on your phone."),
        style=MaterialTheme.typography.bodySmall,color=MiraPalette.Muted)
    OutlinedButton(onClick=preview,enabled=state.ready && state.pinned && hasAvatar && !state.busy && !state.stopping && !state.restorePending && state.cooldownSeconds==0,
        modifier=Modifier.fillMaxWidth().testTag("home_shortcut_preview")) {Text(if(state.cooldownSeconds>0) t("${state.cooldownSeconds}초 후 다시 시험","Try again in ${state.cooldownSeconds}s")
        else t("아이콘 연출 시험 · AI 호출 없음","Preview icon effect"))}
    OutlinedButton(onClick=restore,enabled=state.pinned || state.restorePending,
        modifier=Modifier.fillMaxWidth().testTag("home_shortcut_restore")) {Text(t("아이콘을 원래 모습으로","Restore the original portrait"))}
    Spacer(Modifier.height(4.dp))
}

