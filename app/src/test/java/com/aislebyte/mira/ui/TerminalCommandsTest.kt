package com.aislebyte.mira.ui

import com.aislebyte.core.Memory
import com.aislebyte.core.Message
import com.aislebyte.core.Provider
import com.aislebyte.core.Role
import com.aislebyte.mira.appearance.EditorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalCommandsTest {

    @Test fun parsesSlashCommandsAndAliasesWithArguments() {
        assertEquals(TerminalCommand.Help(null), parseTerminalCommand("/help"))
        assertEquals(TerminalCommand.Help("theme"), parseTerminalCommand("/help theme"))
        assertEquals(TerminalCommand.Help(null), parseTerminalCommand("/?"))
        assertEquals(TerminalCommand.Status, parseTerminalCommand("/status"))
        assertEquals(TerminalCommand.Status, parseTerminalCommand("whoami"))
        assertEquals(TerminalCommand.Rooms(openDialog = false), parseTerminalCommand("/ls"))
        assertEquals(TerminalCommand.Rooms(openDialog = false), parseTerminalCommand("ls"))
        assertEquals(TerminalCommand.Rooms(openDialog = true), parseTerminalCommand("/rooms open"))
        assertEquals(TerminalCommand.NewRoom("작업 메모"), parseTerminalCommand("/new 작업 메모"))
        assertEquals(TerminalCommand.SwitchRoom("2"), parseTerminalCommand("/switch 2"))
        assertEquals(TerminalCommand.SwitchRoom("메모"), parseTerminalCommand("/cd 메모"))
        assertEquals(TerminalCommand.RenameRoom("프로젝트"), parseTerminalCommand("/rename 프로젝트"))
        assertEquals(TerminalCommand.Search("영수증"), parseTerminalCommand("/search 영수증"))
        assertEquals(TerminalCommand.Clear(clearChat = false), parseTerminalCommand("/clear"))
        assertEquals(TerminalCommand.Clear(clearChat = false), parseTerminalCommand("cls"))
        assertEquals(TerminalCommand.Clear(clearChat = true), parseTerminalCommand("/clear chat"))
        assertEquals(TerminalCommand.Document, parseTerminalCommand("/doc"))
        assertEquals(TerminalCommand.RedactPhoto, parseTerminalCommand("/redact"))
        assertEquals(TerminalCommand.ShareFilter, parseTerminalCommand("/filter"))
        assertEquals(TerminalCommand.DuplicatePhotos, parseTerminalCommand("/photos"))
        assertEquals(TerminalCommand.PersonPhotos, parseTerminalCommand("/people"))
        assertEquals(TerminalCommand.Captures("영수증"), parseTerminalCommand("/captures 영수증"))
        assertEquals(TerminalCommand.PhotoQuiz("10"), parseTerminalCommand("/quiz 10"))
        assertEquals(TerminalCommand.MiniGame("우주 탐험"), parseTerminalCommand("/game 우주 탐험"))
        assertEquals(TerminalCommand.Relay, parseTerminalCommand("/relay"))
        assertEquals(TerminalCommand.Voice, parseTerminalCommand("/voice"))
        assertEquals(TerminalCommand.SwitchToChatbot, parseTerminalCommand("/chat"))
        assertEquals(TerminalCommand.Mode("glitch"), parseTerminalCommand("/mode glitch"))
        assertEquals(TerminalCommand.Theme("green"), parseTerminalCommand("/theme green"))
        assertEquals(TerminalCommand.SetLanguage("en"), parseTerminalCommand("/lang en"))
        assertEquals(TerminalCommand.MemoryListOrOpen(listOnly = false), parseTerminalCommand("/memory"))
        assertEquals(TerminalCommand.MemoryListOrOpen(listOnly = true), parseTerminalCommand("/memory list"))
        assertEquals(TerminalCommand.MemoryListOrOpen(listOnly = true), parseTerminalCommand("/memories"))
        assertEquals(TerminalCommand.Summary, parseTerminalCommand("/summary"))
        assertEquals(TerminalCommand.Summary, parseTerminalCommand("/tldr"))
        assertEquals(TerminalCommand.Export(TerminalExportAction.CREATE), parseTerminalCommand("/export"))
        assertEquals(TerminalCommand.Export(TerminalExportAction.LIST), parseTerminalCommand("/export list"))
        assertEquals(TerminalCommand.Export(TerminalExportAction.VIEW, 2), parseTerminalCommand("/export view 2"))
        assertEquals(TerminalCommand.Export(TerminalExportAction.VIEW, 1), parseTerminalCommand("/export show"))
        assertEquals(TerminalCommand.Export(TerminalExportAction.CLEAR), parseTerminalCommand("/export clear"))
        assertEquals(TerminalCommand.OpenSettings(SettingsPage.DIAGNOSTICS), parseTerminalCommand("/doctor"))
        assertEquals(TerminalCommand.OpenSettings(SettingsPage.HOME), parseTerminalCommand("/settings"))
        assertEquals(TerminalCommand.Recover, parseTerminalCommand("/recover"))
        assertEquals(TerminalCommand.Exit, parseTerminalCommand("/exit"))
    }

    @Test fun leavesOrdinaryChatMessagesUntouchedAndFlagsUnknownSlashCommands() {
        assertNull(parseTerminalCommand("오늘 날씨 어때?"))
        assertNull(parseTerminalCommand("help"))
        assertNull(parseTerminalCommand("help me write a note"))
        assertNull(parseTerminalCommand("clear the table"))
        assertEquals(TerminalCommand.Unknown("/foobar"), parseTerminalCommand("/foobar"))
    }

    @Test fun suggestsCommandsByPrefixAndAlias() {
        assertTrue(suggestTerminalCommands("hello").isEmpty())
        assertTrue(suggestTerminalCommands("/new my chat").isEmpty())
        val allTop = suggestTerminalCommands("/")
        assertEquals(6, allTop.size)
        val photoSuggestions = suggestTerminalCommands("/ph")
        assertTrue(photoSuggestions.any { it.name == "photos" })
        val aliasSuggestions = suggestTerminalCommands("/doc")
        assertTrue(aliasSuggestions.any { it.name == "doc" })
        assertTrue(aliasSuggestions.any { it.name == "diag" })
    }

    @Test fun parsesTerminalThemesAndFormatsHelp() {
        assertEquals(true to null, parseTerminalThemeArg("default"))
        assertEquals(true to EditorTheme.TERMINAL_GREEN, parseTerminalThemeArg("green"))
        assertEquals(true to EditorTheme.HIGH_CONTRAST, parseTerminalThemeArg("contrast"))
        assertEquals(false to null, parseTerminalThemeArg("nonexistent"))

        val koHelp = formatTerminalHelp(ko = true)
        assertTrue(koHelp.any { it.contains("/help") })
        assertTrue(koHelp.any { it.contains("/chat") })
        val topicHelp = formatTerminalHelp(ko = false, topic = "/ls")
        assertTrue(topicHelp.first().contains("/rooms"))
    }

    @Test fun formatsOnDeviceSummaryLocalDigestAndMemoriesClearly() {
        val ko = MiraCopy(true)
        val aiLines = formatOnDeviceSummary("- 핵심 1\n- 핵심 2", ko)
        assertTrue(aiLines.first().contains("ONLY_ON_DEVICE"))
        assertEquals(3, aiLines.size)

        val messages = listOf(
            Message("m1", 1, Role.USER, "오늘 회의를 정리해줘"),
            Message("m2", 2, Role.MIRA, "핵심 안건을 정리했어요.", Provider.ON_DEVICE),
            Message("src1", 3, Role.MEMORY_SOURCE, "비밀 원본 소스"),
        )
        val memories = listOf(Memory("mem1", "local", "m1", "금요일 오전 발표 예정"))
        val digest = formatLocalConversationDigest(messages, memories, ko)
        assertTrue(digest.first().contains("AI 추론 아님"))
        assertFalse(digest.any { it.contains("비밀 원본 소스") })
        assertTrue(digest.any { it.contains("오늘 회의를 정리해줘") })

        val memLines = formatTerminalMemories(memories, ko)
        assertTrue(memLines.any { it.contains("금요일 오전 발표 예정") })
    }
}
