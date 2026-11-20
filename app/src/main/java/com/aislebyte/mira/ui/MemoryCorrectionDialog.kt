package com.aislebyte.mira.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Private edits live only in composition; acknowledge persistence before dismissing. */
@Composable
internal fun MemoryCorrectionDialog(initialText: String, ko: Boolean, storageReady: Boolean,
    retryStorage: () -> Unit, save: suspend (String) -> Boolean, close: () -> Unit) {
    val t = MiraCopy(ko)
    var text by remember { mutableStateOf(initialText) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = close, title = { Text(t("기억을 바로잡을까요?", "Correct this memory?")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(text, { if (it.length <= 1000) { text = it; failed = false } }, enabled = !saving,
                label = { Text(t("새 사용자 진술", "New user statement")) }, minLines = 2, maxLines = 4, shape = MaterialTheme.shapes.large,
                modifier = Modifier.testTag("memory_correction_input"))
            if (failed || !storageReady) Text(t("저장하지 못했어요. 입력은 유지했어요. 저장소 상태와 기억 저장 허용을 확인해 주세요.",
                "Not saved. Your edit is preserved. Check storage and memory permission."), color = MiraPalette.Rose,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("memory_correction_error"))
            if (!storageReady) TextButton(onClick = retryStorage, modifier = Modifier.testTag("memory_correction_reopen")) {
                Text(t("저장소 다시 열기", "Reopen storage"))
            }
        }
    }, confirmButton = {
        TextButton(enabled = !saving && storageReady && text.isNotBlank(), modifier = Modifier.testTag("memory_correction_save"), onClick = {
            if (!saving) {
                saving = true; failed = false
                scope.launch {
                    try { if (save(text)) close() else failed = true }
                    catch (c: CancellationException) { throw c }
                    catch (_: Exception) { failed = true }
                    finally { saving = false }
                }
            }
        }) { Text(if (saving) t("저장 중…", "Saving…") else t("저장", "Save")) }
    }, dismissButton = { TextButton(onClick = close, modifier = Modifier.testTag("memory_correction_cancel")) { Text(t("취소", "Cancel")) } })
}
