package com.aislebyte.mira.rooms

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.aislebyte.core.Consent
import com.aislebyte.mira.ui.MiraCopy
import com.aislebyte.mira.ui.MiraIcons
import com.aislebyte.mira.ui.MiraPalette

internal fun roomLabel(room: ConversationRoom, position: Int, t: MiraCopy): String =
    room.title ?: if (room.id == DEFAULT_ROOM) t("기본 대화", "Main conversation")
    else t("대화 " + (position + 1), "Conversation " + (position + 1))

@Composable
internal fun RoomPickerDialog(
    t: MiraCopy,
    state: RoomNavigationState,
    currentConsent: Consent?,
    onSelect: (String) -> Unit,
    onCreate: () -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onSearch: () -> Unit,
    onClose: () -> Unit,
) {
    val index = state.index ?: return
    var renaming by remember { mutableStateOf<ConversationRoom?>(null) }
    var deleting by remember { mutableStateOf<ConversationRoom?>(null) }
    val secure = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)
    Dialog(onDismissRequest = onClose, properties = secure) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MiraPalette.Panel, contentColor = MiraPalette.Text) {
            Column(Modifier.fillMaxWidth().padding(16.dp).testTag("conversation_rooms"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("대화방", "Conversations"), style = MaterialTheme.typography.titleLarge)
                currentConsent?.let { consent ->
                    val storage = if (consent.history) t("대화 저장 켜짐", "Chat saving on") else t("대화 저장 꺼짐", "Chat saving off")
                    val recall = if (consent.history && consent.memory && consent.recall) t("기억 회상 켜짐", "Recall on") else t("기억 회상 꺼짐", "Recall off")
                    Text(t("현재 방", "Current room") + " · " + storage + " · " + recall,
                        modifier = Modifier.testTag("room_privacy_status"), style = MaterialTheme.typography.bodySmall)
                }
                Text(t("새 방은 대화 저장과 회상이 꺼진 상태로 시작해요.",
                    "New rooms start with chat saving and recall off."),
                    modifier = Modifier.testTag("new_room_privacy_defaults"),
                    style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                OutlinedButton(
                    onClick = onSearch,
                    enabled = !state.working,
                    modifier = Modifier.fillMaxWidth().testTag("conversation_search_open"),
                ) {
                    Icon(MiraIcons.Search, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(t("저장된 대화 검색", "Search saved conversations"))
                }
                if (state.failed) Text(t("대화방 변경을 저장하지 못했어요.", "Couldn't save the room change."), color = MaterialTheme.colorScheme.error)
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    itemsIndexed(index.rooms, key = { _, room -> room.id }) { position, room ->
                        val selected = room.id == index.activeId
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { if (selected) onClose() else onSelect(room.id) },
                                enabled = !state.working,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("conversation_room_$position"),
                                contentPadding = PaddingValues(horizontal = 6.dp),
                            ) {
                                if (selected) {
                                    Icon(MiraIcons.Check, t("현재 대화방", "Current room"), Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(roomLabel(room, position, t), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            }
                            var menu by remember { mutableStateOf(false) }
                            Box {
                                IconButton(onClick = { menu = true }, enabled = !state.working,
                                    modifier = Modifier.testTag("conversation_room_actions_$position")) {
                                    Icon(MiraIcons.More, t("대화방 관리", "Manage conversation"))
                                }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text(t("이름 변경", "Rename")) }, onClick = {
                                        menu = false
                                        renaming = room
                                    }, modifier = Modifier.testTag("conversation_rename"))
                                    if (!selected && room.id != DEFAULT_ROOM) {
                                        DropdownMenuItem(text = { Text(t("대화방 삭제", "Delete room")) }, onClick = {
                                            menu = false
                                            deleting = room
                                        }, modifier = Modifier.testTag("conversation_delete"))
                                    }
                                }
                            }
                        }
                    }
                }
                if (index.rooms.size >= MAX_ROOMS) Text(t("대화방은 최대 12개까지 만들 수 있어요.", "You can create up to 12 rooms."),
                    style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onClose) { Text(t("닫기", "Close")) }
                    Button(onClick = onCreate, enabled = !state.working && index.rooms.size < MAX_ROOMS,
                        modifier = Modifier.testTag("conversation_create")) { Text(t("새 대화", "New chat")) }
                }
            }
        }
    }
    renaming?.let { room ->
        var name by remember(room.id) { mutableStateOf(room.title.orEmpty()) }
        AlertDialog(onDismissRequest = { renaming = null }, properties = secure, title = { Text(t("이름 변경", "Rename conversation")) },
            text = { OutlinedTextField(name, { if (it.length <= 48) name = it }, singleLine = true, label = { Text(t("대화방 이름", "Conversation name")) },
                modifier = Modifier.testTag("conversation_name")) },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(t("취소", "Cancel")) } },
            confirmButton = { TextButton(onClick = { onRename(room.id, name); renaming = null },
                modifier = Modifier.testTag("conversation_confirm_rename")) { Text(t("저장", "Save")) } })
    }
    deleting?.let { room ->
        AlertDialog(onDismissRequest = { deleting = null }, properties = secure, title = { Text(t("대화방을 삭제할까요?", "Delete this conversation?")) },
            text = { Text(t("이 방의 대화와 기억이 삭제돼요.", "This will delete the room's chat and memories.")) },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(t("취소", "Cancel")) } },
            confirmButton = { TextButton(onClick = { onDelete(room.id); deleting = null },
                modifier = Modifier.testTag("conversation_confirm_delete")) { Text(t("삭제", "Delete")) } })
    }
}
