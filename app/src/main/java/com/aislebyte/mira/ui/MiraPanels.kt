package com.aislebyte.mira.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.ImeAction
import java.text.Normalizer
import java.util.Locale
import com.aislebyte.core.*
import com.aislebyte.mira.MiraViewModel

@Composable
internal fun PanelHeader(title: String, closeTag: String, t: MiraCopy, close: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).size(32.dp, 3.dp).background(MiraPalette.Line, CircleShape))
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = close, modifier = Modifier.size(48.dp).testTag(closeTag)) { Icon(MiraIcons.Close, t("닫기", "Close"), Modifier.size(22.dp)) }
        }
        HorizontalDivider(color = MiraPalette.Line.copy(alpha = .5f))
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun MemorySettingsContent(state: ChatState, vm: MiraViewModel, focusedMemoryId: String? = null) {
    val t = MiraCopy(state.data.language == Language.KO)
    var editing by remember { mutableStateOf<Memory?>(null) }
    var query by remember { mutableStateOf("") } // Private search text never enters saved-state Bundles.
    val keyboard = LocalSoftwareKeyboardController.current
    val visibleMemories = remember(state.data.memories, query, focusedMemoryId) {
        fun normalized(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        val term = normalized(query).trim()
        val matches = if (term.isEmpty()) state.data.memories else state.data.memories.filter { normalized(it.text).contains(term) }
        if (focusedMemoryId == null) matches else matches.sortedByDescending { it.id == focusedMemoryId }
    }
    Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
        if (state.data.memories.isNotEmpty()) {
            OutlinedTextField(query, { if (it.length <= 200) query = it }, singleLine = true,
                label = { Text(t("단어나 문구로 기억 찾기", "Find a word or phrase")) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }, modifier = Modifier.testTag("memory_search_clear")) { Icon(MiraIcons.Close, t("검색 지우기", "Clear search")) } },
                shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).testTag("memory_search"))
            Text(
                if (query.isBlank()) {
                    t("${state.data.memories.size}개 기억", if (state.data.memories.size == 1) "1 memory" else "${state.data.memories.size} memories")
                } else {
                    t("${visibleMemories.size}개 결과 · 전체 ${state.data.memories.size}개",
                        "${if (visibleMemories.size == 1) "1 result" else "${visibleMemories.size} results"} · ${state.data.memories.size} total")
                },
                Modifier.padding(horizontal = 24.dp, vertical = 10.dp).testTag("memory_search_count"), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(t("기억할 내용은 직접 고르고, 고치거나 지울 수 있어요.", "Pick what MIRA remembers. You can edit or delete it."), style = MaterialTheme.typography.bodyMedium, color = MiraPalette.Muted)
            if (state.data.memories.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(vertical = 44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(MiraIcons.Bookmark, null, Modifier.size(38.dp), tint = MiraPalette.Sage)
                    Spacer(Modifier.height(18.dp)); Text(t("아직 남겨 둔 기억이 없어요", "A fresh page, for now"), style = MaterialTheme.typography.titleMedium)
                    Text(when {
                        !state.data.consent.history -> t("설정 > 데이터 제어에서 대화 저장을 먼저 켜 주세요.", "Enable chat saving in Settings > Data controls first.")
                        !state.data.consent.memory -> t("설정 > 데이터 제어에서 기억 저장을 켜고 내 발언을 직접 선택해 주세요.", "Enable memory saving in Settings > Data controls, then pick a message to save.")
                        else -> t("대화에서 기억하고 싶은 내 발언을 선택해 주세요.", "Choose a message you want to remember in chat.")
                    }, style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted, modifier = Modifier.padding(top = 8.dp))
                }
            }
            if (state.data.memories.isNotEmpty() && visibleMemories.isEmpty()) Text(t("일치하는 기억이 없어요. 검색어를 바꾸거나 지워 주세요.", "No matching memories. Change or clear your search."), modifier = Modifier.testTag("memory_search_empty"), color = MiraPalette.Muted)
            visibleMemories.forEach { memory ->
                val focused = memory.id == focusedMemoryId
                Surface(shape = RoundedCornerShape(16.dp), color = MiraPalette.Card,
                    border = BorderStroke(if (focused) 1.5.dp else .5.dp, if (focused) MiraPalette.Sage else MiraPalette.Line)) {
                    Column(Modifier.padding(18.dp)) {
                        Text(if (focused) t("답변에 제공된 기억", "Memory used for this reply")
                            else t("내가 직접 남긴 발언", "Something you said"),
                            style = MaterialTheme.typography.labelMedium, color = MiraPalette.Sage)
                        Spacer(Modifier.height(10.dp)); Text(memory.text, modifier = Modifier.testTag("memory_${memory.id}"), style = MaterialTheme.typography.bodyLarge)
                        val source = state.data.messages.find { it.id == memory.sourceMessageId }
                        Text(if (source != null) t("원문 출처가 연결되어 있어요 · 사용자 진술", "Linked to original message · from you") else t("원문 출처를 확인할 수 없어요", "Original source unavailable"), style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted, modifier = Modifier.padding(top = 10.dp))
                        Row {
                            TextButton(onClick = { editing = memory }, modifier = Modifier.testTag("correct_memory_${memory.id}")) { Text(t("수정", "Edit")) }
                            TextButton(onClick = { vm.deleteMemory(memory.id) }, modifier = Modifier.testTag("forget_memory_${memory.id}"), colors = ButtonDefaults.textButtonColors(contentColor = MiraPalette.Rose)) { Text(t("잊어버리기", "Forget")) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    editing?.let { memory -> key(memory.id) {
        MemoryCorrectionDialog(memory.text, t.ko, state.loaded, vm::retryOpen,
            { text, eraseLegacy -> vm.correctMemory(memory.id, text, eraseLegacy) }, { editing = null })
    } }
}

