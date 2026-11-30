package com.aislebyte.mira.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.aislebyte.mira.rooms.MemoryCorrection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Private edits live only in composition; acknowledge persistence before dismissing. */
@Composable
internal fun MemoryCorrectionDialog(initialText: String, ko: Boolean, storageReady: Boolean,
    retryStorage: () -> Unit, save: suspend (String, Boolean) -> MemoryCorrection, close: () -> Unit) {
    val t = MiraCopy(ko)
    var text by remember { mutableStateOf(initialText) }
    var saving by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<MemoryCorrection?>(null) }
    // Stays set once required, so the next save is an explicit consent to erase those backups.
    var eraseLegacy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = close, title = { Text(t("기억을 바로잡을까요?", "Edit this memory?")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(text, { if (it.length <= 1000) { text = it; failure = null } }, enabled = !saving,
                label = { Text(t("새 사용자 진술", "Updated memory")) }, minLines = 2, maxLines = 4, shape = MaterialTheme.shapes.large,
                modifier = Modifier.testTag("memory_correction_input"))
            if (failure != null || !storageReady) Text(
                if (storageReady && failure == MemoryCorrection.BACKUP_FAILED) t("백업을 정리하지 못해 저장하지 않았어요. 입력은 유지했어요.",
                    "Couldn't save because backup cleanup failed. Your edits haven't been lost.")
                else t("저장하지 못했어요. 입력은 유지했어요. 저장소 상태와 기억 저장 허용을 확인해 주세요.",
                    "Couldn't save. Your edits are still here. Check storage status and make sure memory saving is enabled."),
                color = MiraPalette.Rose, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("memory_correction_error"))
            if (eraseLegacy) Text(t("예전 백업에는 수정 전 기억이 남아 있을 수 있어요. 저장하면 이 방의 백업을 모두 지워요. 백업에만 있는 대화도 지워져요.",
                "Older backups may still contain earlier versions of this memory. Saving deletes all backups for this chat, including messages saved only in those backups."),
                color = MiraPalette.Rose, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("memory_correction_legacy"))
            if (!storageReady) TextButton(onClick = retryStorage, modifier = Modifier.testTag("memory_correction_reopen")) {
                Text(t("저장소 다시 열기", "Reopen storage"))
            }
        }
    }, confirmButton = {
        TextButton(enabled = !saving && storageReady && text.isNotBlank(), modifier = Modifier.testTag("memory_correction_save"), onClick = {
            if (!saving) {
                saving = true; failure = null
                scope.launch {
                    try {
                        when (val result = save(text, eraseLegacy)) {
                            MemoryCorrection.SAVED -> close()
                            MemoryCorrection.NEEDS_LEGACY_ERASE -> eraseLegacy = true
                            else -> failure = result
                        }
                    }
                    catch (c: CancellationException) { throw c }
                    catch (_: Exception) { failure = MemoryCorrection.NOT_SAVED }
                    finally { saving = false }
                }
            }
        }) {
            Text(when {
                saving -> t("저장 중…", "Saving…")
                eraseLegacy -> t("백업 삭제 후 저장", "Delete backups and save")
                else -> t("저장", "Save")
            })
        }
    }, dismissButton = { TextButton(onClick = close, modifier = Modifier.testTag("memory_correction_cancel")) { Text(t("취소", "Cancel")) } })
}
