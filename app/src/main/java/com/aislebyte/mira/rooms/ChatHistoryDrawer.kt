package com.aislebyte.mira.rooms

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.aislebyte.core.Consent
import com.aislebyte.mira.ui.LocalAppearanceSettings
import com.aislebyte.mira.ui.MiraCopy
import com.aislebyte.mira.ui.MiraIcons
import com.aislebyte.mira.ui.MiraPalette
import com.aislebyte.mira.ui.terminalFontFamily

/** Mode-aware swipe-in drawer: crisp ChatGPT-style sidebar in classic mode, tmux-style session panel in terminal mode. */
@Composable
internal fun ChatHistoryDrawerContent(
    t: MiraCopy,
    state: RoomNavigationState,
    currentConsent: Consent?,
    isOpen: Boolean,
    terminal: Boolean,
    isDark: Boolean = false,
    onSelect: (String) -> Unit,
    onCreate: () -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onClearDefault: () -> Unit = {},
    onSearch: () -> Unit,
    onToggleDarkMode: (() -> Unit)? = null,
    onToggleTerminal: () -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
) {
    val index = state.index ?: return
    var renaming by remember { mutableStateOf<ConversationRoom?>(null) }
    var deleting by remember { mutableStateOf<ConversationRoom?>(null) }
    val secure = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)

    if (terminal) {
        TerminalSessionDrawerSheet(
            t = t,
            state = state,
            index = index,
            currentConsent = currentConsent,
            isOpen = isOpen,
            onSelect = onSelect,
            onCreate = onCreate,
            onRequestRename = { renaming = it },
            onRequestDelete = { deleting = it },
            onRequestClearDefault = { onClose(); onClearDefault() },
            onSearch = onSearch,
            onSwitchToChatbot = onToggleTerminal,
            onOpenSettings = onOpenSettings,
            onClose = onClose,
        )
    } else {
        ClassicChatDrawerSheet(
            t = t,
            state = state,
            index = index,
            currentConsent = currentConsent,
            isOpen = isOpen,
            isDark = isDark,
            onSelect = onSelect,
            onCreate = onCreate,
            onRequestRename = { renaming = it },
            onRequestDelete = { deleting = it },
            onRequestClearDefault = { onClose(); onClearDefault() },
            onSearch = onSearch,
            onToggleDarkMode = onToggleDarkMode,
            onSwitchToTerminal = onToggleTerminal,
            onOpenSettings = onOpenSettings,
            onClose = onClose,
        )
    }

    renaming?.let { room ->
        var name by remember(room.id) { mutableStateOf(room.title.orEmpty()) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            properties = secure,
            title = { Text(t("이름 변경", "Rename conversation")) },
            text = {
                OutlinedTextField(
                    name,
                    { if (it.length <= 48) name = it },
                    singleLine = true,
                    label = { Text(t("대화방 이름", "Conversation name")) },
                    modifier = Modifier.testTag("conversation_name"),
                )
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(t("취소", "Cancel")) } },
            confirmButton = {
                TextButton(
                    onClick = { onRename(room.id, name); renaming = null },
                    modifier = Modifier.testTag("conversation_confirm_rename"),
                ) { Text(t("저장", "Save")) }
            },
        )
    }

    deleting?.let { room ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            properties = secure,
            title = { Text(t("대화방을 삭제할까요?", "Delete this conversation?")) },
            text = { Text(t("이 방의 암호화 백업, 대화, 기억이 삭제돼요.", "This will delete the room's encrypted backups, chat, and memories.")) },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(t("취소", "Cancel")) } },
            confirmButton = {
                TextButton(
                    onClick = {
                        val wasActive = room.id == index.activeId
                        onDelete(room.id)
                        deleting = null
                        if (wasActive) onClose()
                    },
                    modifier = Modifier.testTag("conversation_confirm_delete"),
                ) { Text(t("삭제", "Delete"), color = MiraPalette.Rose) }
            },
        )
    }
}

@Composable
private fun TerminalSessionDrawerSheet(
    t: MiraCopy,
    state: RoomNavigationState,
    index: ConversationRoomIndex,
    currentConsent: Consent?,
    isOpen: Boolean,
    onSelect: (String) -> Unit,
    onCreate: () -> Unit,
    onRequestRename: (ConversationRoom) -> Unit,
    onRequestDelete: (ConversationRoom) -> Unit,
    onRequestClearDefault: () -> Unit,
    onSearch: () -> Unit,
    onSwitchToChatbot: () -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
) {
    val appearance = LocalAppearanceSettings.current
    val bodyFont = terminalFontFamily(appearance)
    val lineColor = MiraPalette.Line
    ModalDrawerSheet(
        modifier = Modifier
            .widthIn(min = 276.dp, max = 312.dp)
            .fillMaxHeight()
            .drawBehind {
                drawLine(lineColor, Offset(size.width, 0f), Offset(size.width, size.height), 1.dp.toPx())
            }
            .then(if (isOpen) Modifier.testTag("conversation_rooms") else Modifier)
            .testTag("terminal_sessions_drawer"),
        drawerContainerColor = MiraPalette.Panel,
        drawerContentColor = MiraPalette.Text,
        drawerShape = RoundedCornerShape(0.dp),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // tmux-style header bar
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "MIRA // SESSIONS",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MiraPalette.Sage,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "[${index.rooms.size}/$MAX_ROOMS]",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MiraPalette.Muted,
                )
            }

            HorizontalDivider(thickness = 1.dp, color = MiraPalette.Line)

            // Quick CLI actions: /search and /new
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onSearch,
                    enabled = !state.working,
                    shape = RoundedCornerShape(2.dp),
                    border = BorderStroke(1.dp, MiraPalette.Line),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MiraPalette.Ink,
                        contentColor = MiraPalette.Text,
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .then(if (isOpen) Modifier.testTag("conversation_search_open") else Modifier),
                ) {
                    Text(
                        t("/search 검색", "/search"),
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = onCreate,
                    enabled = !state.working && index.rooms.size < MAX_ROOMS,
                    shape = RoundedCornerShape(2.dp),
                    border = BorderStroke(1.dp, MiraPalette.Sage.copy(alpha = .75f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MiraPalette.Elevated,
                        contentColor = MiraPalette.Sage,
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .then(if (isOpen) Modifier.testTag("conversation_create") else Modifier),
                ) {
                    Text(
                        t("+ /new", "+ /new"),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }
            }

            if (state.failed) {
                Text(
                    t("! 대화방 변경을 저장하지 못했어요.", "! Couldn't save the room change."),
                    color = MiraPalette.Rose,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = bodyFont),
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            // Session list (tmux choose-tree style)
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(index.rooms, key = { _, room -> room.id }) { position, room ->
                    val selected = room.id == index.activeId
                    val rail = MiraPalette.Sage
                    var menu by remember { mutableStateOf(false) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (selected) MiraPalette.Elevated else Color.Transparent, RoundedCornerShape(2.dp))
                            .then(
                                if (selected) Modifier.drawBehind {
                                    drawLine(rail, Offset(1.dp.toPx(), 4.dp.toPx()), Offset(1.dp.toPx(), size.height - 4.dp.toPx()), 2.dp.toPx())
                                } else Modifier,
                            )
                            .clickable(enabled = !state.working) {
                                if (selected) onClose() else onSelect(room.id)
                            }
                            .then(if (isOpen) Modifier.testTag("conversation_room_$position") else Modifier)
                            .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                            .heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (selected) "[*${position + 1}]" else "[ ${position + 1}]",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            ),
                            color = if (selected) MiraPalette.Sage else MiraPalette.Muted,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                        Text(
                            roomLabel(room, position, t),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = bodyFont,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = MiraPalette.Text,
                            modifier = Modifier.weight(1f),
                        )
                        Box {
                            IconButton(
                                onClick = { menu = true },
                                enabled = !state.working,
                                modifier = Modifier
                                    .size(40.dp)
                                    .then(if (isOpen) Modifier.testTag("conversation_room_actions_$position") else Modifier),
                            ) {
                                Icon(MiraIcons.More, t("대화방 관리", "Manage conversation"), Modifier.size(16.dp), tint = MiraPalette.Muted)
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = MiraPalette.Elevated) {
                                DropdownMenuItem(
                                    text = { Text(t("이름 변경", "Rename"), fontFamily = bodyFont) },
                                    onClick = { menu = false; onRequestRename(room) },
                                    modifier = Modifier.testTag("conversation_rename"),
                                )
                                if (room.id != DEFAULT_ROOM) {
                                    DropdownMenuItem(
                                        text = { Text(t("대화 삭제", "Delete chat"), color = MiraPalette.Rose, fontFamily = bodyFont) },
                                        onClick = { menu = false; onRequestDelete(room) },
                                        modifier = Modifier.testTag("conversation_delete"),
                                    )
                                } else {
                                    DropdownMenuItem(
                                        text = { Text(t("대화 삭제", "Clear chat"), color = MiraPalette.Rose, fontFamily = bodyFont) },
                                        onClick = { menu = false; onRequestClearDefault() },
                                        modifier = Modifier.testTag("conversation_clear_default"),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (index.rooms.size >= MAX_ROOMS) {
                Text(
                    t("대화방은 최대 12개까지 만들 수 있어요.", "You can create up to 12 rooms."),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = bodyFont),
                    color = MiraPalette.Muted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            HorizontalDivider(thickness = 1.dp, color = MiraPalette.Line)

            currentConsent?.let { consent ->
                val storage = if (consent.history) t("대화 저장 켜짐", "Chat saving on") else t("대화 저장 꺼짐", "Chat saving off")
                val recall = if (consent.history && consent.memory && consent.recall) t("기억 회상 켜짐", "Recall on") else t("기억 회상 꺼짐", "Recall off")
                Text(
                    "$storage · $recall",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = bodyFont),
                    color = MiraPalette.Muted,
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .then(if (isOpen) Modifier.testTag("room_privacy_status") else Modifier),
                )
            }
            Text(
                t("새 방은 대화 저장과 회상이 꺼진 상태로 시작해요.", "New rooms start with chat saving and recall off."),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = bodyFont),
                color = MiraPalette.Muted.copy(alpha = .85f),
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .then(if (isOpen) Modifier.testTag("new_room_privacy_defaults") else Modifier),
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MiraPalette.Ink, RoundedCornerShape(2.dp))
                    .clickable(onClick = onSwitchToChatbot)
                    .padding(horizontal = 10.dp, vertical = 9.dp)
                    .testTag("drawer_switch_chatbot"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("$ /chat", color = MiraPalette.Sage, style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold))
                Text(
                    t("일반 챗봇 모드", "Classic chatbot"),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = bodyFont),
                    color = MiraPalette.Text,
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MiraPalette.Ink, RoundedCornerShape(2.dp))
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 10.dp, vertical = 9.dp)
                    .testTag("drawer_open_settings"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("$ /settings", color = MiraPalette.Sage, style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold))
                Text(
                    t("설정", "Settings"),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = bodyFont),
                    color = MiraPalette.Text,
                )
            }
        }
    }
}

@Composable
private fun ClassicChatDrawerSheet(
    t: MiraCopy,
    state: RoomNavigationState,
    index: ConversationRoomIndex,
    currentConsent: Consent?,
    isOpen: Boolean,
    isDark: Boolean,
    onSelect: (String) -> Unit,
    onCreate: () -> Unit,
    onRequestRename: (ConversationRoom) -> Unit,
    onRequestDelete: (ConversationRoom) -> Unit,
    onRequestClearDefault: () -> Unit,
    onSearch: () -> Unit,
    onToggleDarkMode: (() -> Unit)?,
    onSwitchToTerminal: () -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
) {
    ModalDrawerSheet(
        modifier = Modifier
            .widthIn(min = 276.dp, max = 312.dp)
            .fillMaxHeight()
            .then(if (isOpen) Modifier.testTag("conversation_rooms") else Modifier)
            .testTag("chat_drawer"),
        drawerContainerColor = MiraPalette.Ink,
        drawerContentColor = MiraPalette.Text,
        drawerShape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                onClick = { if (!state.working) onSearch() },
                shape = RoundedCornerShape(99.dp),
                color = MiraPalette.Elevated,
                border = BorderStroke(.5.dp, MiraPalette.Line),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .then(if (isOpen) Modifier.testTag("conversation_search_open") else Modifier),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(MiraIcons.Search, null, Modifier.size(18.dp), tint = MiraPalette.Muted)
                    Text(
                        t("대화 검색", "Search chats"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MiraPalette.Muted,
                    )
                }
            }

            Surface(
                onClick = { if (!state.working && index.rooms.size < MAX_ROOMS) onCreate() },
                enabled = !state.working && index.rooms.size < MAX_ROOMS,
                shape = RoundedCornerShape(12.dp),
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 46.dp)
                    .then(if (isOpen) Modifier.testTag("conversation_create") else Modifier),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(MiraIcons.Plus, null, Modifier.size(18.dp), tint = MiraPalette.Text)
                    Text(
                        t("새 채팅", "New chat"),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MiraPalette.Text,
                    )
                }
            }

            HorizontalDivider(thickness = .5.dp, color = MiraPalette.Line)

            Text(
                t("채팅", "Chats"),
                style = MaterialTheme.typography.labelMedium,
                color = MiraPalette.Muted,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
            )

            if (state.failed) {
                Text(
                    t("대화방 변경을 저장하지 못했어요.", "Couldn't save the room change."),
                    color = MiraPalette.Rose,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(index.rooms, key = { _, room -> room.id }) { position, room ->
                    val selected = room.id == index.activeId
                    val rowBg = if (selected) MiraPalette.Elevated else Color.Transparent
                    var menu by remember { mutableStateOf(false) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(rowBg)
                            .clickable(enabled = !state.working) {
                                if (selected) onClose() else onSelect(room.id)
                            }
                            .then(if (isOpen) Modifier.testTag("conversation_room_$position") else Modifier)
                            .padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                            .heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            roomLabel(room, position, t),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = MiraPalette.Text,
                            modifier = Modifier.weight(1f),
                        )
                        Box {
                            IconButton(
                                onClick = { menu = true },
                                enabled = !state.working,
                                modifier = Modifier
                                    .size(40.dp)
                                    .then(if (isOpen) Modifier.testTag("conversation_room_actions_$position") else Modifier),
                            ) {
                                Icon(MiraIcons.More, t("대화방 관리", "Manage conversation"), Modifier.size(16.dp), tint = MiraPalette.Muted)
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = MiraPalette.Panel) {
                                DropdownMenuItem(
                                    text = { Text(t("이름 변경", "Rename")) },
                                    onClick = { menu = false; onRequestRename(room) },
                                    modifier = Modifier.testTag("conversation_rename"),
                                )
                                if (room.id != DEFAULT_ROOM) {
                                    DropdownMenuItem(
                                        text = { Text(t("대화 삭제", "Delete chat"), color = MiraPalette.Rose) },
                                        onClick = { menu = false; onRequestDelete(room) },
                                        modifier = Modifier.testTag("conversation_delete"),
                                    )
                                } else {
                                    DropdownMenuItem(
                                        text = { Text(t("대화 삭제", "Clear chat"), color = MiraPalette.Rose) },
                                        onClick = { menu = false; onRequestClearDefault() },
                                        modifier = Modifier.testTag("conversation_clear_default"),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (index.rooms.size >= MAX_ROOMS) {
                Text(
                    t("대화방은 최대 12개까지 만들 수 있어요.", "You can create up to 12 rooms."),
                    style = MaterialTheme.typography.labelSmall,
                    color = MiraPalette.Muted,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }

            HorizontalDivider(thickness = .5.dp, color = MiraPalette.Line)

            currentConsent?.let { consent ->
                val storage = if (consent.history) t("대화 저장 켜짐", "Chat saving on") else t("대화 저장 꺼짐", "Chat saving off")
                val recall = if (consent.history && consent.memory && consent.recall) t("회상 켜짐", "Recall on") else t("회상 꺼짐", "Recall off")
                Text(
                    "$storage · $recall",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiraPalette.Muted,
                    modifier = Modifier
                        .padding(horizontal = 10.dp)
                        .then(if (isOpen) Modifier.testTag("room_privacy_status") else Modifier),
                )
            }
            Text(
                t("새 방은 대화 저장과 회상이 꺼진 상태로 시작해요.", "New rooms start with chat saving and recall off."),
                style = MaterialTheme.typography.labelSmall,
                color = MiraPalette.Muted.copy(alpha = .85f),
                modifier = Modifier
                    .padding(horizontal = 10.dp)
                    .then(if (isOpen) Modifier.testTag("new_room_privacy_defaults") else Modifier),
            )

            if (onToggleDarkMode != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onToggleDarkMode)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("drawer_toggle_dark_mode"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(MiraIcons.Sliders, null, Modifier.size(18.dp), tint = MiraPalette.Muted)
                    Text(
                        if (isDark) t("라이트 모드로 전환", "Switch to light mode") else t("다크 모드로 전환", "Switch to dark mode"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MiraPalette.Text,
                    )
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onSwitchToTerminal)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("drawer_switch_terminal"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(MiraIcons.Terminal, null, Modifier.size(18.dp), tint = MiraPalette.Muted)
                Text(
                    t("터미널 모드로 전환", "Switch to terminal"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MiraPalette.Text,
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("drawer_open_settings"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(MiraIcons.Settings, null, Modifier.size(18.dp), tint = MiraPalette.Muted)
                Text(
                    t("설정", "Settings"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MiraPalette.Text,
                )
            }
        }
    }
}
