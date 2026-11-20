package com.aislebyte.mira.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.aislebyte.mira.avatar.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AvatarPhotoPicker(ko: Boolean, enabled: Boolean, onPhoto: (LocalAvatarPreview) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri: Uri? ->
        if (uri != null && !busy) {
            busy = true
            failed = false
            scope.launch {
                try {
                    bitmap = AvatarFaceCropper.decodePhoto(resolver, uri)
                } catch (c: CancellationException) {
                    throw c
                } catch (_: Exception) {
                    failed = true
                } finally {
                    busy = false
                }
            }
        }
    }
    OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
        enabled = enabled && !busy, modifier = Modifier.fillMaxWidth().testTag("avatar_pick_photo")) {
        Text(if (ko) "내 사진이나 그림 가져오기" else "Choose my own image")
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (failed) Text(if (ko) "사진을 열거나 자르지 못했어요. 다시 선택해 주세요." else "Could not open or crop this image. Please choose it again.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    bitmap?.let { source ->
        AvatarCropDialog(source, ko, busy, dismiss = { bitmap = null }) { crop ->
            if (!busy) {
                busy = true
                scope.launch {
                    try {
                        val photo = withContext(Dispatchers.Default) { AvatarFaceCropper.manualPortrait(source, crop) }
                        bitmap = null
                        onPhoto(photo)
                    } catch (c: CancellationException) {
                        throw c
                    } catch (_: Exception) {
                        bitmap = null
                        failed = true
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }
}

@Composable
internal fun AvatarCropDialog(source: Bitmap, ko: Boolean, busy: Boolean, dismiss: () -> Unit, confirm: (AvatarCrop) -> Unit) {
    var crop by remember(source) { mutableStateOf(AvatarCrop()) }
    val image = remember(source) { source.asImageBitmap() }
    val ring = MaterialTheme.colorScheme.outline
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text(if (ko) "아바타 사진 자르기" else "Crop your avatar") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (ko) "사진을 끌어 얼굴을 원 안에 맞춰 주세요. 두 손가락이나 아래 막대로 확대할 수 있어요."
                    else "Drag the photo to position the face. Pinch or use the slider to zoom.")
                Canvas(
                    Modifier.widthIn(max = 248.dp).fillMaxWidth().aspectRatio(1f).clip(CircleShape).border(1.dp, ring, CircleShape)
                        .testTag("avatar_crop_frame").pointerInput(source, busy) {
                            if (!busy) detectTransformGestures { _, pan, zoom, _ ->
                                val side = size.width.toFloat()
                                crop = crop.adjusted(source.width, source.height, pan.x / side, pan.y / side, crop.zoom * zoom)
                            }
                        }
                ) {
                    val bounds = crop.bounds(source.width, source.height)
                    drawImage(image, srcOffset = IntOffset(bounds.left, bounds.top),
                        srcSize = IntSize(bounds.width(), bounds.height()),
                        dstSize = IntSize(size.width.toInt(), size.height.toInt()))
                }
                Text(if (ko) "확대" else "Zoom", style = MaterialTheme.typography.labelMedium)
                Slider(value = crop.zoom, onValueChange = {
                    crop = crop.adjusted(source.width, source.height, 0f, 0f, it)
                }, valueRange = 1f..5f, enabled = !busy, modifier = Modifier.testTag("avatar_crop_zoom"))
            }
        },
        confirmButton = { Button(onClick = { confirm(crop) }, enabled = !busy, modifier = Modifier.testTag("avatar_crop_confirm")) {
            Text(if (ko) "이 구도로 자르기" else "Use this crop")
        } },
        dismissButton = { TextButton(onClick = dismiss, enabled = !busy) { Text(if (ko) "취소" else "Cancel") } },
    )
}

@Composable
internal fun LocalAvatarPreviewContent(photo: LocalAvatarPreview, ko: Boolean) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AvatarRoundPreview(photo.image, if (ko) "내 사진에서 자른 얼굴" else "Cropped face preview", Modifier.size(112.dp))
        Text(
            if (ko) "선택한 원형 구도를 적용할 수 있어요." else "Apply your selected circular framing.",
            style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted,
            modifier = Modifier.testTag("avatar_photo_crop_status"),
        )
    }
}

@Composable
internal fun AvatarRoundPreview(image: AvatarImage, description: String, modifier: Modifier = Modifier) {
    val bitmap = remember(image) {
        BitmapFactory.decodeByteArray(image.png, 0, image.png.size)?.asImageBitmap()
    }
    if (bitmap != null) Image(bitmap, description, modifier.clip(CircleShape), contentScale = ContentScale.Crop)
}

private fun AvatarExpression.label(ko: Boolean): String = when (this) {
    AvatarExpression.SMILE -> if (ko) "미소" else "Smile"
    AvatarExpression.NEUTRAL -> if (ko) "무표정" else "Neutral"
    AvatarExpression.THINKING -> if (ko) "생각" else "Thinking"
    AvatarExpression.HORROR_NEUTRAL -> if (ko) "공포스런 무표정" else "Eerie neutral"
}

@Composable
internal fun AvatarExpressionDialog(image: AvatarImage, targets: List<AvatarExpression>, ko: Boolean,
    confirm: () -> Unit, dismiss: () -> Unit) {
    val count = targets.size
    val names = targets.joinToString(", ") { it.label(ko) }
    val title = if (ko) "표정 ${count}장을 만들까요?" else if (count == 1)
        "Create one expression for this face?" else "Create $count expressions for this face?"
    val explanation = if (ko) "선택한 얼굴의 눈과 입 주변만 기기 안에서 편집해 표정을 만들어요."
        else "MIRA creates expressions on this device by editing the areas around the eyes and mouth."
    AlertDialog(onDismissRequest = dismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AvatarRoundPreview(image, if (ko) "편집할 얼굴" else "Face to edit", Modifier.size(84.dp).align(Alignment.CenterHorizontally))
                Text(names)
                Text(explanation)
            }
        },
        confirmButton = { Button(onClick = confirm, modifier = Modifier.testTag("avatar_expressions_confirm")) {
            Text(if (ko) "기기에서 만들기" else "Create on this device")
        } },
        dismissButton = { TextButton(onClick = dismiss) { Text(if (ko) "나중에" else "Maybe later") } },
    )
}

@Composable
internal fun AvatarExpressionControls(state: AvatarCreationState, available: Boolean, ko: Boolean,
    generate: (AvatarImage, List<AvatarExpression>) -> Unit) {
    val image = state.active ?: return
    val targets = state.expressionTargets
    val saved = state.expressions.size
    val total = AvatarExpression.entries.size
    var confirm by remember(image, targets, available, state.busy) { mutableStateOf(false) }
    Text(if (ko) "대화 표정 이미지" else "Conversation expressions", style = MaterialTheme.typography.titleSmall)
    if (saved > 0) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (expression in AvatarExpression.entries) {
                val variant = state.expressions[expression] ?: continue
                AvatarRoundPreview(variant, expression.label(ko), Modifier.size(48.dp))
            }
        }
    }
    if (saved in 1 until total) {
        Text(if (ko) "표정 ${total}장 중 ${saved}장을 저장했어요." else "$saved of $total expression images saved.",
            style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
    }
    val failureText = when (state.expressionNotice) {
        AvatarNotice.GENERATION_FAILED -> if (ko) "요청한 표정 중 생성하지 못한 결과가 있어요." else "Some requested expressions could not be created."
        AvatarNotice.STORAGE_FAILED -> if (ko) "표정을 저장하지 못해 생성을 멈췄어요." else "Generation stopped because an expression could not be saved."
        else -> null
    }
    if (failureText != null) {
        Text(failureText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    OutlinedButton(onClick = { confirm = true }, enabled = available && !state.busy,
        modifier = Modifier.fillMaxWidth().testTag("avatar_expressions_open")) {
        Text(when {
            state.makingExpressions -> if (ko) "표정 생성 중…" else "Creating expressions…"
            saved == total -> if (ko) "표정 모두 다시 만들기" else "Regenerate all expressions"
            saved > 0 -> if (ko) "남은 표정 만들기" else "Create missing expressions"
            else -> if (ko) "선택한 얼굴로 표정 만들기" else "Create expressions from this face"
        })
    }
    if (!available) Text(if (ko) "기기의 표정 편집 기능을 사용할 수 없어요." else "On-device expression editing is unavailable.",
        style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
    if (confirm) AvatarExpressionDialog(image, targets, ko, { confirm = false; generate(image, targets) }, { confirm = false })
}
