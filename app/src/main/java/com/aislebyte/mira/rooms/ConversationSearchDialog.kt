package com.aislebyte.mira.rooms

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.aislebyte.core.Role
import com.aislebyte.mira.ui.MiraCopy
import com.aislebyte.mira.ui.MiraPalette
import kotlinx.coroutines.delay

@Composable
internal fun ConversationSearchDialog(
    t: MiraCopy,
    rooms: ConversationRooms,
    index: ConversationRoomIndex,
    consentRevision: Long,
    initialQuery: String = "",
    onSelect: (ConversationSearchHit) -> Unit,
    onClose: () -> Unit,
) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onClose() }
    var query by remember(initialQuery) { mutableStateOf(initialQuery.take(MAX_HISTORY_QUERY_LENGTH)) }
    val term = query.trim()
    val version by rooms.savedHistoryVersion.collectAsState()
    var result by remember(term, index, consentRevision, version) { mutableStateOf<ConversationSearchResults?>(null) }
    LaunchedEffect(term, index, consentRevision, version) {
        if (term.isNotEmpty()) {
            delay(250)
            result = rooms.searchSavedConversations(term)
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(t("저장된 대화 검색", "Search saved conversations")) },
        text = {
            Column(Modifier.testTag("conversation_search"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { if (it.length <= MAX_HISTORY_QUERY_LENGTH) query = it },
                    modifier = Modifier.fillMaxWidth().testTag("conversation_search_query"),
                    label = { Text(t("단어나 문구", "Word or phrase")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                )
                val found = result
                when {
                    term.isEmpty() -> Text(t("이 기기에 저장된 대화방에서 찾습니다.", "Search conversations saved on this device."))
                    found == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    else -> {
                        if (found.failedRooms > 0) {
                            Text(t("일부 대화방을 검색할 수 없어요.", "Some conversations could not be searched."),
                                style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                        }
                        if (found.hits.isEmpty()) {
                            Text(t("일치하는 메시지가 없어요.", "No matching messages."),
                                modifier = Modifier.testTag("conversation_search_empty"))
                        } else {
                            Text(t("방마다 최근 일치 메시지를 최대 20개 표시해요.", "Shows up to 20 recent matches per conversation."),
                                color = MiraPalette.Muted, style = MaterialTheme.typography.bodySmall)
                            LazyColumn(Modifier.heightIn(max = 310.dp).testTag("conversation_search_results")) {
                                items(found.hits, key = { it.room.id + ":" + it.message.id }) { hit ->
                                    Column(
                                        Modifier.fillMaxWidth().clickable { onSelect(hit) }.padding(vertical = 10.dp)
                                            .testTag("conversation_search_hit"),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        val speaker = if (hit.message.role == Role.USER) t("나", "You") else "MIRA"
                                        Text(roomLabel(hit.room, hit.position, t) + " · " + speaker,
                                            color = MiraPalette.Muted, style = MaterialTheme.typography.labelMedium)
                                        Text(hit.message.excerpt, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(t("닫기", "Close")) } },
    )
}
