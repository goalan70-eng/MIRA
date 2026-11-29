package com.aislebyte.mira.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aislebyte.mira.sharing.PrivateRewrite
import com.aislebyte.mira.sharing.PrivateRewriteDialog
import com.aislebyte.mira.sharing.Term

@Composable
internal fun PrivateLogInput(t: MiraCopy, suggest: suspend (String) -> com.aislebyte.core.ModelSuggestions<List<Term>>?) {
    CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
        var source by remember { mutableStateOf("") }
        var review by remember { mutableStateOf(false) }
        var rejected by remember { mutableStateOf(false) }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(lifecycle) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) {
                    review = false
                    source = ""
                    rejected = false
                }
            }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
        Text(t("공유할 텍스트나 로그를 붙여넣으세요. 원문은 채팅에 저장되지 않아요.",
            "Paste text or a log to review before sharing. The original stays out of chat."))
        OutlinedTextField(value = source, onValueChange = { input ->
            rejected = input.isNotBlank() && !PrivateRewrite.accepts(input)
            if (!rejected) source = if (input.isBlank()) "" else input
        }, label = { Text(t("원문", "Original text")) }, maxLines = 10,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth().testTag("log_input"))
        if (rejected) Text(t("이 입력은 너무 길거나 지원하지 않는 문자를 포함해요. 구간을 나눠 다시 붙여넣으세요.",
            "This input is too long or contains unsupported characters. Paste a smaller plain-text section."))
        Button(onClick = { review = true }, enabled = !rejected && PrivateRewrite.accepts(source),
            modifier = Modifier.testTag("log_review")) { Text(t("공유 전 검토", "Review before sharing")) }
        if (review) PrivateRewriteDialog(t, source, suggest, onStart = {}, initiallyOpened = true, onClose = { review = false; source = "" })
    }
}
