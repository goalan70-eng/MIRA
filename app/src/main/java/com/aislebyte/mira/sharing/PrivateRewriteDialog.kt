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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun PrivateRewriteDialog(
    t: MiraCopy,
    source: String,
    suggest: suspend (String) -> com.aislebyte.core.ModelSuggestions<List<Term>>?,
    onStart: () -> Unit,
    initiallyOpened: Boolean = false,
    onRelay: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    var opened by remember(source) { mutableStateOf(initiallyOpened) }
    val secure = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)
    if (!opened) {
        AlertDialog(onDismissRequest = onClose, properties = secure,
            title = { Text(if (onRelay != null) t("공유한 텍스트", "Shared text") else t("공유할 텍스트·로그 가리기", "Redact text or logs for sharing")) },
            text = { Column {
                if (onRelay != null) TextButton(onRelay, Modifier.testTag("shared_open_relay")) { Text(t("AI 답변 교차 검토", "Cross-check AI answers")) }
                Text(t("텍스트에서 전화번호, 주소, 인증 정보와 개인 경로를 기기 안에서 찾습니다. 대화와 기억에 저장하지 않아요.",
                "Find phone numbers, addresses, credentials, and file paths on this device. Your text stays out of chat and memory.")) } },
            confirmButton = { TextButton({ onStart(); opened = true }, Modifier.testTag("rewrite_open")) {
                Text(t("기기에서 검토", "Review on device"))
            } },
            dismissButton = { TextButton(onClose) { Text(t("취소", "Cancel")) } },
        )
        return
    }
    CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
        val context = LocalContext.current
        val terms = remember(source) { mutableStateListOf<Term>() }
        val modelEligible = remember(source) { PrivateRewrite.acceptsModelInput(source) }
        var rulesReady by remember(source) { mutableStateOf(false) }
        val excluded = remember { mutableStateListOf<Term>() }
        var busy by remember { mutableStateOf(true) }
        var modelPartial by remember { mutableStateOf(false) }
        var modelUsed by remember { mutableStateOf(false) }
        LaunchedEffect(source) {
            terms.addAll(withContext(Dispatchers.Default) { PrivateRewrite.rules(source) })
            rulesReady = true
            val found = if (modelEligible) withTimeoutOrNull(20_000) { suggest(source) } else null
            if (found != null) {
                terms.addAll(found.value.filter { candidate -> terms.none { it.sameSelection(candidate) } })
                modelUsed = true
                modelPartial = !found.complete
            }
            busy = false
        }
        val selected = terms.toList() - excluded.toSet()
        val draft = remember(source, selected, t.ko) { PrivateRewrite.render(source, selected, t.ko) }
        var termsPage by remember(source) { mutableIntStateOf(0) }
        AlertDialog(onDismissRequest = onClose, properties = secure,
            title = { Text(t("공유할 내용 검토", "Review before copying")) },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(when {
                        !rulesReady -> t("전체 텍스트에서 기본 패턴을 검사하고 있어요…", "Checking the full text for private details…")
                        !modelEligible -> t("전체 텍스트에 기본 패턴을 적용했어요. 긴 입력은 기기 모델로 이름을 확인하지 않으므로 직접 검토해 주세요.",
                            "Pattern matching scanned the full text. Because this text is long, review names manually.")
                        busy -> t("기기 모델이 이름과 내부 명칭을 찾고 있어요…", "Checking names and internal terms on device…")
                        modelPartial -> t("일부 제안만 확인했어요. 공유하기 전에 직접 검토해 주세요.", "Only some suggestions were found. Review the text carefully before sharing.")
                        modelUsed -> t("기기 모델과 기본 패턴으로 찾았습니다.", "Checked with the on-device model and pattern matching.")
                        else -> t("기기 모델 제안을 사용할 수 없어 기본 패턴만 적용했습니다.", "Model suggestions are unavailable. Pattern matches are ready.")
                    })
                    PagedReviewText(source, t, "rewrite_original") { start, pageText ->
                        var original by remember(source, start) { mutableStateOf(TextFieldValue(pageText)) }
                        OutlinedTextField(original, { original = it }, readOnly = true, maxLines = 8,
                            modifier = Modifier.fillMaxWidth().testTag("rewrite_original"),
                            label = { Text(t("원문 · 길게 눌러 추가 선택", "Original · press and hold to select more")) })
                        val selection = original.selection
                        val chosen = PrivateRewrite.manualTerm(source, start + selection.min, start + selection.max)
                        if (rulesReady && chosen != null) TextButton(modifier = Modifier.testTag("rewrite_add"), onClick = {
                            val index = terms.indexOfFirst { it.sameSelection(chosen) }
                            if (index < 0) terms.add(chosen) else {
                                val existing = terms[index]
                                excluded.remove(existing)
                                // An explicit selection also covers occurrences outside the detected fields.
                                terms[index] = PrivateRewrite.includeManualOccurrences(source, existing)
                            }
                        }) { Text(t("선택한 표현도 가리기", "Redact selected text")) }
                    }
                    val termsPerPage = 16
                    if (terms.size > termsPerPage) PageControls(t, termsPage, (terms.size - 1) / termsPerPage + 1, "rewrite_terms") { termsPage = it }
                    terms.subList(termsPage * termsPerPage, minOf(terms.size, (termsPage + 1) * termsPerPage)).forEach { term ->
                        val checked = term !in excluded
                        Row(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox,
                            onValueChange = { if (it) excluded.remove(term) else excluded.add(term) }),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(checked, onCheckedChange = null)
                            Text(term.text, Modifier.padding(8.dp), maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                    Text(t("복사할 초안", "Draft to copy"), style = MaterialTheme.typography.titleSmall)
                    if (rulesReady) PagedReviewText(draft, t, "rewrite_preview") { _, pageText ->
                        Text(pageText, Modifier.testTag("rewrite_preview"))
                    }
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

@Composable
internal fun PagedReviewText(text: String, t: MiraCopy, tag: String, content: @Composable (Int, String) -> Unit) {
    // Keep both the selectable original and preview bounded even for logs with thousands of short lines.
    val starts = remember(text) {
        buildList<Int> {
            add(0)
            var lineBreaks = 0
            for (index in text.indices) {
                val ch = text[index]
                if (ch == '\n' || (ch == '\r' && text.getOrNull(index + 1) != '\n')) lineBreaks++
                val next = index + 1
                if (next < text.length && (next - last() >= 1800 || lineBreaks >= 32) &&
                    !text[next].isLowSurrogate() && !(ch == '\r' && text[next] == '\n')) {
                    add(next)
                    lineBreaks = 0
                }
            }
        }
    }
    var requested by remember { mutableIntStateOf(0) }
    val page = requested.coerceIn(starts.indices)
    if (starts.size > 1) PageControls(t, page, starts.size, tag) { requested = it }
    content(starts[page], text.substring(starts[page], starts.getOrElse(page + 1) { text.length }))
}

@Composable
private fun PageControls(t: MiraCopy, page: Int, count: Int, tag: String, onPage: (Int) -> Unit) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        TextButton({ onPage(page - 1) }, Modifier.testTag("${tag}_previous"), enabled = page > 0) { Text(t("이전", "Previous")) }
        Text("${page + 1} / $count")
        TextButton({ onPage(page + 1) }, Modifier.testTag("${tag}_next"), enabled = page + 1 < count) { Text(t("다음", "Next")) }
    }
}
