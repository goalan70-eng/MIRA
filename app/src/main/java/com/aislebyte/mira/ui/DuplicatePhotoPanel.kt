package com.aislebyte.mira.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.text.format.Formatter
import android.util.Size
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aislebyte.mira.photos.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

internal class DuplicatePhotoState {
    val scan = mutableStateOf<DuplicateScan?>(null)
    val selected = mutableStateOf(emptySet<Uri>())
    val review = mutableStateOf(false)
    val busy = mutableStateOf(false)
    val message = mutableStateOf("")
    var awaitingApproval = false
    var commit: Job? = null
}

@Composable
internal fun DuplicatePhotoPanel(t: MiraCopy, state: DuplicatePhotoState, retainedScope: CoroutineScope, onClose: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    var scan by state.scan
    var selected by state.selected
    var review by state.review
    var busy by state.busy
    var message by state.message

    fun search() {
        if (busy) return
        busy = true
        review = false
        selected = emptySet()
        scan = null
        message = t("원본 파일을 비교하고 있어요…", "Comparing original files…")
        scope.launch {
            try {
                scan = scanDuplicatePhotos(context)
                message = ""
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = t("사진을 읽지 못했어요. 권한을 확인한 뒤 다시 시도해 주세요.", "Couldn't read photos. Check access and retry.") }
            finally { busy = false }
        }
    }
    var permissionDenied by remember { mutableStateOf(false) }
    var metadataRequested by remember { mutableStateOf(false) }
    var galleryAccess by remember { mutableStateOf(personPhotoGalleryAccess(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                galleryAccess = personPhotoGalleryAccess(context)
                if (galleryAccess != PersonPhotoGalleryAccess.NONE &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    permissionDenied = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val metadata = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) search()
        else message = t("원본 비교 권한이 없어요. 읽을 수 있는 사진만 비교하려면 다시 누르세요.",
            "Access to original files was denied. Tap \"Compare photos\" again to scan only readable files.")
    }
    fun requestOriginalOrSearch() {
        if (!metadataRequested && ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION)
            != PackageManager.PERMISSION_GRANTED) {
            metadataRequested = true
            metadata.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
        } else search()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (personPhotoGalleryAccess(context) != PersonPhotoGalleryAccess.NONE) {
            permissionDenied = false
            requestOriginalOrSearch()
        }
        else {
            permissionDenied = true
            message = t("비교할 사진의 읽기 권한이 필요해요.", "Allow access to the photos you want to compare.")
        }
    }
    val changed = t("사진이 바뀌었거나 원본을 확인할 수 없어 이동을 중단했어요. 다시 비교해 주세요.",
        "A photo changed or couldn't be verified. The move was stopped. Scan again.")
    fun finishReview(status: String) {
        scan = null
        selected = emptySet()
        review = false
        busy = false
        message = status
    }
    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (!state.awaitingApproval) return@rememberLauncherForActivityResult
        state.awaitingApproval = false
        val reviewed = scan
        if (result.resultCode != Activity.RESULT_OK || reviewed == null) {
            busy = false
            message = t("취소했어요. 선택을 다시 확인할 수 있어요.", "Canceled. You can review your selection again.")
        } else {
            val copies = selected
            val application = context.applicationContext
            message = t("보관할 사진과 선택한 사본을 다시 확인하고 있어요…", "Checking kept and selected copies again…")
            state.commit = retainedScope.launch {
                try {
                    val moved = trashApprovedDuplicates(application, reviewed.groups, copies)
                    finishReview(if (moved) t("선택한 사본을 휴지통으로 옮겼어요.", "Selected copies moved to Trash.") else changed)
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { finishReview(changed) }
                finally { state.commit = null }
            }
        }
    }
    fun confirm() {
        val current = scan ?: return
        if (busy || !review || selected.isEmpty()) return
        val chosen = selected.toSet()
        busy = true
        scope.launch {
            try {
                val action = duplicateWriteRequest(context, current.groups, chosen)
                if (action == null) finishReview(changed)
                else {
                    state.awaitingApproval = true
                    trash.launch(IntentSenderRequest.Builder(action).build())
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                state.awaitingApproval = false
                message = t("Android 확인창을 열 수 없어요. 다시 시도해 주세요.", "Couldn't open the Android confirmation prompt. Try again.")
            } finally {
                if (!state.awaitingApproval && state.commit == null) busy = false
            }
        }
    }
    Dialog(onDismissRequest = { if (!busy || !review) onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false,
        dismissOnBackPress = !busy || !review, dismissOnClickOutside = !busy || !review,
        securePolicy = SecureFlagPolicy.SecureOn)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (review) t("이동할 사본 확인", "Review copies to move") else t("중복 사진 정리", "Duplicate photos"),
                    style = MaterialTheme.typography.titleLarge)
                Text(if (review) t("Android에서 선택한 사본의 수정을 허용하면, 보관할 사진을 다시 확인한 뒤 아래 사본만 휴지통으로 옮깁니다.",
                    "Approve the Android prompt to continue. MIRA will re-verify the photos you're keeping before moving only the listed copies to Trash.")
                    else t("허용한 갤러리에서 파일 내용이 완전히 같은 사진을 찾습니다. 각 묶음에서 한 장은 남겨 주세요.",
                        "Find identical files in your allowed photos. Keep at least one photo from each group."))
                if (!busy && !review && galleryAccess == PersonPhotoGalleryAccess.SELECTED) {
                    TextButton(onClick = { permission.launch(personPhotoGalleryPermissions()) }) {
                        Text(t("허용 사진 변경", "Change allowed photos"))
                    }
                }
                if (!busy && permissionDenied) {
                    TextButton(onClick = {
                        val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null))
                        try { context.startActivity(intent) } catch (_: android.content.ActivityNotFoundException) { }
                    }) { Text(t("앱 권한 설정", "App permissions")) }
                }
                if (message.isNotBlank()) Text(message)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                val result = scan
                LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("duplicate_list"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (result != null) {
                        if (!review) item {
                            Text(t("허용된 사진 ${result.visible}장 · 원본 비교 ${result.compared}장",
                                "${if (result.visible == 1) "1 allowed photo" else "${result.visible} allowed photos"} · ${if (result.compared == 1) "1 original read" else "${result.compared} originals read"}"))
                        }
                        if (result.groups.isEmpty()) item {
                            Text(if (result.visible < 2 || result.compared < 2 && result.unreadable > 0)
                                t("비교하려면 읽을 수 있는 사진이 두 장 이상 필요해요.",
                                    "At least two readable photos are needed for comparison.")
                            else t("비교한 사진에서 중복을 찾지 못했어요.", "No duplicates found among compared photos."))
                        }
                        if (!review && result.unreadable > 0) item {
                            Text(t("원본 비교를 건너뛴 사진 ${result.unreadable}장", "Skipped ${if (result.unreadable == 1) "1 photo" else "${result.unreadable} photos"} with unavailable originals"))
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                                Text(t("일부 원본은 Android의 사진 위치정보 권한이 필요합니다. MIRA는 위치를 추출하거나 저장하지 않아요.",
                                    "Android may require photo location permission to read original files. MIRA never extracts or stores location data."))
                                TextButton({
                                    val requiresSettings = permissionDenied && activity != null &&
                                        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_MEDIA_LOCATION)
                                    if (requiresSettings) {
                                        val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null))
                                        try { context.startActivity(intent) } catch (_: android.content.ActivityNotFoundException) { }
                                    } else {
                                        metadata.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
                                    }
                                }, enabled = !busy) {
                                    Text(t("원본 비교 권한 요청", "Allow original-file comparison"))
                                }
                            }
                        }
                        result.groups.forEachIndexed { index, group ->
                            val chosenCount = group.copies.count { it.source in selected }
                            val kept = group.copies.size - chosenCount
                            if (!review || chosenCount > 0) {
                                item(key = group.digest) {
                                    Text(t("묶음 ${index + 1} · ${kept}장 보관", "Group ${index + 1} · keeping $kept"),
                                        style = MaterialTheme.typography.titleMedium)
                                }
                                items(if (review) group.copies.filter { it.source in selected } else group.copies, key = { it.source.toString() }) { photo ->
                                    val checked = photo.source in selected
                                    val canChange = !busy && (checked || kept > 1 && selected.size < 2000)
                                    DuplicatePhotoRow(photo, checked, canChange, review, t) { choose ->
                                        if (choose) {
                                            if (selected.size < 2000 && group.copies.any { it.source != photo.source && it.source !in selected })
                                                selected = selected + photo.source
                                        } else selected = selected - photo.source
                                    }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({ if (review) review = false else onClose() }, enabled = !review || !busy) {
                        Text(if (review) t("뒤로", "Back") else t("닫기", "Close"))
                    }
                    if (review) Button(::confirm, enabled = !busy, modifier = Modifier.testTag("duplicate_trash")) {
                        Text(t("휴지통으로 이동", "Move to Trash"))
                    } else if (selected.isNotEmpty()) Button({ review = true }, enabled = !busy, modifier = Modifier.testTag("duplicate_review")) {
                        Text(t("${selected.size}장 확인", "Review ${selected.size}"))
                    } else Button({
                        if (personPhotoGalleryAccess(context) == PersonPhotoGalleryAccess.NONE)
                            permission.launch(personPhotoGalleryPermissions())
                        else requestOriginalOrSearch()
                    }, enabled = !busy, modifier = Modifier.testTag("duplicate_scan")) {
                        Text(if (result == null) t("사진 비교", "Compare photos") else t("다시 비교", "Scan again"))
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicatePhotoRow(photo: PersonPhotoMedia, checked: Boolean, enabled: Boolean, review: Boolean,
    t: MiraCopy, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val thumbnail by produceState<Bitmap?>(null, photo.source) {
        value = withContext(Dispatchers.IO) {
            try { context.contentResolver.loadThumbnail(photo.source, Size(120, 120), null) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
        }
    }
    val modifier = if (review) Modifier.testTag("duplicate_review_item") else Modifier.testTag("duplicate_copy")
        .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!review) Checkbox(checked, onCheckedChange = null, enabled = enabled)
        thumbnail?.let { Image(it.asImageBitmap(), null, Modifier.size(48.dp)) }
        Column {
            Text(photo.displayName ?: t("사진", "Photo"))
            val date = if (photo.addedSeconds > 0) DateFormat.getDateInstance().format(Date(photo.addedSeconds * 1000)) else null
            Text(listOfNotNull(photo.album?.name, date, Formatter.formatFileSize(context, photo.bytes)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
