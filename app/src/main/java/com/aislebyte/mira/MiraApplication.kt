package com.aislebyte.mira

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.LocaleList
import android.os.SystemClock
import com.aislebyte.mira.shortcut.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.aislebyte.core.ConsentScope
import com.aislebyte.mira.rooms.RoomEncryptedBackupStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import androidx.core.content.edit
import androidx.room.Room
import com.aislebyte.core.ChatSession
import com.aislebyte.core.Language
import com.aislebyte.mira.ai.*
import com.aislebyte.mira.data.*
import com.aislebyte.mira.appearance.AppearanceStore
import com.google.firebase.FirebaseApp
import com.aislebyte.mira.avatar.*
import java.io.File
import com.aislebyte.mira.usage.*
import com.aislebyte.mira.horror.AndroidHorrorNotices
import com.aislebyte.mira.rooms.DEFAULT_ROOM
import com.aislebyte.mira.rooms.SavedMessageHit
import com.aislebyte.mira.rooms.validRoomId
import com.aislebyte.core.LocalStore

class MiraApplication : Application() {
    var firebaseReady = false
        private set
    private val historyChanges = MutableStateFlow(0L)
    internal val savedHistoryVersion = historyChanges.asStateFlow()
    internal val roomBackupMutex = Mutex()
    internal val backupCleanup by lazy { getSharedPreferences("mira-backup-cleanup", MODE_PRIVATE) }
    internal val roomBackups by lazy { RoomEncryptedBackupStore(this) }
    private val databases = mutableMapOf<String, MiraDatabase>()
    private fun databaseName(room: String): String {
        require(validRoomId(room))
        return if (room == DEFAULT_ROOM) "mira-private.db" else "mira-room-$room.db"
    }
    private fun database(room: String) = synchronized(databases) {
        databases.getOrPut(room) {
            Room.databaseBuilder(this, MiraDatabase::class.java, databaseName(room))
                .addMigrations(MiraDatabase.MIGRATION_1_2, MiraDatabase.MIGRATION_2_3).build()
        }
    }
    internal fun deleteRoomStorage(room: String) {
        require(room != DEFAULT_ROOM)
        val name = databaseName(room)
        roomBackups.clearBackups(room)
        synchronized(databases) {
            databases.remove(room)?.close()
            if (getDatabasePath(name).exists()) check(deleteDatabase(name))
        }
        roomCipher(room).deleteKey()
        deleteSharedPreferences("mira-usage-$room")
        getSharedPreferences(com.aislebyte.mira.rooms.AUTO_TITLE_PREFERENCES, MODE_PRIVATE).edit { remove(room) }
        if (backupCleanup.contains(room)) check(backupCleanup.edit().remove(room).commit())
    }
    internal suspend fun resumeInactiveRoomBackupCleanup(room: String) = roomBackupMutex.withLock {
        val pending = backupCleanup.getString(room, null) ?: return@withLock
        val scope = ConsentScope.valueOf(pending)
        val session = newSession(room)
        session.initialize()
        session.updateConsent(scope, false) // No-op if the room did not load.
        // The session reports storage failures as state; throw so the room list retries later.
        check(session.state.value.loaded) { "Pending backup cleanup could not store the withdrawal" }
        withContext(Dispatchers.IO) {
            if (scope == ConsentScope.HISTORY) roomBackups.clearBackups(room)
            else roomBackups.forgetMemories(room)
            check(backupCleanup.edit().remove(room).commit())
        }
    }
    private val languagePreferences by lazy { getSharedPreferences("mira-language", MODE_PRIVATE) }
    internal fun applicationLanguage() = if (BuildConfig.COMPETITION_ENGLISH) Language.EN else Language.entries.firstOrNull {
        it.name == languagePreferences.getString("language", null)
    }
    internal fun rememberApplicationLanguage(language: Language) {
        languagePreferences.edit().putString("language", language.name).apply()
    }
    val localEngine by lazy { FirebasePrivateDialogueEngine { firebaseReady } }
    internal val photoQuizRuleDirector by lazy {
        com.aislebyte.mira.ai.FirebasePhotoQuizRuleDirector(
            { BuildConfig.GAME_CLOUD_ENABLED && firebaseReady && hasCloudConnection() }, BuildConfig.CLOUD_MODEL)
    }
    internal val cloudGameDesigner by lazy {
        FirebaseGameDesigner({ BuildConfig.GAME_CLOUD_ENABLED && firebaseReady && hasCloudConnection() }, BuildConfig.CLOUD_MODEL)
    }
    internal val captureLibrary by lazy { com.aislebyte.mira.ui.CaptureLibrary(this) }
    val appearanceStore by lazy { AppearanceStore(this) }
    val avatarOnboardingStore by lazy { PreferencesAvatarOnboardingStore(this) }
    private val avatarStore by lazy { FileAvatarAssetStore(File(noBackupFilesDir, "avatar")) }
    val shortcutScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val homeShortcut by lazy { HomeShortcutController(
        AndroidHomeShortcutPort(this, avatar = { avatarStore.load() }, sourceRevision = { avatarStore.revision }), shortcutScope, SystemClock::elapsedRealtime) }
    val usageReader by lazy { AndroidAiUsageReader(this) }
    internal val cloudSpacing by lazy { com.aislebyte.mira.horror.cloudSceneSpacing(this) }
    val horrorNotices by lazy { AndroidHorrorNotices(this) }
    private val usageCheckpoints by lazy { PreferencesUsageCheckpointStore(this) }
    fun newUsageMonitor(room: String = DEFAULT_ROOM, authorized: () -> Boolean): UsageMonitor {
        require(validRoomId(room))
        val checkpoints = if (room == DEFAULT_ROOM) usageCheckpoints else PreferencesUsageCheckpointStore(this, "mira-usage-$room")
        return UsageMonitor(usageReader, checkpoints, System::currentTimeMillis, authorized)
    }
    internal fun hasCloudConnection(): Boolean {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    internal val directedPortraits by lazy {
        DirectedPortraitRunner(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) {
            // Requested by a tap in the foreground. If Android refuses the service, the request still
            // runs for as long as the process is allowed to.
            try { startForegroundService(android.content.Intent(this, DirectedPortraitService::class.java)) }
            catch (_: RuntimeException) { }
        }
    }

    fun newAvatarController(): AvatarController {
        val available = { firebaseReady && BuildConfig.AVATAR_CLOUD_ENABLED }
        val images = FirebaseAvatarGenerator(available, BuildConfig.AVATAR_CLOUD_MODEL, ::hasCloudConnection)
        return AvatarController(images, avatarStore, available, onboarding = avatarOnboardingStore,
            expressionGenerator = LocalAvatarExpressionGenerator(), expressionStore = avatarStore,
            portraitDirector = if (BuildConfig.CLOUD_ENABLED && BuildConfig.AVATAR_CLOUD_ENABLED)
                FirebaseHorrorPortraitDirector(available, BuildConfig.CLOUD_MODEL, images, ::hasCloudConnection) else null)
    }
    override fun onCreate() {
        super.onCreate()
        if (android.os.Process.isIsolated()) return
        firebaseReady = try {
            if (FirebaseApp.initializeApp(this) == null) false else { AppCheckInstaller.install(); true }
        } catch (_: Exception) { false }
        shortcutScope.launch { homeShortcut.refresh() }
    }
    private fun roomCipher(room: String) =
        if (room == DEFAULT_ROOM) KeystoreCipher() else KeystoreCipher("mira_fields_room_$room")

    internal suspend fun searchSavedRoom(room: String, query: String): List<SavedMessageHit> =
        withContext(Dispatchers.IO) {
            if (getDatabasePath(databaseName(room)).exists()) {
                RoomLocalStore(database(room), roomCipher(room)).searchHistory(query)
            } else emptyList()
        }

    fun newSession(room: String = DEFAULT_ROOM): ChatSession {
        val initialLanguage = applicationLanguage() ?: preferredMiraLanguage(resources.configuration.locales)
        val persisted = RoomLocalStore(database(room), roomCipher(room), initialLanguage) { historyChanges.update { it + 1 } }
        val store = object : LocalStore by persisted {
            override suspend fun load() = persisted.load().let { data ->
                applicationLanguage()?.let { data.copy(language = it) } ?: data
            }
        }
        return ChatSession(
            store, DemoAwareDialogueEngine(localEngine),
            FirebaseAbstractStoryPlanner({ firebaseReady && BuildConfig.CLOUD_ENABLED && hasCloudConnection() }, BuildConfig.CLOUD_MODEL),
            cloudBuildEnabled = BuildConfig.CLOUD_ENABLED,
            initialLanguage = initialLanguage,
            cloudSpacing = cloudSpacing,
            usageAccessCheck = { usageReader.hasAccess() },
        )
    }
}

internal fun preferredMiraLanguage(locales: LocaleList): Language {
    for (index in 0 until locales.size()) {
        when (locales[index]?.language) {
            "ko" -> return Language.KO
            "en" -> return Language.EN
        }
    }
    return Language.EN
}
