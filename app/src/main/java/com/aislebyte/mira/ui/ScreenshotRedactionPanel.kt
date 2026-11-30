package com.aislebyte.mira.ui

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.aislebyte.core.ScreenshotPrivacy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

@Composable
internal fun SavedImageRedactionAction(bitmap: Bitmap, lines: List<ScreenshotTextLine>, t: MiraCopy,
    suggestRedactions: suspend (List<String>) -> com.aislebyte.core.ModelSuggestions<Set<Int>>?) {
    var editor by remember(bitmap) { mutableStateOf<ScreenshotRedactionState?>(null) }
    OutlinedButton(onClick = {
        editor = ScreenshotRedactionState(savedImage = SavedRedactionImage(bitmap, lines))
    }, modifier = Modifier.testTag("capture_redact")) {
        Text(t("개인정보 가리고 공유", "Redact and share"))
    }
    editor?.let { ScreenshotRedactionPanel(t.ko, suggestRedactions, it) { editor = null } }
}

internal class ScreenshotForRedaction(val uri: Uri)

internal data class RedactionResult(
    val bitmap: Bitmap,
    val text: ScreenshotTextSegments,
    val candidates: List<ScreenshotTextSegment>,
    val ocrCompleted: Boolean,
    val modelCompleted: Boolean,
    val partialReview: Boolean = false,
    val modelLineCount: Int = 0,
    val ocrLineCount: Int = 0,
)

internal class SavedRedactionImage(val bitmap: Bitmap, val lines: List<ScreenshotTextLine>)
internal class ScreenshotRedactionState(initialScreenshot: Uri? = null, val savedImage: SavedRedactionImage? = null) {
    val input = mutableStateOf(initialScreenshot?.let(::ScreenshotForRedaction))
    val result = mutableStateOf<RedactionResult?>(null)
    val scanning = mutableStateOf(initialScreenshot != null || savedImage != null)
    val sharing = mutableStateOf(false)
    val issue = mutableStateOf<String?>(null)
    val selectedPieces = mutableStateOf(setOf<Int>())
    val manualMasks = mutableStateOf(listOf<ScreenshotBounds>())
    val drawManually = mutableStateOf(false)
    val unit = mutableStateOf(ScreenshotTextUnit.LINE)
    val cover = mutableStateOf(ScreenshotCover.BLACK)
}

@Composable
internal fun ScreenshotRedactionPanel(
    ko: Boolean,
    suggest: suspend (List<String>) -> com.aislebyte.core.ModelSuggestions<Set<Int>>?,
    editor: ScreenshotRedactionState,
    onClose: () -> Unit,
) {
    val t = MiraCopy(ko)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by editor.input
    var result by editor.result
    var scanning by editor.scanning
    var sharing by editor.sharing
    var issue by editor.issue
    var selectedPieces by editor.selectedPieces
    var manualMasks by editor.manualMasks
    var drawManually by editor.drawManually
    var unit by editor.unit
    var cover by editor.cover
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) {
            result = null
            issue = null
            manualMasks = emptyList()
            selectedPieces = emptySet()
            drawManually = false
            unit = ScreenshotTextUnit.LINE
            scanning = true
            input = ScreenshotForRedaction(uri)
        }
    }

    LaunchedEffect(input) {
        val selection = input
        val saved = editor.savedImage.takeIf { selection == null }
        if (saved == null && selection == null) return@LaunchedEffect
        if (result != null || issue != null) return@LaunchedEffect
        scanning = true
        try {
            val bitmap = try {
                saved?.bitmap ?: decodeSettingsScreenshot(context.contentResolver, requireNotNull(selection).uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                issue = t("이미지를 열 수 없어요. 다른 이미지를 선택해 주세요.", "Couldn't open the image. Choose another one.")
                return@LaunchedEffect
            }
            val lines = try {
                saved?.lines ?: withTimeoutOrNull(15_000) { readScreenshotLines(bitmap) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            val ocrLines = lines.orEmpty()
            val segments = buildScreenshotTextSegments(ocrLines, ko)
            val text = ocrLines.map(ScreenshotTextLine::text)
            val modelLineCount = ScreenshotPrivacy.modelLineCount(text)
            val model = if (modelLineCount > 0) withTimeoutOrNull(10_000) { suggest(text) } else null
            val ids = withContext(Dispatchers.Default) {
                ScreenshotPrivacy.ruleMatches(text) { label, value ->
                    areAdjacentScreenshotLines(ocrLines[label], ocrLines[value])
                }
            } + model?.value.orEmpty()
            val candidates = segments.lines.filterIndexed { index, line -> index in ids && line.pieceIds.isNotEmpty() }
            selectedPieces = candidates.flatMapTo(mutableSetOf()) { it.pieceIds }
            result = RedactionResult(bitmap, segments, candidates, lines != null, model?.complete == true,
                model?.complete == false || ScreenshotPrivacy.hasUnscannedLines(text) || segments.lines.any { it.text.isNotBlank() && it.pieceIds.isEmpty() },
                modelLineCount, text.count(String::isNotBlank))
        } finally {
            scanning = false
        }
    }

    val current = result
    val pieces = remember(current) { current?.text?.pieces.orEmpty().associateBy(ScreenshotTextPiece::id) }
    val units = remember(current, unit) { current?.text?.units(unit).orEmpty() }
    val masks = remember(current, selectedPieces, manualMasks) {
        pieces.values.filter { it.id in selectedPieces }.map { piece ->
            val bounds = piece.bounds
            val pad = maxOf(1f, (bounds.bottom - bounds.top) * .04f)
            ScreenshotBounds(bounds.left - pad, bounds.top - pad, bounds.right + pad, bounds.bottom + pad)
        } + manualMasks
    }
    fun toggle(segment: ScreenshotTextSegment) {
        selectedPieces = if (selectedPieces.containsAll(segment.pieceIds)) {
            selectedPieces - segment.pieceIds
        } else {
            selectedPieces + segment.pieceIds
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Surface(
            modifier = Modifier.padding(16.dp).widthIn(max = 560.dp).fillMaxWidth()
                .testTag(if (current == null) "redaction_screen" else "redaction_ready"),
            color = MiraPalette.Panel,
            contentColor = MiraPalette.Text,
            shape = RoundedCornerShape(24.dp),
        ) {
            Column {
                PanelHeader(t("공유 전 개인정보 가리기", "Hide personal details before sharing"), "redaction_close", t, onClose)
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false).testTag("redaction_body"),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Text(
                            t("선택한 사진의 글자를 기기 안에서 읽어요.", "MIRA reads the selected image only on this device."),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    item {
                        OutlinedButton(
                            enabled = !scanning && !sharing,
                            onClick = {
                                issue = null
                                try {
                                    picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                                } catch (_: ActivityNotFoundException) {
                                    issue = t("사진 선택기를 열 수 없어요.", "Couldn't open the photo picker.")
                                } catch (_: SecurityException) {
                                    issue = t("사진 선택기를 열 수 없어요.", "Couldn't open the photo picker.")
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("redaction_pick"),
                        ) {
                            Text(if (current == null) t("스크린샷 선택", "Choose screenshot")
                                else t("다른 스크린샷 선택", "Choose another screenshot"))
                        }
                    }
                    val status = issue ?: when {
                        scanning -> t("기기에서 글자와 개인정보 후보를 찾고 있어요…", "Reading text and looking for personal details on this device…")
                        current == null -> null
                        !current.ocrCompleted -> t("글자를 읽지 못했어요. 이미지에서 직접 가릴 수 있어요.", "Couldn't read the text. You can mark areas manually.")
                        current.text.pieces.isEmpty() -> t("읽을 수 있는 글자가 없어요. 가릴 곳을 직접 표시할 수 있어요.",
                            "No readable text was found. You can mark areas manually.")
                        current.partialReview -> t("자동 검토 범위를 넘긴 줄은 가능한 곳에 덮개를 표시했어요. 사진 전체를 확인하고 빠진 부분은 직접 가려 주세요.",
                            "Lines beyond the scan limit were covered where possible. Review the entire image and mark any missed areas.")
                        current.modelCompleted && current.modelLineCount < current.ocrLineCount -> t(
                            "기본 패턴을 검사하고 기기 모델이 ${current.ocrLineCount}줄 중 ${current.modelLineCount}줄을 확인했어요.",
                            "Pattern scan complete. The on-device model checked ${current.modelLineCount} of ${current.ocrLineCount} lines.")
                        !current.modelCompleted -> t("글자 인식과 기본 개인정보 탐지를 마쳤어요.", "Text recognition and basic privacy scan complete.")
                        else -> t("글자 인식과 기기 모델 분석을 마쳤어요.", "Text recognition and on-device model scan complete.")
                    }
                    if (status != null) item {
                        Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                    }
                    if (current != null) {
                        if (pieces.isNotEmpty()) item {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ScreenshotTextUnit.entries.forEach { option ->
                                    FilterChip(
                                        selected = option == unit,
                                        onClick = { unit = option; drawManually = false },
                                        label = { Text(option.label(t)) },
                                        enabled = !sharing,
                                        modifier = Modifier.testTag("redaction_unit_${option.name}"),
                                    )
                                }
                            }
                            Text(t("사진 속 글자를 누르거나 아래 목록에서 선택하세요.", "Tap text in the photo or choose from the list below."),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        item {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ScreenshotCover.entries.forEach { option ->
                                    FilterChip(
                                        selected = option == cover,
                                        onClick = { cover = option },
                                        label = {
                                            Text(if (option == ScreenshotCover.BLACK) t("검게 가리기", "Blackout")
                                                else t("지우기", "Erase"))
                                        },
                                        enabled = !sharing,
                                        modifier = Modifier.testTag("redaction_cover_${option.name}"),
                                    )
                                }
                            }
                            if (cover == ScreenshotCover.BACKGROUND) {
                                Text(t("지우기는 주변 배경색으로 선택 영역을 덮어요.", "Erase fills selected areas with their surrounding color."),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = { drawManually = !drawManually },
                                enabled = !sharing,
                                modifier = Modifier.fillMaxWidth().testTag("redaction_manual"),
                            ) {
                                Text(if (drawManually) t("직접 표시 종료", "Finish marking")
                                    else t("영역 직접 표시", "Mark an area"))
                            }
                            if (drawManually) {
                                Text(t("영역의 한쪽 모서리에서 반대쪽까지 드래그하세요.",
                                    "Drag from one corner of the area to the opposite corner."),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        item {
                            RedactionImage(
                                bitmap = current.bitmap,
                                masks = masks,
                                cover = cover,
                                marking = drawManually && !sharing,
                                onTap = { point ->
                                    if (!sharing) units.firstOrNull { segment ->
                                        segment.pieceIds.any { id -> pieces[id]?.bounds?.contains(point) == true }
                                    }?.let(::toggle)
                                },
                                onMask = { manualMasks = manualMasks + it },
                            )
                        }
                        item {
                            if (manualMasks.isNotEmpty()) {
                                TextButton(onClick = { manualMasks = manualMasks.dropLast(1) }, enabled = !sharing) {
                                    Text(t("마지막 직접 표시 취소", "Undo last marked area"))
                                }
                            }
                            TextButton(
                                onClick = { selectedPieces = emptySet(); manualMasks = emptyList() },
                                enabled = masks.isNotEmpty() && !sharing,
                                modifier = Modifier.testTag("redaction_clear"),
                            ) { Text(t("선택 모두 해제", "Clear selection")) }
                        }
                        if (current.candidates.isNotEmpty()) {
                            item {
                                Text(t("자동으로 찾은 개인정보 후보", "Automatic privacy suggestions"),
                                    style = MaterialTheme.typography.titleSmall)
                            }
                            items(current.candidates) { segment ->
                                RedactionTextChoice(segment, selectedPieces, sharing, "redaction_candidate", ::toggle)
                            }
                        }
                        if (units.isNotEmpty()) {
                            item { Text(unit.label(t), style = MaterialTheme.typography.titleSmall) }
                            items(units) { segment ->
                                RedactionTextChoice(segment, selectedPieces, sharing, "redaction_segment", ::toggle)
                            }
                        } else if (pieces.isNotEmpty()) item {
                            Text(t("이 단위로 구분할 수 있는 글자가 없어요.", "No text available for this selection level."),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        item {
                            Text(t("공유하기 전에 이미지 전체를 확인해 주세요.", "Review the entire image before sharing."),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Button(
                    enabled = current != null && masks.isNotEmpty() && !scanning && !sharing,
                    onClick = {
                        val bitmap = current?.bitmap ?: return@Button
                        val exportCover = cover
                        sharing = true
                        drawManually = false
                        issue = null
                        scope.launch {
                            try {
                                if (!shareRedactedScreenshot(context, bitmap, masks, exportCover)) {
                                    issue = t("가공한 사본을 공유할 수 없어요. 다시 시도해 주세요.",
                                        "Couldn't share the redacted copy. Try again.")
                                }
                            } finally {
                                sharing = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
                        .testTag("redaction_share"),
                ) {
                    Text(t("편집한 사본 공유", "Share redacted copy"))
                }
            }
        }
    }
}

@Composable
private fun RedactionTextChoice(
    segment: ScreenshotTextSegment,
    selected: Set<Int>,
    sharing: Boolean,
    tag: String,
    toggle: (ScreenshotTextSegment) -> Unit,
) {
    val state = when {
        selected.containsAll(segment.pieceIds) -> ToggleableState.On
        segment.pieceIds.any { it in selected } -> ToggleableState.Indeterminate
        else -> ToggleableState.Off
    }
    Row(
        Modifier.fillMaxWidth().testTag(tag)
            .triStateToggleable(state, enabled = !sharing, role = Role.Checkbox) { toggle(segment) }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TriStateCheckbox(state, onClick = null)
        Text(segment.text, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun ScreenshotTextUnit.label(t: MiraCopy): String = when (this) {
    ScreenshotTextUnit.LINE -> t("줄", "Line")
    ScreenshotTextUnit.SENTENCE -> t("문장", "Sentence")
    ScreenshotTextUnit.WORD -> t("단어", "Word")
}

private fun ScreenshotBounds.contains(point: Offset): Boolean =
    point.x in left..right && point.y in top..bottom

@Composable
private fun RedactionImage(
    bitmap: Bitmap,
    masks: List<ScreenshotBounds>,
    cover: ScreenshotCover,
    marking: Boolean,
    onTap: (Offset) -> Unit,
    onMask: (ScreenshotBounds) -> Unit,
) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val fills = remember(bitmap, masks, cover) { masks.map { it to Color(screenshotMaskColor(bitmap, it, cover)) } }
    var draft by remember(bitmap, marking) { mutableStateOf<ScreenshotBounds?>(null) }
    val commit by rememberUpdatedState(onMask)
    val tap by rememberUpdatedState(onTap)
    val whole = ScreenshotBounds(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
    Box(
        Modifier.fillMaxWidth().height(340.dp).clipToBounds().background(MiraPalette.Ink)
            .testTag("redaction_preview").pointerInput(bitmap, marking) {
                fun fitted() = screenshotBoundsInPreview(whole, bitmap.width, bitmap.height, size.width, size.height)
                fun imagePoint(position: Offset, fit: ScreenshotBounds) = Offset(
                    (position.x - fit.left).coerceIn(0f, fit.right - fit.left) * bitmap.width / (fit.right - fit.left),
                    (position.y - fit.top).coerceIn(0f, fit.bottom - fit.top) * bitmap.height / (fit.bottom - fit.top),
                )
                if (!marking) {
                    detectTapGestures { position ->
                        fitted()?.takeIf { it.contains(position) }?.let { tap(imagePoint(position, it)) }
                    }
                    return@pointerInput
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val fit = fitted()?.takeIf { it.contains(down.position) } ?: return@awaitEachGesture
                    val start = imagePoint(down.position, fit)
                    down.consume()
                    try {
                        val ended = drag(down.id) { change ->
                            change.consume()
                            val end = imagePoint(change.position, fit)
                            draft = ScreenshotBounds(
                                minOf(start.x, end.x), minOf(start.y, end.y),
                                maxOf(start.x, end.x), maxOf(start.y, end.y),
                            )
                        }
                        if (ended) draft?.takeIf { it.right - it.left >= 8f && it.bottom - it.top >= 8f }?.let(commit)
                    } finally {
                        draft = null
                    }
                }
            },
    ) {
        Image(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Fit)
        Canvas(Modifier.matchParentSize()) {
            val draftFill = draft?.let { it to Color.Black.copy(alpha = .55f) }
            (fills + listOfNotNull(draftFill)).forEach { (mask, color) ->
                val rect = screenshotBoundsInPreview(mask, image.width, image.height, size.width.roundToInt(), size.height.roundToInt())
                    ?: return@forEach
                drawRect(color, Offset(rect.left, rect.top), Size(rect.right - rect.left, rect.bottom - rect.top))
            }
        }
    }
}
