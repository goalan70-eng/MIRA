package com.aislebyte.mira.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import java.io.IOException

/** Only the temporary presentation uses this small grid. OCR receives the picked URI. */
@Composable
internal fun ChatPhotoPreview(uri: Uri, t: MiraCopy, terminal: Boolean) = key(uri, terminal) {
    val resolver = LocalContext.current.contentResolver
    var bitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(resolver, uri, terminal) {
        bitmap = try {
            decodeLocalImage(resolver, uri, maxEdge = if (terminal) 48 else 768).asImageBitmap()
        } catch (_: IOException) { null }
          catch (_: SecurityException) { null }
          catch (_: IllegalArgumentException) { null }
        failed = bitmap == null
    }
    val quality = if (terminal) FilterQuality.None else FilterQuality.Low
    val grid = bitmap
    val label = t("첨부 사진 미리보기", "Attached photo preview")
    Box(Modifier.padding(vertical = 4.dp).size(width = 88.dp, height = 60.dp)
        .clip(RoundedCornerShape(4.dp)).background(MiraPalette.Ink)
        .then(if (grid == null) Modifier else Modifier.testTag("terminal_photo_preview").clickable(role = Role.Button,
            onClickLabel = t("크게 보기", "Enlarge preview")) { expanded = true }),
        contentAlignment = Alignment.Center) {
        if (grid != null) Image(grid, label, Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit, filterQuality = quality)
        else if (failed) Text(t("미리보기 없음", "No preview"), style = MaterialTheme.typography.labelSmall,
            color = MiraPalette.Muted)
        else Icon(MiraIcons.Image, null, Modifier.size(18.dp), tint = MiraPalette.Muted)
    }
    if (expanded && grid != null) AlertDialog(onDismissRequest = { expanded = false },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(label) },
        text = {
            Image(grid, label, Modifier.fillMaxWidth().heightIn(max = 320.dp)
                .aspectRatio(grid.width.toFloat() / grid.height).testTag("terminal_photo_detail"),
                contentScale = ContentScale.Fit, filterQuality = quality)
        },
        confirmButton = { TextButton({ expanded = false }, modifier = Modifier.testTag("terminal_photo_close")) {
            Text(t("닫기", "Close"))
        } })
}
