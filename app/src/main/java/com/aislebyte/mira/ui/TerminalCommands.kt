package com.aislebyte.mira.ui

import com.aislebyte.core.Availability
import com.aislebyte.core.ChatState
import com.aislebyte.core.Language
import com.aislebyte.core.Memory
import com.aislebyte.core.Message
import com.aislebyte.core.Role
import com.aislebyte.mira.appearance.AppearanceSettings
import com.aislebyte.mira.appearance.EditorTheme
import com.aislebyte.mira.rooms.ConversationRoomIndex
import com.aislebyte.mira.rooms.DecryptedRoomBackup
import com.aislebyte.mira.rooms.EncryptedBackupInfo
import com.aislebyte.mira.rooms.roomLabel
import java.util.Locale

internal enum class TerminalCommandCategory { SESSION, TOOLS, DISPLAY }

internal data class TerminalCommandSpec(
    val name: String,
    val aliases: List<String> = emptyList(),
    val argsKo: String = "",
    val argsEn: String = "",
    val summaryKo: String,
    val summaryEn: String,
    val category: TerminalCommandCategory,
    val bareAlias: Boolean = false,
) {
    val slash: String get() = "/$name"
    fun usage(ko: Boolean): String {
        val args = if (ko) argsKo else argsEn
        return if (args.isEmpty()) slash else "$slash $args"
    }
    fun summary(ko: Boolean): String = if (ko) summaryKo else summaryEn
}

internal enum class TerminalExportAction { CREATE, LIST, VIEW, CLEAR }

internal sealed interface TerminalCommand {
    data class Help(val topic: String? = null) : TerminalCommand
    data object Status : TerminalCommand
    data object Summary : TerminalCommand
    data class Export(val action: TerminalExportAction = TerminalExportAction.CREATE, val index: Int = 1) : TerminalCommand
    data class MemoryListOrOpen(val listOnly: Boolean = false) : TerminalCommand
    data class Clear(val clearChat: Boolean = false) : TerminalCommand
    data class Rooms(val openDialog: Boolean = false) : TerminalCommand
    data class NewRoom(val title: String? = null) : TerminalCommand
    data class SwitchRoom(val target: String) : TerminalCommand
    data class RenameRoom(val title: String) : TerminalCommand
    data class Search(val query: String = "") : TerminalCommand
    data object Document : TerminalCommand
    data object RedactPhoto : TerminalCommand
    data object ShareFilter : TerminalCommand
    data object DuplicatePhotos : TerminalCommand
    data object PersonPhotos : TerminalCommand
    data class Captures(val query: String = "") : TerminalCommand
    data class PhotoQuiz(val count: String = "5") : TerminalCommand
    data class MiniGame(val theme: String = "") : TerminalCommand
    data object Relay : TerminalCommand
    data object Voice : TerminalCommand
    data object SwitchToChatbot : TerminalCommand
    data class Mode(val arg: String? = null) : TerminalCommand
    data class Theme(val arg: String? = null) : TerminalCommand
    data class SetLanguage(val arg: String? = null) : TerminalCommand
    data class OpenSettings(val page: SettingsPage) : TerminalCommand
    data object Recover : TerminalCommand
    data object Exit : TerminalCommand
    data class Unknown(val rawCommand: String) : TerminalCommand
}

internal data class TerminalOutputEntry(
    val id: Long,
    val command: String,
    val lines: List<String>,
    val isError: Boolean = false,
)

internal val terminalCommandSpecs: List<TerminalCommandSpec> = listOf(
    TerminalCommandSpec(
        name = "help",
        aliases = listOf("?", "man"),
        argsKo = "[명령어]",
        argsEn = "[command]",
        summaryKo = "사용 가능한 터미널 명령어 보기",
        summaryEn = "List available terminal commands",
        category = TerminalCommandCategory.SESSION,
    ),
    TerminalCommandSpec(
        name = "status",
        aliases = listOf("whoami", "info"),
        summaryKo = "현재 세션·AI·저장 상태 출력",
        summaryEn = "Show session, AI, and storage status",
        category = TerminalCommandCategory.SESSION,
        bareAlias = true,
    ),
    TerminalCommandSpec(
        name = "rooms",
        aliases = listOf("ls", "chats"),
        argsKo = "[open]",
        argsEn = "[open]",
        summaryKo = "대화방 목록 출력 또는 대화방 창 열기",
        summaryEn = "List chats or open the chat list",
        category = TerminalCommandCategory.SESSION,
        bareAlias = true,
    ),
    TerminalCommandSpec(
        name = "new",
        aliases = listOf("create"),
        argsKo = "[이름]",
        argsEn = "[title]",
        summaryKo = "새 대화방 만들기",
        summaryEn = "Create a new chat",
        category = TerminalCommandCategory.SESSION,
    ),
    TerminalCommandSpec(
        name = "switch",
        aliases = listOf("cd", "room"),
        argsKo = "<번호|이름>",
        argsEn = "<number|name>",
        summaryKo = "다른 대화방으로 이동",
        summaryEn = "Switch to another chat",
        category = TerminalCommandCategory.SESSION,
    ),
    TerminalCommandSpec(
        name = "rename",
        aliases = listOf("mv"),
        argsKo = "<새 이름>",
        argsEn = "<new title>",
        summaryKo = "현재 대화방 이름 변경",
        summaryEn = "Rename this chat",
        category = TerminalCommandCategory.SESSION,
    ),
    TerminalCommandSpec(
        name = "search",
        aliases = listOf("grep", "find"),
        argsKo = "[검색어]",
        argsEn = "[query]",
        summaryKo = "저장된 대화 검색 열기",
        summaryEn = "Search saved chats",
        category = TerminalCommandCategory.SESSION,
    ),
    TerminalCommandSpec(
        name = "summary",
        aliases = listOf("sum", "tldr"),
        summaryKo = "현재 방 대화 온디바이스 요약",
        summaryEn = "Summarize this chat on-device",
        category = TerminalCommandCategory.SESSION,
    ),
    TerminalCommandSpec(
        name = "export",
        aliases = listOf("backup"),
        argsKo = "[list|view|clear]",
        argsEn = "[list|view|clear]",
        summaryKo = "현재 방 암호화 백업 생성·조회·정리",
        summaryEn = "Create, view, or clear encrypted backup",
        category = TerminalCommandCategory.SESSION,
    ),
    TerminalCommandSpec(
        name = "clear",
        aliases = listOf("cls"),
        argsKo = "[chat]",
        argsEn = "[chat]",
        summaryKo = "명령 출력 지우기 (chat: 대화 삭제 확인)",
        summaryEn = "Clear command output (chat: confirm delete)",
        category = TerminalCommandCategory.SESSION,
        bareAlias = true,
    ),
    TerminalCommandSpec(
        name = "doc",
        aliases = listOf("document", "pdf"),
        summaryKo = "보안 문서 검토 열기",
        summaryEn = "Open secure document review",
        category = TerminalCommandCategory.TOOLS,
    ),
    TerminalCommandSpec(
        name = "redact",
        aliases = listOf("mask", "blur"),
        summaryKo = "사진 개인정보 가리기 열기",
        summaryEn = "Open photo privacy redaction",
        category = TerminalCommandCategory.TOOLS,
    ),
    TerminalCommandSpec(
        name = "filter",
        aliases = listOf("log"),
        summaryKo = "텍스트·로그 민감정보 가리기 열기",
        summaryEn = "Open private text/log redaction",
        category = TerminalCommandCategory.TOOLS,
    ),
    TerminalCommandSpec(
        name = "photos",
        aliases = listOf("dup", "duplicates"),
        summaryKo = "중복 사진 정리 열기",
        summaryEn = "Open duplicate photo cleanup",
        category = TerminalCommandCategory.TOOLS,
    ),
    TerminalCommandSpec(
        name = "people",
        aliases = listOf("cleanup"),
        summaryKo = "함께 찍은 사진 정리 열기",
        summaryEn = "Clean up photos of a person",
        category = TerminalCommandCategory.TOOLS,
    ),
    TerminalCommandSpec(
        name = "captures",
        aliases = listOf("gallery", "shots"),
        argsKo = "[검색어]",
        argsEn = "[query]",
        summaryKo = "사진·캡처 보관함 열기",
        summaryEn = "Open saved photos & screenshots",
        category = TerminalCommandCategory.TOOLS,
    ),
    TerminalCommandSpec(
        name = "quiz",
        argsKo = "[개수]",
        argsEn = "[count]",
        summaryKo = "사진 추억 퀴즈 시작",
        summaryEn = "Start photo memory quiz",
        category = TerminalCommandCategory.TOOLS,
    ),
    TerminalCommandSpec(
        name = "game",
        argsKo = "[주제]",
        argsEn = "[theme]",
        summaryKo = "미니게임 만들기 열기",
        summaryEn = "Open mini-game creator",
        category = TerminalCommandCategory.TOOLS,
    ),
    TerminalCommandSpec(
        name = "relay",
        aliases = listOf("crosscheck"),
        summaryKo = "AI 답변 교차 검토 열기",
        summaryEn = "Cross-check AI answers",
        category = TerminalCommandCategory.TOOLS,
    ),
    TerminalCommandSpec(
        name = "voice",
        aliases = listOf("mic", "tts"),
        summaryKo = "음성 대화 열기",
        summaryEn = "Open voice chat",
        category = TerminalCommandCategory.TOOLS,
    ),
    TerminalCommandSpec(
        name = "chat",
        aliases = listOf("ui", "gui"),
        summaryKo = "일반 챗봇 화면으로 전환",
        summaryEn = "Switch to classic chat view",
        category = TerminalCommandCategory.DISPLAY,
    ),
    TerminalCommandSpec(
        name = "mode",
        argsKo = "[normal|glitch|ai|demo]",
        argsEn = "[normal|glitch|ai|demo]",
        summaryKo = "대화 모드 또는 기기 AI·데모 전환",
        summaryEn = "Switch chat mode or on-device AI/demo",
        category = TerminalCommandCategory.DISPLAY,
    ),
    TerminalCommandSpec(
        name = "theme",
        argsKo = "[default|dark|light|midnight|green|contrast]",
        argsEn = "[default|dark|light|midnight|green|contrast]",
        summaryKo = "터미널 테마 변경 또는 목록 보기",
        summaryEn = "Change terminal theme or list themes",
        category = TerminalCommandCategory.DISPLAY,
    ),
    TerminalCommandSpec(
        name = "lang",
        aliases = listOf("language"),
        argsKo = "[ko|en]",
        argsEn = "[ko|en]",
        summaryKo = "대화 언어 변경 (한국어 / English)",
        summaryEn = "Change chat language (ko / en)",
        category = TerminalCommandCategory.DISPLAY,
    ),
    TerminalCommandSpec(
        name = "memory",
        aliases = listOf("mem", "memories"),
        argsKo = "[list]",
        argsEn = "[list]",
        summaryKo = "저장된 기억 관리 열기 또는 목록 출력",
        summaryEn = "Open memory manager or list memories",
        category = TerminalCommandCategory.DISPLAY,
    ),
    TerminalCommandSpec(
        name = "briefing",
        aliases = listOf("notify"),
        summaryKo = "집중 알림 브리핑 열기",
        summaryEn = "Open focus notification briefing",
        category = TerminalCommandCategory.DISPLAY,
    ),
    TerminalCommandSpec(
        name = "usage",
        summaryKo = "다른 AI 앱 사용 확인 설정 열기",
        summaryEn = "Open AI app usage settings",
        category = TerminalCommandCategory.DISPLAY,
    ),
    TerminalCommandSpec(
        name = "privacy",
        summaryKo = "대화 저장·개인정보 설정 열기",
        summaryEn = "Open privacy and data controls",
        category = TerminalCommandCategory.DISPLAY,
    ),
    TerminalCommandSpec(
        name = "appearance",
        summaryKo = "채팅 외형 설정 열기",
        summaryEn = "Open chat appearance settings",
        category = TerminalCommandCategory.DISPLAY,
    ),
    TerminalCommandSpec(
        name = "avatar",
        summaryKo = "MIRA 외형 설정 열기",
        summaryEn = "Open MIRA avatar settings",
        category = TerminalCommandCategory.DISPLAY,
    ),
    TerminalCommandSpec(
        name = "diag",
        aliases = listOf("doctor", "diagnostics"),
        summaryKo = "기기 AI·음성 진단 열기",
        summaryEn = "Open AI & voice diagnostics",
        category = TerminalCommandCategory.DISPLAY,
    ),
    TerminalCommandSpec(
        name = "settings",
        aliases = listOf("config"),
        summaryKo = "설정 화면 열기",
        summaryEn = "Open settings home",
        category = TerminalCommandCategory.DISPLAY,
    ),
    TerminalCommandSpec(
        name = "recover",
        summaryKo = "진행 중인 연출 즉시 복구",
        summaryEn = "Stop active visual effects immediately",
        category = TerminalCommandCategory.DISPLAY,
    ),
    TerminalCommandSpec(
        name = "exit",
        aliases = listOf("quit"),
        summaryKo = "MIRA 종료",
        summaryEn = "Exit MIRA",
        category = TerminalCommandCategory.SESSION,
    ),
)

private val bareShellCommands = setOf("ls", "clear", "cls", "whoami")

internal fun parseTerminalCommand(raw: String): TerminalCommand? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val hasSlash = trimmed.startsWith("/")
    val body = if (hasSlash) trimmed.drop(1) else trimmed
    if (body.isEmpty()) return if (hasSlash) TerminalCommand.Help() else null
    val firstSpace = body.indexOfFirst { it.isWhitespace() }
    val token = (if (firstSpace < 0) body else body.substring(0, firstSpace)).lowercase(Locale.ROOT)
    val arg = if (firstSpace < 0) "" else body.substring(firstSpace + 1).trim()

    if (!hasSlash) {
        // Only recognize unambiguous single-word shell idioms without a leading slash so normal chat is never hijacked.
        if (token !in bareShellCommands || arg.isNotEmpty()) return null
    }

    return when (token) {
        "help", "?", "man" -> TerminalCommand.Help(arg.ifBlank { null })
        "status", "whoami", "info" -> TerminalCommand.Status
        "summary", "sum", "tldr" -> TerminalCommand.Summary
        "export", "backup" -> {
            val parts = arg.split(Regex("\\s+")).filter(String::isNotBlank)
            val sub = parts.firstOrNull()?.lowercase(Locale.ROOT)
            when (sub) {
                null, "create", "new", "save", "생성", "저장" -> TerminalCommand.Export(TerminalExportAction.CREATE)
                "list", "ls", "목록" -> TerminalCommand.Export(TerminalExportAction.LIST)
                "view", "show", "read", "보기" -> TerminalCommand.Export(
                    TerminalExportAction.VIEW,
                    parts.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                )
                "clear", "clean", "prune", "삭제" -> TerminalCommand.Export(TerminalExportAction.CLEAR)
                else -> TerminalCommand.Unknown("/export $sub")
            }
        }
        "clear", "cls" -> TerminalCommand.Clear(
            clearChat = arg.lowercase(Locale.ROOT) in setOf("chat", "all", "room", "대화"),
        )
        "rooms", "ls", "chats" -> TerminalCommand.Rooms(
            openDialog = arg.lowercase(Locale.ROOT) in setOf("open", "ui", "dialog", "열기"),
        )
        "new", "create" -> TerminalCommand.NewRoom(arg.ifBlank { null })
        "switch", "cd", "room" -> if (arg.isBlank()) TerminalCommand.Rooms(openDialog = false) else TerminalCommand.SwitchRoom(arg)
        "rename", "mv" -> TerminalCommand.RenameRoom(arg)
        "search", "grep", "find" -> TerminalCommand.Search(arg)
        "doc", "document", "pdf" -> TerminalCommand.Document
        "redact", "mask", "blur" -> TerminalCommand.RedactPhoto
        "filter", "log" -> TerminalCommand.ShareFilter
        "photos", "dup", "duplicates" -> TerminalCommand.DuplicatePhotos
        "people", "cleanup" -> TerminalCommand.PersonPhotos
        "captures", "gallery", "shots" -> TerminalCommand.Captures(arg)
        "quiz" -> TerminalCommand.PhotoQuiz(arg.filter(Char::isDigit).ifBlank { "5" })
        "game" -> TerminalCommand.MiniGame(arg)
        "relay", "crosscheck" -> TerminalCommand.Relay
        "voice", "mic", "tts" -> TerminalCommand.Voice
        "chat", "ui", "gui" -> TerminalCommand.SwitchToChatbot
        "mode" -> TerminalCommand.Mode(arg.ifBlank { null })
        "theme" -> TerminalCommand.Theme(arg.ifBlank { null })
        "lang", "language" -> TerminalCommand.SetLanguage(arg.ifBlank { null })
        "memory", "mem", "memories" -> TerminalCommand.MemoryListOrOpen(
            listOnly = arg.lowercase(Locale.ROOT) in setOf("list", "ls", "목록") || token == "memories" && arg.isBlank(),
        )
        "briefing", "notify" -> TerminalCommand.OpenSettings(SettingsPage.BRIEFING)
        "usage" -> TerminalCommand.OpenSettings(SettingsPage.USAGE)
        "privacy" -> TerminalCommand.OpenSettings(SettingsPage.PRIVACY)
        "avatar" -> TerminalCommand.OpenSettings(SettingsPage.AVATAR)
        "appearance" -> TerminalCommand.OpenSettings(SettingsPage.APPEARANCE)
        "diag", "doctor", "diagnostics" -> TerminalCommand.OpenSettings(SettingsPage.DIAGNOSTICS)
        "settings", "config" -> TerminalCommand.OpenSettings(SettingsPage.HOME)
        "recover" -> TerminalCommand.Recover
        "exit", "quit" -> TerminalCommand.Exit
        else -> TerminalCommand.Unknown("/$token")
    }
}

internal fun suggestTerminalCommands(input: String, limit: Int = 6): List<TerminalCommandSpec> {
    val trimmed = input.trimStart()
    if (!trimmed.startsWith("/")) return emptyList()
    val body = trimmed.drop(1)
    if (body.any { it.isWhitespace() }) return emptyList()
    val prefix = body.lowercase(Locale.ROOT)
    if (prefix.isEmpty()) return terminalCommandSpecs.take(limit)
    val direct = terminalCommandSpecs.filter { it.name.startsWith(prefix) }
    val alias = terminalCommandSpecs.filter { spec ->
        spec !in direct && spec.aliases.any { it.startsWith(prefix) }
    }
    return (direct + alias).take(limit)
}

internal fun parseTerminalThemeArg(raw: String): Pair<Boolean, EditorTheme?> {
    return when (raw.trim().lowercase(Locale.ROOT)) {
        "default", "reset", "none", "기본" -> true to null
        "dark", "dark_modern", "vscode" -> true to EditorTheme.DARK_MODERN
        "light", "light_modern" -> true to EditorTheme.LIGHT_MODERN
        "midnight", "purple" -> true to EditorTheme.MIDNIGHT
        "green", "terminal", "terminal_green" -> true to EditorTheme.TERMINAL_GREEN
        "contrast", "high", "high_contrast" -> true to EditorTheme.HIGH_CONTRAST
        else -> false to null
    }
}

internal fun formatTerminalHelp(ko: Boolean, topic: String? = null): List<String> {
    val cleanTopic = topic?.trim()?.removePrefix("/")?.lowercase(Locale.ROOT)?.ifBlank { null }
    if (cleanTopic != null) {
        val spec = terminalCommandSpecs.firstOrNull {
            it.name == cleanTopic || cleanTopic in it.aliases
        }
        if (spec != null) {
            val aliasText = if (spec.aliases.isEmpty()) "" else
                (if (ko) "별칭: " else "Aliases: ") + spec.aliases.joinToString(", ") { "/$it" }
            return buildList {
                add("${spec.usage(ko)}  —  ${spec.summary(ko)}")
                if (aliasText.isNotEmpty()) add(aliasText)
            }
        }
        return listOf(
            if (ko) "알 수 없는 도움말 항목: /$cleanTopic (전체 목록: /help)"
            else "Unknown help topic: /$cleanTopic (type /help for all commands)",
        )
    }
    val sections = listOf(
        TerminalCommandCategory.SESSION to (if (ko) "[세션 · 대화방]" else "[Session & Chats]"),
        TerminalCommandCategory.TOOLS to (if (ko) "[도구 · 기능]" else "[Tools & Features]"),
        TerminalCommandCategory.DISPLAY to (if (ko) "[화면 · 설정]" else "[Display & Settings]"),
    )
    return buildList {
        sections.forEachIndexed { idx, (category, heading) ->
            if (idx > 0) add("")
            add(heading)
            terminalCommandSpecs.filter { it.category == category }.forEach { spec ->
                add("  ${spec.usage(ko).padEnd(20)} ${spec.summary(ko)}")
            }
        }
        add("")
        add(if (ko) "팁: / 를 입력하면 명령어 자동완성 바가 나타납니다." else "Tip: Type / to show the command autocomplete bar.")
    }
}

internal fun formatTerminalStatus(
    state: ChatState,
    availability: Availability,
    appearance: AppearanceSettings,
    roomIndex: ConversationRoomIndex,
    t: MiraCopy,
): List<String> {
    val pos = roomIndex.rooms.indexOfFirst { it.id == roomIndex.activeId }.coerceAtLeast(0)
    val activeRoom = roomIndex.rooms[pos]
    val roomName = roomLabel(activeRoom, pos, t)
    val aiStatus = if (state.demo) {
        t("스크립트 데모 (실제 AI 추론 아님)", "Scripted demo (no AI inference)")
    } else when (availability) {
        Availability.AVAILABLE -> t("기기 AI 사용 가능 (ONLY_ON_DEVICE)", "On-device AI ready (local only)")
        Availability.DOWNLOADING -> t("기기 AI 준비 중", "Preparing on-device AI")
        Availability.DOWNLOADABLE -> t("기기 AI 다운로드 필요", "On-device AI ready to download")
        Availability.UNAVAILABLE -> t("기기 AI 미지원", "On-device AI unavailable")
        Availability.NOT_CONFIGURED -> t("기기 AI 설정 필요", "On-device AI not configured")
        Availability.FAILED -> t("기기 AI 확인 실패", "On-device AI check failed")
    }
    val themeName = appearance.editorTheme?.name?.lowercase(Locale.ROOT) ?: "default"
    val consent = state.data.consent
    val on = t("켜짐", "on")
    val off = t("꺼짐", "off")
    return listOf(
        "${t("대화방", "chat")}     : [${pos + 1}/${roomIndex.rooms.size}] $roomName",
        "${t("엔진", "engine")}   : $aiStatus",
        "${t("대화모드", "mode")}     : ${t.modeTitle(state.data.chatMode)}",
        "${t("저장/기억", "storage")}  : ${t("대화", "history")}=${if (consent.history) on else off}, ${t("기억", "memory")}=${if (consent.memory) on else off}, ${t("회상", "recall")}=${if (consent.recall) on else off} (${state.data.memories.size})",
        "${t("언어/테마", "locale")}   : ${if (state.data.language == Language.KO) "ko" else "en"} · theme=$themeName",
    )
}

internal fun formatTerminalRooms(roomIndex: ConversationRoomIndex, t: MiraCopy): List<String> {
    return buildList {
        roomIndex.rooms.forEachIndexed { idx, room ->
            val marker = if (room.id == roomIndex.activeId) "*" else " "
            add("[$marker${idx + 1}] ${roomLabel(room, idx, t)}")
        }
        add(t("이동: /switch <번호|이름> · 새 대화: /new [이름] · 창 열기: /rooms open",
            "Switch: /switch <number|name> · New: /new [title] · Drawer: /rooms open"))
    }
}

internal fun formatOnDeviceSummary(summaryText: String, t: MiraCopy): List<String> = buildList {
    add(t("[기기 AI 요약 · ONLY_ON_DEVICE]", "[On-device AI summary]"))
    summaryText.lines().map(String::trim).filter(String::isNotEmpty).forEach(::add)
}

internal fun formatLocalConversationDigest(
    messages: List<Message>,
    memories: List<Memory>,
    t: MiraCopy,
): List<String> {
    val visible = messages.filterNot { it.role == Role.MEMORY_SOURCE }
    if (visible.isEmpty()) {
        return listOf(t("요약할 대화가 아직 없어요.", "No messages to summarize yet."))
    }
    val userMessages = visible.filter { it.role == Role.USER }
    val miraMessages = visible.filter { it.role == Role.MIRA }
    return buildList {
        add(t("[로컬 구조 요약 · AI 추론 아님]", "[Basic local summary · no AI inference]"))
        add(
            t(
                "메시지: 총 ${visible.size}건 (나 ${userMessages.size} · MIRA ${miraMessages.size}) · 저장된 기억 ${memories.size}건",
                "Messages: ${visible.size} total (You ${userMessages.size} · MIRA ${miraMessages.size}) · Memories: ${memories.size}",
            ),
        )
        userMessages.takeLast(3).forEachIndexed { idx, msg ->
            val snippet = msg.text.replace('\n', ' ').trim().take(72)
            add("  ${idx + 1}. $snippet")
        }
        add(t("기기 AI가 준비되면 /summary 가 온디바이스 요약을 생성해요.", "When on-device AI is ready, /summary runs on-device summarization."))
    }
}

internal fun formatTerminalMemories(memories: List<Memory>, t: MiraCopy): List<String> {
    if (memories.isEmpty()) {
        return listOf(
            t("저장된 기억이 없어요. (관리 창: /memory)", "No saved memories yet. (Open manager: /memory)"),
        )
    }
    return buildList {
        add(t("[저장된 기억 · ${memories.size}건]", "[Saved memories · ${memories.size}]"))
        memories.forEachIndexed { idx, mem ->
            add("  [${idx + 1}] ${mem.text.replace('\n', ' ').trim()}")
        }
        add(t("수정·삭제: /memory", "Edit or delete: /memory"))
    }
}

internal fun formatBackupList(backups: List<EncryptedBackupInfo>, t: MiraCopy): List<String> {
    if (backups.isEmpty()) {
        return listOf(
            t("이 방의 암호화 로컬 백업이 없어요. /export 로 생성할 수 있어요.", "No encrypted local backups for this chat. Run /export to create one."),
        )
    }
    return buildList {
        add(t("[암호화 로컬 백업 · ${backups.size}건 · Android Keystore AES-GCM]", "[Encrypted local backups · ${backups.size} · Android Keystore AES-GCM]"))
        backups.forEachIndexed { idx, info ->
            add("  [${idx + 1}] ${info.fileName} (${info.sizeBytes} B)")
        }
        add(t("조회: /export view [번호] · 새 백업: /export · 정리: /export clear", "View: /export view [n] · New: /export · Clean up: /export clear"))
    }
}

internal fun formatDecryptedBackup(backup: DecryptedRoomBackup, t: MiraCopy): List<String> = buildList {
    add(t("[암호화 백업 복호화 보기 · ${backup.fileName}]", "[Decrypted local backup · ${backup.fileName}]"))
    val title = backup.roomTitle.ifBlank {
        if (backup.roomId == com.aislebyte.mira.rooms.DEFAULT_ROOM) t("기본 대화", "Main chat") else t("제목 없는 대화방", "Untitled chat")
    }
    add("${t("대화방", "chat")}     : $title (${t("메시지 ${backup.messages.size}건 · 기억 ${backup.memories.size}건", "${if (backup.messages.size == 1) "1 message" else "${backup.messages.size} messages"} · ${if (backup.memories.size == 1) "1 memory" else "${backup.memories.size} memories"}")})")
    if (backup.messages.isEmpty()) {
        add(t("저장된 메시지가 없어요.", "No messages stored in this backup."))
    } else {
        backup.messages.takeLast(6).forEach { msg ->
            val who = if (msg.role == Role.USER.name) t("나", "You") else "MIRA"
            add("  $who: ${msg.text.replace('\n', ' ').trim().take(76)}")
        }
        if (backup.messages.size > 6) {
            val earlier = backup.messages.size - 6
            add(t("  … 외 ${earlier}건의 이전 메시지", "  … and $earlier earlier ${if (earlier == 1) "message" else "messages"}"))
        }
    }
    if (backup.memories.isNotEmpty()) {
        add(t("기억:", "Memories:"))
        backup.memories.take(4).forEachIndexed { idx, mem ->
            add("  [${idx + 1}] ${mem.text.replace('\n', ' ').trim().take(72)}")
        }
    }
}
