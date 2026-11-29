package com.aislebyte.mira.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private object LocalCapturePicker : OpenMultipleDocuments() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        }
}

internal val CaptureHighlightSourceBounds = SemanticsPropertyKey<ScreenshotBounds>("CaptureHighlightSourceBounds")
internal val CaptureExcerptSourceBounds = SemanticsPropertyKey<ScreenshotBounds>("CaptureExcerptSourceBounds")
internal val CaptureHighlightPreviewBounds = SemanticsPropertyKey<ScreenshotBounds>("CaptureHighlightPreviewBounds")

@Composable
internal fun CaptureLibraryPanel(
    library: CaptureLibrary,
    question: String?,
    t: MiraCopy,
    suggestTerms: suspend (String) -> List<String> = { emptyList() },
    suggestRedactions: suspend (List<String>) -> com.aislebyte.core.ModelSuggestions<Set<Int>>? = { null },
    onClose: () -> Unit,
) {
    val entries by library.entries.collectAsState()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    var query by remember(question) { mutableStateOf(question.orEmpty()) }
    var selectedId by remember(query) { mutableStateOf<String?>(null) }
    var selectedLine by remember(query) { mutableStateOf<ScreenshotTextLine?>(null) }
    var removingId by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var loadAttempt by remember { mutableIntStateOf(0) }
    var ready by remember(library, loadAttempt) { mutableStateOf(false) }
    var loadFailed by remember(library, loadAttempt) { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(library, loadAttempt) {
        try {
            library.load()
            ready = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadFailed = true
        }
    }
    val picker = rememberLauncherForActivityResult(LocalCapturePicker) { uris ->
        if (uris.isNotEmpty()) {
            importing = true
            notice = null
            scope.launch {
                var failures = 0
                try {
                    for (uri in uris.distinct()) {
                        try {
                            library.add(uri)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            failures++
                        }
                    }
                    if (failures > 0) notice = t(
                        "선택한 이미지 중 ${failures}개를 추가하지 못했어요.",
                        "Couldn't add $failures of the selected images.",
                    )
                } finally {
                    importing = false
                }
            }
        }
    }
    val searching = query.isNotBlank()
    val visible = remember(entries, removingId) { entries.filter { it.id != removingId } }
    val today = LocalDate.now()
    var result by remember(query, visible, today) { mutableStateOf<List<CaptureHit>?>(null) }
    LaunchedEffect(query, visible, today) {
        if (searching) result = withContext(Dispatchers.Default) { findCaptureHits(query, visible, today) }
    }
    var relatedRequested by remember(library, query, visible, today) { mutableStateOf(false) }
    var receivedTerms by remember(library, query, visible, today) { mutableStateOf(false) }
    var relatedHits by remember(library, query, visible, today) { mutableStateOf<List<CaptureHit>?>(null) }
    LaunchedEffect(library, query, visible, today, relatedRequested) {
        if (relatedRequested) {
            relatedHits = try {
                val terms = withTimeoutOrNull(20_000) { suggestTerms(query) }.orEmpty()
                    .asSequence().map(String::trim).filter { it.length in 1..120 }.distinct().take(8).toList()
                receivedTerms = terms.isNotEmpty()
                withContext(Dispatchers.Default) {
                    findRelatedCaptureHits(query, terms, visible, today)
                }
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
                emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    val showingRelated = !relatedHits.isNullOrEmpty()
    val hits = if (showingRelated) relatedHits.orEmpty() else result.orEmpty()
    val hitsByCapture = remember(hits) { hits.groupBy { it.capture.id } }
    val captures = if (searching) hitsByCapture.values.map { it.first().capture } else visible
    val activeId = if (searching) selectedId?.takeIf(hitsByCapture::containsKey) ?: hitsByCapture.keys.singleOrNull() else selectedId

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Surface(
            modifier = Modifier.padding(16.dp).widthIn(max = 560.dp).fillMaxWidth().testTag("capture_library"),
            color = MiraPalette.Panel, contentColor = MiraPalette.Text, shape = RoundedCornerShape(24.dp),
        ) {
            Column {
                PanelHeader(t("사진·노트 보관함", "Saved photos and notes"), "capture_close", t, onClose)
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false).testTag("capture_body"),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            label = { Text(t("찾을 문구 또는 촬영 시기", "Search by text or capture date")) },
                            trailingIcon = if (query.isEmpty()) null else ({
                                TextButton(onClick = { query = "" }) { Text(t("지우기", "Clear")) }
                            }),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                            modifier = Modifier.fillMaxWidth().testTag("capture_query"),
                        )
                    }
                    if (!searching) item {
                        Text(t("사진, 스크린샷, 촬영한 노트 중 검색할 이미지를 골라 주세요. 이미지와 인식한 글자는 이 기기에 암호화해 보관해요. ‘지난주 촬영한 실험 공식 사진 찾아줘’처럼 검색할 수 있어요.",
                            "Choose photos, screenshots or images of notes. Images and recognized text are encrypted on this device. Try “Find my photos with an experiment formula from last week.”"),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    item {
                        Button(
                            enabled = ready && !importing && removingId == null,
                            onClick = {
                                notice = null
                                keyboard?.hide()
                                try {
                                    picker.launch(arrayOf("image/*"))
                                } catch (_: ActivityNotFoundException) {
                                    notice = t("기기 파일 선택기를 열 수 없어요.", "Couldn't open the device file picker.")
                                } catch (_: SecurityException) {
                                    notice = t("기기 파일 선택기를 열 수 없어요.", "Couldn't open the device file picker.")
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("capture_add"),
                        ) {
                            Text(if (importing) t("이미지를 읽고 있어요…", "Reading images…") else t("사진·노트 이미지 추가", "Add photos or note images"))
                        }
                    }
                    notice?.let { message -> item {
                        Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    } }
                    if (ready && showingRelated) item {
                        Text(t("관련 문구 후보", "Possible related passages"), Modifier.testTag("capture_related_results"),
                            style = MaterialTheme.typography.titleSmall)
                    }
                    if (ready && hitsByCapture.size > 1 && activeId == null) item {
                        Text(t("여러 이미지에서 찾았어요. 확인할 결과를 선택하세요.",
                            "Several images match. Choose a result to see the source."))
                    }
                    when {
                        loadFailed -> item {
                            Text(t("저장한 이미지를 열 수 없어요.", "Couldn't open your saved images."))
                            TextButton(onClick = { loadAttempt++ }) { Text(t("다시 시도", "Try again")) }
                        }
                        !ready -> item { Text(t("저장한 이미지를 여는 중…", "Opening saved images…")) }
                        searching && result == null -> item { Text(t("이미지에서 찾는 중…", "Searching saved images…")) }
                        relatedRequested && relatedHits == null -> item {
                            Text(t("관련 문구를 찾는 중…", "Looking for related passages…"))
                        }
                        captures.isEmpty() && !importing && removingId == null -> item {
                            Text(if (searching) t("선택한 이미지에 일치하는 결과가 없어요.", "No matches in your saved images.")
                                else t("아직 추가한 이미지가 없어요.", "No saved images yet."),
                                Modifier.testTag("capture_empty"))
                            if (searching && visible.isNotEmpty()) {
                                if (relatedRequested) {
                                    Text(if (receivedTerms) t("관련 검색어로도 일치하는 문구를 찾지 못했어요.", "Related terms found no matching passages.")
                                        else t("기기 AI에서 관련 검색어를 얻지 못했어요. 찾을 문구를 바꿔 보세요.", "On-device AI returned no search terms. Try changing your search."))
                                } else {
                                    OutlinedButton(
                                        onClick = {
                                            keyboard?.hide()
                                            relatedRequested = true
                                        },
                                        modifier = Modifier.testTag("capture_suggest_terms"),
                                    ) { Text(t("기기 AI로 관련 문구 찾기", "Find related passages with on-device AI")) }
                                }
                            }
                        }
                        else -> items(captures, key = { it.id }) { capture ->
                            val matches = hitsByCapture[capture.id].orEmpty()
                            val opened = capture.id == activeId
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(capture.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                    TextButton(
                                        enabled = removingId == null && !importing,
                                        onClick = {
                                            removingId = capture.id
                                            if (selectedId == capture.id) {
                                                selectedId = null
                                                selectedLine = null
                                            }
                                            notice = null
                                            scope.launch {
                                                try {
                                                    library.remove(capture.id)
                                                    snapshotFlow { entries.none { it.id == capture.id } }.first { it }
                                                } catch (cancelled: CancellationException) {
                                                    throw cancelled
                                                } catch (_: Exception) {
                                                    notice = t("이미지를 삭제하지 못했어요. 다시 시도해 주세요.", "Couldn't remove the saved image. Try again.")
                                                } finally {
                                                    removingId = null
                                                }
                                            }
                                        },
                                        modifier = Modifier.testTag("capture_remove_${capture.id}"),
                                    ) { Text(t("보관함에서 삭제", "Remove from library")) }
                                }
                                val date = capture.capturedOn
                                Text(if (date == null) t("촬영일 미상", "Capture date unknown") else t("촬영일 $date", "Captured $date"),
                                    style = MaterialTheme.typography.bodySmall)
                                if (searching) {
                                    matches.forEachIndexed { index, hit ->
                                        val tag = if (index == 0) "capture_hit_${capture.id}" else "capture_hit_${capture.id}_$index"
                                        OutlinedButton(
                                            onClick = {
                                                selectedId = capture.id
                                                selectedLine = hit.line
                                                keyboard?.hide()
                                            },
                                            modifier = Modifier.fillMaxWidth().testTag(tag),
                                        ) { Text(if (hit.passage.isEmpty()) t("촬영일로 찾은 이미지 보기", "View image matching the date")
                                            else hit.passage.joinToString("\n") { it.text }) }
                                    }
                                } else {
                                    OutlinedButton(onClick = { selectedId = if (opened) null else capture.id }) {
                                        Text(if (opened) t("이미지 접기", "Hide image") else t("이미지 보기", "View image"))
                                    }
                                    if (capture.lines.isEmpty()) Text(
                                        t("읽을 수 있는 문구가 없어요.", "No readable text found."),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                if (opened) key(library, capture.id) {
                                    val hit = matches.firstOrNull { it.line == selectedLine } ?: matches.firstOrNull()
                                    CapturePreview(library, capture, hit?.bounds, t, suggestRedactions)
                                }
                                HorizontalDivider(color = MiraPalette.Line)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CapturePreview(
    library: CaptureLibrary, capture: SavedCapture, bounds: ScreenshotBounds?, t: MiraCopy,
    suggestRedactions: suspend (List<String>) -> com.aislebyte.core.ModelSuggestions<Set<Int>>?,
) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(library, capture.id) {
        bitmap = try {
            library.image(capture.id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        loaded = true
    }
    val current = bitmap
    if (current == null) {
        Text(if (loaded) t("이미지를 열 수 없어요.", "Couldn't open the image.")
            else t("이미지를 여는 중…", "Opening image…"))
        return
    }
    val image = remember(current) { current.asImageBitmap() }
    if (bounds != null) CaptureExcerpt(image, bounds, t)
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val projected = bounds?.let {
        screenshotBoundsInPreview(it, image.width, image.height, viewSize.width, viewSize.height)
    }
    Box(
        Modifier.fillMaxWidth().height(340.dp).onSizeChanged { viewSize = it }.clipToBounds().background(MiraPalette.Ink),
    ) {
        Image(image, t("보관한 이미지 · ${capture.name}", "Saved image · ${capture.name}"),
            Modifier.matchParentSize(), alignment = Alignment.Center, contentScale = ContentScale.Fit)
        if (bounds != null && projected != null) {
            Canvas(Modifier.matchParentSize().testTag("capture_highlight").semantics {
                this[CaptureHighlightSourceBounds] = bounds
                this[CaptureHighlightPreviewBounds] = projected
            }) {
                val corner = Offset(projected.left, projected.top)
                val extent = Size(projected.right - projected.left, projected.bottom - projected.top)
                drawRect(Color.Black, corner, extent, style = Stroke(5.dp.toPx()))
                drawRect(Color(0xFFFFDA63), corner, extent, style = Stroke(2.dp.toPx()))
            }
        }
    }
    SavedImageRedactionAction(current, capture.lines, t, suggestRedactions)
}

@Composable
private fun CaptureExcerpt(image: ImageBitmap, bounds: ScreenshotBounds, t: MiraCopy) {
    val rect = remember(image, bounds) {
        val line = screenshotBoundsInPreview(bounds, image.width, image.height, image.width, image.height)
        line?.let {
            val padding = maxOf(2f, (it.bottom - it.top) * 0.22f)
            IntRect(
                floor(it.left - padding).toInt().coerceAtLeast(0),
                floor(it.top - padding).toInt().coerceAtLeast(0),
                ceil(it.right + padding).toInt().coerceAtMost(image.width),
                ceil(it.bottom + padding).toInt().coerceAtMost(image.height),
            )
        }
    } ?: return
    Text(t("일치한 구간 확대", "Matching passage, enlarged"), style = MaterialTheme.typography.labelMedium)
    Canvas(Modifier.fillMaxWidth().height(96.dp).background(MiraPalette.Ink).testTag("capture_excerpt").semantics {
        this[CaptureExcerptSourceBounds] = ScreenshotBounds(
            rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat(),
        )
    }) {
        val scale = minOf(size.width / rect.width, size.height / rect.height)
        val width = (rect.width * scale).roundToInt().coerceAtLeast(1)
        val height = (rect.height * scale).roundToInt().coerceAtLeast(1)
        drawImage(
            image = image, srcOffset = IntOffset(rect.left, rect.top), srcSize = IntSize(rect.width, rect.height),
            dstOffset = IntOffset(((size.width - width) / 2).roundToInt(), ((size.height - height) / 2).roundToInt()),
            dstSize = IntSize(width, height),
        )
    }
}
