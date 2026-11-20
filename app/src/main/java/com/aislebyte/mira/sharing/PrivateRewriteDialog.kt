package com.aislebyte.mira.sharing

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.aislebyte.mira.ui.MiraCopy
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun PrivateRewriteDialog(
    t: MiraCopy,
    source: String,
    suggest: suspend (String) -> List<Term>?,
    onStart: () -> Unit,
    onClose: () -> Unit,
) {
    var opened by remember { mutableStateOf(false) }
    val secure = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)
    if (!opened) {
        AlertDialog(onDismissRequest = onClose, properties = secure,
            title = { Text(t("외부 AI에 보낼 질문 익명화", "Anonymize a question")) },
            text = { Text(t("이 문단에서 가릴 표현을 기기 안에서 찾습니다. 대화와 기억에 저장하지 않아요.",
                "Find private details on this device. The passage stays out of chat and memory.")) },
            confirmButton = { TextButton({ onStart(); opened = true }, Modifier.testTag("rewrite_open")) {
                Text(t("기기에서 검토", "Review on device"))
            } },
            dismissButton = { TextButton(onClose) { Text(t("취소", "Cancel")) } },
        )
        return
    }
    CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
        val context = LocalContext.current
        val terms = remember { mutableStateListOf<Term>().apply { addAll(PrivateRewrite.rules(source)) } }
        val excluded = remember { mutableStateListOf<Term>() }
        var busy by remember { mutableStateOf(true) }
        var modelUsed by remember { mutableStateOf(false) }
        var original by remember { mutableStateOf(TextFieldValue(source)) }
        LaunchedEffect(source) {
            val found = withTimeoutOrNull(20_000) { suggest(source) }
            if (found != null) {
                terms.addAll(found.filter { candidate -> terms.none { it.sameSelection(candidate) } })
                modelUsed = true
            }
            busy = false
        }
        val draft = PrivateRewrite.render(source, terms.filter { it !in excluded }, t.ko)
        AlertDialog(onDismissRequest = onClose, properties = secure,
            title = { Text(t("질문 익명화", "Anonymize question")) },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(when {
                        busy -> t("기기 모델이 이름과 내부 명칭을 찾고 있어요…", "Checking names and internal terms on device…")
                        modelUsed -> t("기기 모델과 기본 패턴으로 찾았습니다.", "Checked with the on-device model and pattern matching.")
                        else -> t("기기 모델 제안을 사용할 수 없어 기본 패턴만 적용했습니다.", "Model suggestions are unavailable. Pattern matches are ready.")
                    })
                    OutlinedTextField(original, { original = it }, readOnly = true, modifier = Modifier.fillMaxWidth().testTag("rewrite_original"),
                        label = { Text(t("원문 · 길게 눌러 추가 선택", "Original · long press to select more")) })
                    val selection = original.selection
                    val chosen = PrivateRewrite.manualTerm(source, selection.min, selection.max)
                    if (chosen != null) TextButton(modifier = Modifier.testTag("rewrite_add"), onClick = {
                        val term = terms.firstOrNull { it.sameSelection(chosen) } ?: chosen.also { terms.add(it) }
                        excluded.remove(term)
                    }) { Text(t("선택한 표현도 가리기", "Mask selected text")) }
                    terms.forEach { term ->
                        val checked = term !in excluded
                        Row(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox,
                            onValueChange = { if (it) excluded.remove(term) else excluded.add(term) }),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(checked, onCheckedChange = null)
                            Text(term.text, Modifier.padding(8.dp))
                        }
                    }
                    Text(t("복사할 초안", "Draft to copy"), style = MaterialTheme.typography.titleSmall)
                    Text(draft, Modifier.testTag("rewrite_preview"))
                    Text(t("남은 개인정보를 확인한 뒤 복사하세요.", "Check the draft for remaining private details before copying."))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clip = ClipData.newPlainText("MIRA", draft)
                    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                    Toast.makeText(context, t("검토한 초안을 복사했어요.", "Reviewed draft copied."), Toast.LENGTH_SHORT).show()
                    onClose()
                }, enabled = !busy && draft != source, modifier = Modifier.testTag("rewrite_copy")) {
                    Text(t("확인 후 복사", "Copy reviewed draft"))
                }
            },
            dismissButton = { TextButton(onClose) { Text(t("닫기", "Close")) } },
        )
    }
}
