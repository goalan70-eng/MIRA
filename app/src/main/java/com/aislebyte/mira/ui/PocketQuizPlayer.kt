package com.aislebyte.mira.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.aislebyte.core.PocketQuiz

@Composable
internal fun PocketQuizPlayer(quiz: PocketQuiz, t: MiraCopy, edit: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    var selection by remember { mutableStateOf<Int?>(null) }
    var score by remember { mutableIntStateOf(0) }
    Text(quiz.title, style = MaterialTheme.typography.headlineSmall)
    val question = quiz.questions.getOrNull(index)
    if (question == null) {
        Text(t("최종 점수", "Final score") + "  $score / ${quiz.questions.size}", Modifier.testTag("trivia_score"))
        Button({ index = 0; selection = null; score = 0 }, Modifier.testTag("trivia_replay")) {
            Text(t("다시 풀기", "Play again"))
        }
    } else {
        Text("MIRA  ·  ${index + 1} / ${quiz.questions.size}", style = MaterialTheme.typography.labelLarge)
        Text(question.prompt, Modifier.testTag("trivia_question"))
        question.choices.forEachIndexed { i, choice ->
            OutlinedButton({
                if (selection == null) {
                    selection = i
                    if (i == question.answer) score++
                }
            }, enabled = selection == null, modifier = Modifier.fillMaxWidth().testTag("trivia_choice_$i")) {
                Text(choice)
            }
        }
        if (selection != null) {
            Text(if (selection == question.answer) t("정답이에요!", "Correct!")
                else t("정답은 ", "The correct answer is ") + question.choices[question.answer] + ".")
            Text(question.explanation, Modifier.testTag("trivia_explanation"))
            Button({ if (selection != null) { selection = null; index++ } }, Modifier.testTag("trivia_next")) {
                Text(if (index == quiz.questions.lastIndex) t("점수 보기", "See score") else t("다음 문제", "Next question"))
            }
        }
    }
    TextButton(edit) { Text(t("다른 게임 만들기", "Create another game")) }
}
