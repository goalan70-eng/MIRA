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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

private class ScreenshotSelection(val uri: Uri)

private sealed interface ScreenshotPreview {
    data object Empty : ScreenshotPreview
    data object Loading : ScreenshotPreview
    data object Unreadable : ScreenshotPreview
    data class Ready(val bitmap: Bitmap, val match: ScreenshotLabelMatch?) : ScreenshotPreview
}

@Composable
internal fun SettingsScreenshotGuide(targetLabel: String, aliases: List<String>, ko: Boolean, onClose: () -> Unit) {
    val t = MiraCopy(ko)
    val resolver = LocalContext.current.contentResolver
    var selection by remember { mutableStateOf<ScreenshotSelection?>(null) }
    var preview by remember { mutableStateOf<ScreenshotPreview>(ScreenshotPreview.Empty) }
    var pickerUnavailable by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) {
            preview = ScreenshotPreview.Loading
            selection = ScreenshotSelection(uri)
        }
    }

    LaunchedEffect(selection, targetLabel, aliases) {
        val selected = selection ?: return@LaunchedEffect
        val bitmap = try {
            decodeSettingsScreenshot(resolver, selected.uri)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            preview = ScreenshotPreview.Unreadable
            return@LaunchedEffect
        }
        val match = try {
            withTimeoutOrNull(15_000) {
                recognizeSettingsScreenshot(bitmap, listOf(targetLabel) + aliases)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        preview = ScreenshotPreview.Ready(bitmap, match)
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.padding(16.dp).widthIn(max = 560.dp).fillMaxWidth().testTag("settings_screenshot_guide"),
            color = MiraPalette.Panel,
            contentColor = MiraPalette.Text,
            shape = RoundedCornerShape(24.dp)
        ) {
            Column {
                PanelHeader(t("스크린샷으로 위치 찾기", "Find a setting in a screenshot"), "settings_screenshot_close", t, onClose)
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(targetLabel, style = MaterialTheme.typography.titleMedium)
                    Text(
                        t("Android 설정 화면을 캡처한 뒤 사진을 한 장 선택해 주세요.",
                            "Take a screenshot of Android settings, then choose that image."),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        t("MIRA는 스크린샷을 기기에서 읽고, 사진이나 읽은 글자를 따로 저장하거나 전송하지 않아요.",
                            "MIRA reads the screenshot on this device and doesn't save or send the image or recognized text."),
                        color = MiraPalette.Muted,
                        style = MaterialTheme.typography.bodySmall
                    )

                    Button(
                        onClick = {
                            pickerUnavailable = false
                            try {
                                picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                            } catch (_: ActivityNotFoundException) {
                                pickerUnavailable = true
                            } catch (_: SecurityException) {
                                pickerUnavailable = true
                            }
                        },
                        enabled = preview != ScreenshotPreview.Loading,
                        modifier = Modifier.fillMaxWidth().testTag("settings_screenshot_pick")
                    ) {
                        Text(if (preview is ScreenshotPreview.Ready) {
                            t("다른 스크린샷 선택", "Choose another screenshot")
                        } else {
                            t("스크린샷 선택", "Choose screenshot")
                        })
                    }

                    val current = preview
                    val message = if (pickerUnavailable) {
                        t("사진 선택기를 열지 못했어요. Android 설정에서 ‘$targetLabel’ 항목을 직접 찾아 주세요.",
                            "Couldn't open the photo picker. Look for “$targetLabel” in Android settings.")
                    } else {
                        when (current) {
                            ScreenshotPreview.Empty -> null
                            ScreenshotPreview.Loading -> t("스크린샷에서 항목을 찾고 있어요.", "Looking for the setting in the screenshot.")
                            ScreenshotPreview.Unreadable -> t("이미지를 열지 못했어요. 다시 선택하거나 Android 설정에서 ‘$targetLabel’ 항목을 직접 찾아 주세요.",
                                "Couldn't open the image. Try selecting it again or look for “$targetLabel” in Android settings.")
                            is ScreenshotPreview.Ready -> when (current.match) {
                                is ScreenshotLabelMatch.Found -> t("표시한 위치를 확인하고 실제 Android 설정 화면에서 ‘$targetLabel’ 항목을 직접 선택해 주세요.",
                                    "Check the highlighted location, then select “$targetLabel” yourself in Android settings.")
                                ScreenshotLabelMatch.Ambiguous -> t("같은 이름의 항목이 여러 곳에서 보여요. Android 설정에서 ‘$targetLabel’ 항목을 직접 찾아 주세요.",
                                    "More than one line matches. Look for “$targetLabel” in Android settings.")
                                ScreenshotLabelMatch.NoMatch -> t("스크린샷에서 ‘$targetLabel’ 항목을 찾지 못했어요. 항목 이름이 보이는 Android 설정 화면을 다시 캡처해 보세요.",
                                    "Couldn't find “$targetLabel” in this screenshot. Try a screenshot that shows the setting name.")
                                null -> t("이 이미지에서 글자를 읽지 못했어요. Android 설정에서 ‘$targetLabel’ 항목을 직접 찾아 주세요.",
                                    "Couldn't read text in this image. Look for “$targetLabel” in Android settings.")
                            }
                        }
                    }
                    if (message != null) {
                        Text(
                            message,
                            Modifier.testTag("settings_screenshot_status").semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (current is ScreenshotPreview.Ready) {
                        ScreenshotImage(
                            current.bitmap,
                            (current.match as? ScreenshotLabelMatch.Found)?.bounds,
                            t("선택한 설정 스크린샷", "Selected settings screenshot")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenshotImage(bitmap: Bitmap, match: ScreenshotBounds?, description: String) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Box(Modifier.fillMaxWidth().height(380.dp).clipToBounds().background(MiraPalette.Ink)) {
        Image(
            image,
            contentDescription = description,
            modifier = Modifier.matchParentSize().testTag("settings_screenshot_image"),
            alignment = Alignment.Center,
            contentScale = ContentScale.Fit
        )
        if (match != null) {
            Canvas(Modifier.matchParentSize().testTag("settings_screenshot_highlight")) {
                val bounds = screenshotBoundsInPreview(
                    match, image.width, image.height, size.width.roundToInt(), size.height.roundToInt()
                ) ?: return@Canvas
                val corner = Offset(bounds.left, bounds.top)
                val extent = Size(bounds.right - bounds.left, bounds.bottom - bounds.top)
                drawRect(Color.Black, topLeft = corner, size = extent, style = Stroke(6.dp.toPx()))
                drawRect(Color(0xFFFFDA63), topLeft = corner, size = extent, style = Stroke(3.dp.toPx()))
            }
        }
    }
}
