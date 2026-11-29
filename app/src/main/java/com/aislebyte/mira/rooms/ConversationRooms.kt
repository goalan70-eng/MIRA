package com.aislebyte.mira.rooms

import android.app.Application
import android.content.Context
import android.util.AtomicFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.aislebyte.mira.MiraApplication
import com.aislebyte.mira.MiraViewModel
import com.aislebyte.mira.data.KeystoreCipher
import com.aislebyte.mira.avatar.AvatarController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal const val DEFAULT_ROOM = "default"
/** Room ids whose title was copied from a first message; holds no title or message text. */
internal const val AUTO_TITLE_PREFERENCES = "mira-auto-titles"
internal const val MAX_ROOMS = 12
private val roomId = Regex("[a-f0-9]{32}")
internal fun validRoomId(id: String) = id == DEFAULT_ROOM || roomId.matches(id)

internal data class ConversationRoom(val id: String, val title: String? = null)
internal data class ConversationRoomIndex(
    val rooms: List<ConversationRoom> = listOf(ConversationRoom(DEFAULT_ROOM)),
    val activeId: String = DEFAULT_ROOM,
    val pendingDeletion: String? = null,
)
internal data class RoomNavigationState(
    val index: ConversationRoomIndex? = null,
    val working: Boolean = false,
    val failed: Boolean = false,
    val backupDeletionFailed: Boolean = false,
    val historyDestination: HistoryDestination? = null,
)

internal class ConversationRoomIndexStore(context: Context, filename: String = "mira-room-index.bin") {
    private val file = AtomicFile(File(context.noBackupFilesDir, filename))
    private val cipher = KeystoreCipher("mira_room_index_v1")

    fun load(): ConversationRoomIndex {
        val input = try { file.openRead() } catch (failure: java.io.FileNotFoundException) {
            if (file.baseFile.exists()) throw failure
            return ConversationRoomIndex()
        }
        return input.use {
            val size = it.channel.size()
            require(size in 1L..16_384L)
            val bytes = ByteArray(size.toInt())
            java.io.DataInputStream(it).readFully(bytes)
            val json = JSONObject(cipher.decrypt(bytes, "room-index:v1").toString(Charsets.UTF_8))
            val records = json.getJSONArray("rooms")
            require(records.length() in 1..MAX_ROOMS)
            val rooms = List(records.length()) { i ->
                val item = records.getJSONObject(i)
                ConversationRoom(item.getString("id"), item.optString("title").ifBlank { null })
            }
            ConversationRoomIndex(rooms, json.getString("active"), json.optString("deleting").ifEmpty { null }).also(::validate)
        }
    }

    fun save(index: ConversationRoomIndex) {
        validate(index)
        val records = JSONArray()
        index.rooms.forEach { records.put(JSONObject().put("id", it.id).put("title", it.title.orEmpty())) }
        val payload = JSONObject().put("rooms", records).put("active", index.activeId)
            .put("deleting", index.pendingDeletion).toString()
        val encrypted = cipher.encrypt(payload.toByteArray(Charsets.UTF_8), "room-index:v1")
        val output = file.startWrite()
        try {
            output.write(encrypted)
            file.finishWrite(output)
        } catch (failure: Throwable) {
            file.failWrite(output)
            throw failure
        }
        check(load() == index) { "Room index was not committed" }
    }

    fun finishDeletion(index: ConversationRoomIndex, erase: (String) -> Unit): ConversationRoomIndex {
        val id = index.pendingDeletion ?: return index
        erase(id)
        return index.copy(pendingDeletion = null).also(::save)
    }

    private fun validate(index: ConversationRoomIndex) {
        index.pendingDeletion?.let { id ->
            require(roomId.matches(id) && index.rooms.none { it.id == id })
        }
        require(index.rooms.size in 1..MAX_ROOMS)
        require(index.rooms.first().id == DEFAULT_ROOM)
        require(index.rooms.all { validRoomId(it.id) && it.title.orEmpty().length <= 48 })
        require(index.rooms.map { it.id }.toSet().size == index.rooms.size)
        require(index.rooms.any { it.id == index.activeId })
    }
}

internal class ConversationRooms(application: Application) : AndroidViewModel(application) {
    private val app = application as MiraApplication
    val savedHistoryVersion get() = app.savedHistoryVersion
    private val store = ConversationRoomIndexStore(app)
    private val models = mutableMapOf<String, ViewModelStore>()
    private val mutable = MutableStateFlow(RoomNavigationState())
    val state = mutable.asStateFlow()

    private var restoredInactiveRooms = false

    init { reload() }

    fun reload() = modify {
        val index = finishDeletion()
        if (!restoredInactiveRooms) {
            var allCleaned = true
            for (room in index.rooms) {
                if (room.id == index.activeId) continue
                try {
                    app.resumeInactiveRoomBackupCleanup(room.id)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    allCleaned = false
                    // Keep the pending marker so opening the affected room or next reload retries.
                }
            }
            if (allCleaned) restoredInactiveRooms = true
        }
        index
    }

    private suspend fun finishDeletion(index: ConversationRoomIndex? = null) = app.roomBackupMutex.withLock {
        withContext(Dispatchers.IO) { store.finishDeletion(index ?: store.load(), app::deleteRoomStorage) }
    }

    fun model(id: String, avatar: AvatarController): MiraViewModel {
        require(id != DEFAULT_ROOM && validRoomId(id))
        val sessionStore = models.getOrPut(id, ::ViewModelStore)
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                MiraViewModel(app, id, avatar) as T
        }
        return ViewModelProvider(sessionStore, factory)[MiraViewModel::class.java]
    }

    fun select(id: String, current: MiraViewModel) {
        update(current) { index ->
            if (id == index.activeId || index.rooms.none { it.id == id }) return@update index
            index.copy(activeId = id)
        }
    }

    suspend fun searchSavedConversations(query: String): ConversationSearchResults {
        val index = mutable.value.index ?: return ConversationSearchResults(emptyList(), 0)
        if (query.isBlank() || query.trim().length > MAX_HISTORY_QUERY_LENGTH) {
            return ConversationSearchResults(emptyList(), 0)
        }
        val hits = mutableListOf<ConversationSearchHit>()
        var failed = 0
        for ((position, room) in index.rooms.withIndex()) {
            try {
                app.searchSavedRoom(room.id, query).mapTo(hits) { ConversationSearchHit(room, position, it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed++
            }
        }
        return ConversationSearchResults(hits, failed)
    }

    fun openSavedMessage(hit: ConversationSearchHit, current: MiraViewModel) {
        val index = mutable.value.index ?: return
        if (index.rooms.none { it.id == hit.room.id } || mutable.value.working) return
        val destination = HistoryDestination(hit.room.id, hit.message.id)
        if (index.activeId == hit.room.id) {
            mutable.value = mutable.value.copy(historyDestination = destination)
        } else {
            update(current, destination) { it.copy(activeId = hit.room.id) }
        }
    }

    fun consumeSavedMessage(destination: HistoryDestination) {
        if (mutable.value.historyDestination == destination) {
            mutable.value = mutable.value.copy(historyDestination = null)
        }
    }

    fun create(current: MiraViewModel, initialTitle: String? = null) {
        update(current) { index ->
            require(index.rooms.size < MAX_ROOMS)
            val id = UUID.randomUUID().toString().replace("-", "")
            val title = initialTitle?.trim()?.take(48)?.ifBlank { null }
            index.copy(rooms = index.rooms + ConversationRoom(id, title), activeId = id)
        }
    }

    fun rename(id: String, text: String, onSaved: (Boolean) -> Unit = {}) {
        val index = mutable.value.index
        if (index == null || mutable.value.working || index.rooms.none { it.id == id }) {
            onSaved(false)
            return
        }
        modify(onComplete = onSaved) {
            val name = text.trim().take(48).ifBlank { null }
            val updated = index.copy(rooms = index.rooms.map { if (it.id == id) it.copy(title = name) else it })
            if (updated != index) withContext(Dispatchers.IO) { store.save(updated) }
            updated
        }
    }

    fun delete(id: String, current: MiraViewModel? = null) {
        val index = mutable.value.index ?: return
        if (id == DEFAULT_ROOM || index.rooms.none { it.id == id }) return
        val deletingActive = id == index.activeId
        if (deletingActive && current == null) return
        modify {
            val nextActive = if (deletingActive) index.rooms.first { it.id != id }.id else index.activeId
            val pending = index.copy(
                rooms = index.rooms.filterNot { it.id == id },
                activeId = nextActive,
                pendingDeletion = id,
            )
            try {
                // Park the active room before touching its database or key.
                if (deletingActive) current?.parkRoom()
                // Record the confirmed deletion before touching the room's database or key.
                withContext(Dispatchers.IO) { store.save(pending) }
                models.remove(id)?.clear()
                finishDeletion(pending)
            } catch (error: Exception) {
                // Reload the authoritative index on retry, including an interrupted deletion.
                mutable.value = RoomNavigationState(working = true)
                throw error
            }
        }
    }

    private fun update(
        current: MiraViewModel? = null,
        destination: HistoryDestination? = null,
        changer: suspend (ConversationRoomIndex) -> ConversationRoomIndex,
    ) {
        val previous = mutable.value.index ?: return
        modify(destination) {
            val next = changer(previous)
            if (next != previous) withContext(Dispatchers.IO) { store.save(next) }
            if (next.activeId != previous.activeId) current?.parkRoom()
            next
        }
    }

    private fun modify(
        destination: HistoryDestination? = null,
        onComplete: (Boolean) -> Unit = {},
        change: suspend () -> ConversationRoomIndex,
    ) {
        if (mutable.value.working) return
        mutable.value = mutable.value.copy(working = true, failed = false, backupDeletionFailed = false)
        viewModelScope.launch {
            try {
                mutable.value = RoomNavigationState(index = change(), historyDestination = destination)
                onComplete(true)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                mutable.value = mutable.value.copy(
                    working = false, failed = true, backupDeletionFailed = failure is RoomBackupDeletionException,
                )
                onComplete(false)
            }
        }
    }

    override fun onCleared() {
        models.values.forEach { it.clear() }
    }
}
