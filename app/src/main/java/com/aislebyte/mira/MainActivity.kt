package com.aislebyte.mira

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aislebyte.core.Language
import com.aislebyte.mira.rooms.ConversationRooms
import com.aislebyte.mira.rooms.DEFAULT_ROOM
import com.aislebyte.mira.sharing.SharedMediaInbox
import com.aislebyte.mira.ui.MiraScreen

class MainActivity : ComponentActivity() {
    private val sharedMedia by viewModels<SharedMediaInbox>()

    override fun attachBaseContext(newBase: android.content.Context) {
        val context = if (BuildConfig.COMPETITION_ENGLISH) {
            val config = android.content.res.Configuration(newBase.resources.configuration)
            config.setLocale(java.util.Locale.ENGLISH)
            newBase.createConfigurationContext(config)
        } else newBase
        super.attachBaseContext(context)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.action == Intent.ACTION_SEND) {
            if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
                sharedMedia.receive(this, intent)
            }
            setIntent(Intent(this, MainActivity::class.java))
        }
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            val rooms: ConversationRooms = viewModel()
            val navigation by rooms.state.collectAsStateWithLifecycle()
            val index = navigation.index
            if (index == null) {
                val ko = ((application as MiraApplication).applicationLanguage() ?: preferredMiraLanguage(resources.configuration.locales)) == Language.KO
                MaterialTheme {
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                            if (navigation.failed) {
                                Text(when {
                                    navigation.backupDeletionFailed && ko -> "암호화 백업을 모두 삭제하지 못했어요. 대화방 삭제를 완료하려면 다시 시도해 주세요."
                                    navigation.backupDeletionFailed -> "Couldn't remove all encrypted backups. Retry to finish deleting the conversation."
                                    ko -> "대화방을 열지 못했어요."
                                    else -> "Couldn't open conversations."
                                }, modifier = Modifier.testTag("conversation_storage_error"))
                                Button(onClick = rooms::reload, modifier = Modifier.testTag("conversation_storage_retry")) {
                                    Text(if (ko) "다시 시도" else "Try again")
                                }
                            } else CircularProgressIndicator()
                        }
                    }
                }
            } else key(index.activeId) {
                val primary: MiraViewModel = viewModel()
                val vm = if (index.activeId == DEFAULT_ROOM) primary else rooms.model(index.activeId, primary.avatarController)
                MiraScreen(vm, rooms, navigation, sharedMedia) { vm.cancel(); finish() }
            }
        }
    }

    override fun onStop() {
        sharedMedia.offer?.takeIf { it.text != null }?.let(sharedMedia::dismiss)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Android keeps the original launch intent. Consume the new share without replacing it.
        sharedMedia.receive(this, intent)
    }
}
