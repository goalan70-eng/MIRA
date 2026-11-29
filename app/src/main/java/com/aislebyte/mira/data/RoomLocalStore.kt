package com.aislebyte.mira.data

import androidx.room.withTransaction
import com.aislebyte.core.*
import com.aislebyte.mira.rooms.ROOM_HISTORY_SEARCH_LIMIT
import com.aislebyte.mira.rooms.SavedMessageHit
import com.aislebyte.mira.rooms.historyExcerpt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class RoomLocalStore(
    private val db: MiraDatabase,
    private val cipher: KeystoreCipher,
    private val initialLanguage: Language = Language.KO,
    private val onHistoryChanged: () -> Unit = {},
) : LocalStore {
    private data class AuthenticatedText<T>(val row: T, val text: String)
    private data class AuthenticatedMessage(val row: MessageEntity, val message: Message)
    private data class Rows(
        val messages: Map<String, AuthenticatedMessage> = emptyMap(),
        val memories: Map<String, AuthenticatedText<MemoryEntity>> = emptyMap(),
    )
    private val mutex = Mutex()
    private var rows = Rows()

    private fun MessageEntity.decryptMemorySourceIds(): List<String> {
        val encrypted = memorySourceCipherText ?: return emptyList()
        val ids = JSONArray(cipher.decrypt(encrypted, "answer-sources:$id"))
        return List(ids.length()) { ids.getString(it) }
    }

    // Hold the lock in the caller's context so prompt cancellation on returning from IO
    // also invalidates the cache. Publish only committed results returned to the caller.
    private suspend fun <T> access(block: suspend () -> T): T = mutex.withLock {
        try { block() } catch (failure: Throwable) {
            rows = Rows()
            throw failure
        }
    }

    override suspend fun load(): StoredData = access {
        val (data, loadedRows) = withContext(Dispatchers.IO) { db.withTransaction {
            val dao = db.dao()
            val settings = dao.settings()?.payload?.let(::JSONObject) ?: return@withTransaction (StoredData(language = initialLanguage) to Rows())
            val consent = Consent(settings.getBoolean("history"), settings.getBoolean("memory"), settings.getBoolean("recall"), settings.getBoolean("horror"), settings.getBoolean("cloudStory"), settings.optBoolean("appUsage", false))
            val owner = settings.getString("ownerId")
            val messages = if (!consent.history) emptyMap() else dao.allMessages().associate {
                val role = Role.valueOf(it.role)
                val provider = it.provider?.let(Provider::valueOf)
                val ids = if (consent.memory && consent.recall && role == Role.MIRA && provider == Provider.ON_DEVICE)
                    it.decryptMemorySourceIds() else emptyList()
                it.id to AuthenticatedMessage(it, Message(it.id, it.turn, role,
                    cipher.decrypt(it.cipherText, "message:${it.id}"), provider, ids))
            }
            val memories = if (!consent.memory || !consent.history) emptyMap() else dao.allMemories(owner).associate {
                it.id to AuthenticatedText(it, cipher.decrypt(it.cipherText, "memory:${it.id}"))
            }
            StoredData(
                ownerId = owner,
                messages = messages.values.map { it.message },
                memories = memories.values.map { (row, text) -> run {
                    val lineage = row.lineageCipherText?.let { JSONArray(cipher.decrypt(it, "memory-lineage:${row.id}")) }
                    val previous = if (lineage == null) setOfNotNull(row.supersedes)
                        else (1 until lineage.length()).mapTo(mutableSetOf()) { lineage.getString(it) }
                    Memory(row.id, row.ownerId, row.sourceMessageId, text, Evidence.valueOf(row.evidence),
                        row.revision, row.supersedes, previous, lineage?.getBoolean(0) ?: (row.supersedes != null))
                } },
                consent = consent,
                revision = Revision(settings.getLong("conversationRevision"), settings.getLong("memoryRevision"), settings.getLong("consentRevision"), settings.getLong("stageRevision"), settings.getLong("generation")),
                stage = Stage.valueOf(settings.getString("stage")),
                language = Language.entries.firstOrNull { it.name == settings.optString("language") } ?: initialLanguage,
                intensity = settings.getInt("intensity").also { require(it in 0..2) }, nextTurn = settings.getLong("nextTurn"), nextEventSequence = settings.getLong("nextEventSequence"),
            ).withActiveMemorySources() to Rows(messages, memories)
        } }
        rows = loadedRows
        data
    }
    // Search the encrypted, committed room snapshot in memory. Never build a plaintext index
    // or load memory-only records. Consent and rows come from the same database transaction.
    internal suspend fun searchHistory(query: String): List<SavedMessageHit> = withContext(Dispatchers.IO) {
        db.withTransaction {
            val dao = db.dao()
            val settings = dao.settings()?.payload?.let(::JSONObject)
            if (settings?.optBoolean("history") != true) return@withTransaction emptyList()
            buildList {
                for (row in dao.allMessages().asReversed()) {
                    ensureActive()
                    val role = when (row.role) {
                        Role.USER.name -> Role.USER
                        Role.MIRA.name -> Role.MIRA
                        else -> continue
                    }
                    val text = cipher.decrypt(row.cipherText, "message:${row.id}")
                    val excerpt = historyExcerpt(text, query) ?: continue
                    add(SavedMessageHit(row.id, role, excerpt))
                    if (size == ROOM_HISTORY_SEARCH_LIMIT) break
                }
            }
        }
    }

    override suspend fun save(data: StoredData): Unit = access {
        val messages = if (data.consent.history) data.withActiveMemorySources().messages else emptyList()
        require(messages.map { it.id }.toSet().size == messages.size) { "Duplicate message IDs" }
        val sources = messages.associateBy { it.id }
        val memories = if (data.consent.history && data.consent.memory) data.memories.filter {
            it.ownerId == data.ownerId && sources[it.sourceMessageId]?.let { source -> source.isMemorySource && source.text == it.text } == true
        } else emptyList()
        require(memories.map { it.id }.toSet().size == memories.size) { "Duplicate memory IDs" }
        val c = data.consent; val r = data.revision
        val settings = JSONObject().put("ownerId", data.ownerId).put("history", c.history).put("memory", c.memory).put("recall", c.recall).put("horror", c.horror).put("cloudStory", c.cloudStory)
            .put("appUsage", c.appUsage)
            .put("conversationRevision", r.conversation).put("memoryRevision", r.memory).put("consentRevision", r.consent).put("stageRevision", r.stage).put("generation", r.generation)
            .put("stage", data.stage.name).put("language", data.language.name).put("intensity", data.intensity).put("nextTurn", data.nextTurn).put("nextEventSequence", data.nextEventSequence)
        val (savedRows, historyChanged) = withContext(Dispatchers.IO) { db.withTransaction {
            val dao = db.dao()
            val currentMessages = dao.allMessages().associateBy { it.id }
            val currentMemories = dao.allMemoryRows().associateBy { it.id }
            val nextMessages = messages.associate { message ->
                val current = currentMessages[message.id]
                val cached = rows.messages[message.id]?.takeIf { it.row == current }?.message
                val text = current?.let {
                    cached?.text ?: cipher.decrypt(it.cipherText, "message:${message.id}")
                }
                val encrypted = if (current != null && text == message.text) current.cipherText
                    else cipher.encrypt(message.text, "message:${message.id}")
                val ids = message.memorySourceIds
                val encryptedIds = when {
                    ids.isEmpty() -> null
                    current?.memorySourceCipherText != null &&
                        (cached?.memorySourceIds ?: current.decryptMemorySourceIds()) == ids -> current.memorySourceCipherText
                    else -> cipher.encrypt(JSONArray(ids).toString(), "answer-sources:${message.id}")
                }
                val row = MessageEntity(message.id, message.turn, message.role.name, encrypted, message.provider?.name, encryptedIds)
                message.id to AuthenticatedMessage(row, message)
            }
            val nextMemories = memories.associate { memory ->
                val current = currentMemories[memory.id]
                val text = current?.let {
                    rows.memories[memory.id]?.takeIf { it.row == current }?.text
                        ?: cipher.decrypt(it.cipherText, "memory:${memory.id}")
                }
                val encrypted = if (current != null && text == memory.text) current.cipherText
                    else cipher.encrypt(memory.text, "memory:${memory.id}")
                val lineage = if (memory.previousIds.isEmpty() && !memory.incompleteLineage) null else {
                    val payload = JSONArray().put(memory.incompleteLineage)
                    memory.previousIds.sorted().forEach { payload.put(it) }
                    val aad = "memory-lineage:${memory.id}"
                    val storedLineage = current?.lineageCipherText
                    if (storedLineage != null && cipher.decrypt(storedLineage, aad) == payload.toString()) storedLineage
                    else cipher.encrypt(payload.toString(), aad)
                }
                val row = MemoryEntity(memory.id, memory.ownerId, memory.sourceMessageId, encrypted, memory.evidence.name,
                    memory.revision, memory.supersedes, lineage)
                memory.id to AuthenticatedText(row, memory.text)
            }
            // Discarded rows need no decryption, so explicit erasure works even after
            // corruption/key failure. Bound parameters for older SQLite versions.
            (currentMemories.keys - nextMemories.keys).toList().chunked(400).forEach { dao.deleteMemories(it) }
            (currentMessages.keys - nextMessages.keys).toList().chunked(400).forEach { dao.deleteMessages(it) }
            val changedMessages = nextMessages.values.map { it.row }.filter { currentMessages[it.id] != it }
            val changedMemories = nextMemories.values.map { it.row }.filter { currentMemories[it.id] != it }
            if (changedMessages.isNotEmpty()) dao.upsertMessages(changedMessages)
            if (changedMemories.isNotEmpty()) dao.upsertMemories(changedMemories)
            val payload = settings.toString()
            if (dao.settings()?.payload != payload) dao.setSettings(SettingsEntity(payload = payload))
            Rows(nextMessages, nextMemories) to (changedMessages.isNotEmpty() || currentMessages.size != nextMessages.size)
        } }
        rows = savedRows
        if (historyChanged) onHistoryChanged()
    }
}
