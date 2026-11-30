package com.aislebyte.mira.sharing

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.aislebyte.mira.ui.MiraCopy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun relayIntent(target: RelayBot, prompt: String) = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    setPackage(target.packageName)
    putExtra(Intent.EXTRA_TEXT, prompt)
}

private fun Context.launchRelay(intent: Intent?): Boolean {
    if (intent == null) return false
    return try { startActivity(intent); true }
    catch (_: ActivityNotFoundException) { false }
    catch (_: SecurityException) { false }
    catch (_: RuntimeException) { false }
}

internal class RelayEditor(incoming: String? = null) {
    val author = mutableStateOf(RelayBot.CHATGPT)
    val editing = mutableStateOf(incoming != null)
    val draft = mutableStateOf(incoming.orEmpty())
}

@Composable
internal fun RelayDialog(t: MiraCopy, editor: RelayEditor, close: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { RelayStore(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<RelaySession?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var author by editor.author
    var editing by editor.editing
    var draft by editor.draft
    var pasteTooLong by remember(session, editing) { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    LaunchedEffect(reload) {
        loading = true
        try {
            session = withContext(Dispatchers.IO) { store.load() }
            failed = false
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        finally { loading = false }
    }
    fun persist(next: RelaySession?) {
        if (loading || failed) return
        val previous = session
        loading = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { store.replace(previous, next) }
                session = next
                draft = ""
                pasteTooLong = false
                editing = false
                delete = false
                preview = false
                history = false
                feedback = ""
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { loading = false }
        }
    }
    AlertDialog(onDismissRequest = { if (!loading) close() },
        modifier = Modifier.testTag("relay_dialog"),
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(t("AI 답변 교차 검토", "Cross-check AI answers")) },
        text = {
            CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val active = session
                    when {
                        loading -> CircularProgressIndicator()
                        failed -> {
                            Text(t("검토 기록을 읽거나 저장하지 못했어요.", "Couldn't read or save this review."))
                            TextButton({ reload++ }) { Text(t("다시 불러오기", "Reload")) }
                        }
                        delete -> {
                            Text(t("이 기기에 저장한 원본, 검토와 수정본을 모두 삭제할까요?", "Delete the original answer, reviews, and revisions stored on this device?"))
                            Button({ persist(null) }, modifier = Modifier.testTag("relay_confirm_delete")) { Text(t("기록 삭제", "Delete history")) }
                            TextButton({ delete = false }) { Text(t("취소", "Cancel")) }
                        }
                        active == null || editing -> {
                            if (active == null) {
                                Text(t("처음 답변을 작성한 앱", "App that wrote the original answer"))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    RelayBot.entries.forEach { bot ->
                                        FilterChip(author == bot, { author = bot }, { Text(bot.label) })
                                    }
                                }
                            } else {
                                Text(t("${active.next.label}에서 받은 " + (if (active.needsReview) "검토 결과" else "수정 답변"),
                                    (if (active.needsReview) "Review from " else "Revised answer from ") + active.next.label))
                                Text(t("연결할 답변", if (active.needsReview) "Answer being reviewed" else "Answer being revised") + " · " + active.entries[if (active.needsReview) active.entries.lastIndex else active.entries.lastIndex - 1].take(96))
                            }
                            OutlinedTextField(draft, {
                                if (it.length <= PrivateRewrite.MAX_CHARS) {
                                    draft = it
                                    pasteTooLong = false
                                } else {
                                    pasteTooLong = true
                                }
                            },
                                label = { Text(t("답변 본문", "Answer text")) }, minLines = 3, maxLines = 7,
                                modifier = Modifier.fillMaxWidth().testTag("relay_input"))
                            val link = isRelayLink(draft)
                            val duplicate = active != null && active.entries.last().trim() == draft.trim()
                            if (pasteTooLong) Text(t("텍스트가 너무 길어 붙여넣지 못했어요. 32,000자 이내로 나눠서 입력해 주세요.",
                                "The text is too long to paste. Keep each entry within 32,000 characters."))
                            else if (link) Text(t("공유 링크가 들어왔어요. 원래 앱에서 답변 본문을 복사해 여기에 붙여넣으세요.",
                                "This is a share link. Copy the answer text from the original app and paste it here."))
                            else if (duplicate) Text(t("바로 전에 저장한 내용과 같아요.", "This matches the last saved entry."))
                            else if (draft.isNotBlank() && !PrivateRewrite.accepts(draft)) Text(t("텍스트가 너무 길거나 지원하지 않는 문자가 있어요.", "The text is too long or contains unsupported characters."))
                            Button({ persist(active?.append(draft) ?: RelaySession.start(author, draft)) },
                                enabled = PrivateRewrite.accepts(draft) && !link && !duplicate && (active?.entries?.size ?: 0) < RelaySession.MAX_ENTRIES,
                                modifier = Modifier.testTag("relay_save")) { Text(t("이 기기에 저장", "Save on this device")) }
                            if (active != null) TextButton({ editing = false; pasteTooLong = false }) { Text(t("검토 기록으로", "Back to review")) }
                        }
                        else -> {
                            Text(t("검토 ${active.reviews}회", "Reviews: ${active.reviews}") + " · " + active.author.label + " ↔ " + active.author.other.label)
                            if (active.entries.size < RelaySession.MAX_ENTRIES) {
                                val prompt = remember(active, t.ko) { active.prompt(t.ko) }
                                if (preview) {
                                    Text(t("${active.next.label}에 전달할 내용", "Text to send to ${active.next.label}"))
                                    key(prompt) { PagedReviewText(prompt, t, "relay_preview") { _, page -> Text(page) } }
                                    Button({
                                        val direct = relayIntent(active.next, prompt)
                                        feedback = when {
                                            direct.resolveActivity(context.packageManager) != null && context.launchRelay(direct) ->
                                                t("공유 화면을 열었어요.", "Opened the share menu.")
                                            context.launchRelay(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, prompt)
                                            }, null)) -> t("공유할 앱을 선택해 주세요.", "Choose an app to share with.")
                                            else -> t("공유 화면을 열 수 없어요. 내용을 복사해 붙여넣으세요.", "Couldn't open the share menu. Copy and paste the text instead.")
                                        }
                                    }, modifier = Modifier.testTag("relay_share")) { Text(t("${active.next.label}로 공유", "Share with ${active.next.label}")) }
                                    TextButton({
                                        val clip = ClipData.newPlainText("MIRA", prompt)
                                        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                                        val launchIntent = context.packageManager.getLaunchIntentForPackage(active.next.packageName)
                                            ?: if (active.next == RelayBot.GEMINI) {
                                                context.packageManager.getLaunchIntentForPackage("com.google.android.googlequicksearchbox")
                                            } else null
                                        val opened = context.launchRelay(launchIntent)
                                        feedback = if (opened) t("복사했어요. 입력창에 붙여넣고 보내세요.", "Copied. Paste the prompt and send it.")
                                            else t("복사했어요. 사용할 챗봇을 직접 열어 붙여넣으세요.", "Copied. Open your chatbot and paste the prompt.")
                                    }, modifier = Modifier.testTag("relay_copy")) { Text(t("복사하고 앱 열기", "Copy and open app")) }
                                } else Button({ preview = true }, modifier = Modifier.testTag("relay_show_prompt")) {
                                    Text(if (active.needsReview) t("검증 요청 미리보기", "Preview review request") else t("수정 요청 미리보기", "Preview revision request"))
                                }
                                TextButton({ draft = ""; pasteTooLong = false; editing = true; feedback = "" }, modifier = Modifier.testTag("relay_add_result")) {
                                    Text(t("${active.next.label} 답변 붙여넣기", "Paste answer from ${active.next.label}"))
                                }
                            }
                            TextButton({ history = !history }) { Text(t("원본과 검토 기록", "Original and review history")) }
                            if (history) active.entries.forEachIndexed { i, text ->
                                Text(when {
                                    i == 0 -> t("원본 답변", "Original answer")
                                    i % 2 == 1 -> t("${(i + 1) / 2}차 검토", "Review ${(i + 1) / 2}")
                                    else -> t("${i / 2}차 수정 답변", "Revision ${i / 2}")
                                }, style = MaterialTheme.typography.labelLarge)
                                PagedReviewText(text, t, "relay_entry_$i") { _, page -> Text(page) }
                            }
                            if (active.entries.size >= RelaySession.MAX_ENTRIES) Text(t("이 기록의 8차 검토가 끝났어요.", "You've reached the 8-round review limit for this session."))
                            TextButton({ delete = true }, modifier = Modifier.testTag("relay_delete")) { Text(t("이 검토 기록 삭제", "Delete this review history")) }
                        }
                    }
                    if (feedback.isNotEmpty()) Text(feedback)
                }
            }
        },
        confirmButton = { TextButton(close, enabled = !loading) { Text(t("닫기", "Close")) } })
}
