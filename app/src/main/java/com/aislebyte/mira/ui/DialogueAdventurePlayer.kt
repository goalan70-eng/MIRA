package com.aislebyte.mira.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.aislebyte.core.DialogueAdventure

@Composable
internal fun DialogueAdventurePlayer(story: DialogueAdventure, t: MiraCopy, edit: () -> Unit) {
    var path by remember { mutableStateOf(emptyList<Int>()) }
    Text(story.title, style = MaterialTheme.typography.headlineSmall)
    var node = 0
    for (reply in path) {
        val fork = story.forks[node]
        Text("MIRA  ›  " + fork.line)
        Text(t("나  ›  ", "You  ›  ") + fork.replies[reply], color = MaterialTheme.colorScheme.primary)
        node = node * 2 + reply + 1
    }
    if (node < story.forks.size) {
        val fork = story.forks[node]
        Text("MIRA  ›  " + fork.line, Modifier.testTag("adventure_line"))
        val displayedPath = path
        fork.replies.forEachIndexed { i, reply ->
            OutlinedButton({ if (path == displayedPath) path = displayedPath + i },
                Modifier.fillMaxWidth().testTag("adventure_reply_$i")) { Text(reply) }
        }
    } else {
        Text(story.endings[node - story.forks.size], Modifier.testTag("adventure_ending"))
        Button({ path = emptyList() }, Modifier.testTag("adventure_replay")) { Text(t("다른 선택 해보기", "Try another path")) }
    }
    TextButton(edit) { Text(t("다른 게임 만들기", "Create another game")) }
}
