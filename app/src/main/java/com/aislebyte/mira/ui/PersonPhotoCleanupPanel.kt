package com.aislebyte.mira.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withResumed
import com.aislebyte.mira.photos.LocalPersonPhotoMatcher
import com.aislebyte.mira.photos.PersonPhotoAlbum
import com.aislebyte.mira.photos.PersonPhotoGalleryAccess
import com.aislebyte.mira.photos.PersonPhotoMedia
import com.aislebyte.mira.photos.PersonPhotoSearchFilter
import com.aislebyte.mira.photos.ReferenceFace
import com.aislebyte.mira.photos.trashApprovedPersonPhotos
import com.aislebyte.mira.photos.createPersonPhotoGalleryTrashRequest
import com.aislebyte.mira.photos.listPersonPhotoGallery
import com.aislebyte.mira.photos.personPhotoGalleryAccess
import com.aislebyte.mira.photos.personPhotoGalleryPermissions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal data class PersonPhotoScanProgress(val compared: Int, val total: Int)

internal class PersonPhotoCleanupState {
    val faces = mutableStateOf<List<ReferenceFace>>(emptyList())
    val referenceIndex = mutableStateOf<Int?>(null)
    val referenceUri = mutableStateOf<Uri?>(null)
    val readingReference = mutableStateOf(false)
    val scanAfterReference = mutableStateOf(false)
    val progress = mutableStateOf<PersonPhotoScanProgress?>(null)
    val confirmingTrash = mutableStateOf(false)
    val selectionReview = mutableStateOf(false)
    val searchFilter = mutableStateOf(PersonPhotoSearchFilter())
    val filterDraft = mutableStateOf<PersonPhotoSearchFilter?>(null)
    val permissionDenied = mutableStateOf(false)
    val reviewed = mutableStateOf<List<PersonPhotoMedia>>(emptyList())
    val selected = mutableStateOf<Set<Uri>>(emptySet())
    val pending = mutableStateOf<Set<Uri>>(emptySet())
    val feedback = mutableStateOf<String?>(null)
    var work: Job? = null
}

@Composable
internal fun PersonPhotoCleanupPanel(
    ko: Boolean,
    editor: PersonPhotoCleanupState,
    scope: CoroutineScope,
    onClose: () -> Unit,
) {
    val t = MiraCopy(ko)
    val context = LocalContext.current.applicationContext
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val matcher = remember(context) { LocalPersonPhotoMatcher(context) }
    var galleryAccess by remember(context) { mutableStateOf(personPhotoGalleryAccess(context)) }
    var faces by editor.faces
    var referenceIndex by editor.referenceIndex
    var referenceUri by editor.referenceUri
    var readingReference by editor.readingReference
    var scanAfterReference by editor.scanAfterReference
    var progress by editor.progress
    var confirmingTrash by editor.confirmingTrash
    var selectionReview by editor.selectionReview
    var searchFilter by editor.searchFilter
    var filterDraft by editor.filterDraft
    var albums by remember { mutableStateOf<List<PersonPhotoAlbum>?>(null) }
    var albumLoadFailed by remember { mutableStateOf(false) }
    var albumRefresh by remember { mutableIntStateOf(0) }
    var permissionDenied by editor.permissionDenied
    var reviewed by editor.reviewed
    var selected by editor.selected
    var pending by editor.pending
    var feedback by editor.feedback

    fun close() {
        editor.work?.cancel()
        onClose()
    }

    val busy = readingReference || progress != null || confirmingTrash || pending.isNotEmpty()

    fun back() {
        when {
            filterDraft != null -> filterDraft = null
            selectionReview && !busy -> selectionReview = false
            !confirmingTrash && pending.isEmpty() -> close()
        }
    }

    fun clearFindings() {
        selectionReview = false
        reviewed = emptyList()
        selected = emptySet()
        feedback = null
    }

    fun showPermissionNeeded() {
        galleryAccess = personPhotoGalleryAccess(context)
        feedback = t("허용한 갤러리 사진에서만 찾을 수 있어요.", "MIRA can only search photos you give it access to.")
    }

    fun search() {
        val reference = referenceIndex?.let(faces::getOrNull) ?: return
        val source = referenceUri ?: return
        if (progress != null || confirmingTrash || pending.isNotEmpty()) return
        if (personPhotoGalleryAccess(context) == PersonPhotoGalleryAccess.NONE) {
            clearFindings()
            showPermissionNeeded()
            return
        }

        val filter = searchFilter
        clearFindings()
        progress = PersonPhotoScanProgress(0, 0)
        editor.work = scope.launch {
            try {
                val gallery = listPersonPhotoGallery(context, source, filter)
                if (gallery.isEmpty()) {
                    feedback = if (filter == PersonPhotoSearchFilter()) {
                        t("접근 가능한 갤러리에 비교할 사진이 없어요.", "There are no other photos in your allowed gallery.")
                    } else {
                        t("선택한 날짜와 앨범에 해당하는 사진이 없어요.", "No allowed photos match the selected dates and album.")
                    }
                    return@launch
                }
                val byUri = gallery.associateBy(PersonPhotoMedia::source)
                val total = byUri.size
                progress = PersonPhotoScanProgress(0, total)
                val report = matcher.search(reference, byUri.keys.toList()) { compared ->
                    progress = PersonPhotoScanProgress(compared, total)
                }
                reviewed = report.matches.mapNotNull { match -> byUri[match.uri]?.copy(highlight = match.highlight) }
                feedback = if (reviewed.isEmpty()) {
                    t("허용한 갤러리에서 닮은 얼굴 후보를 찾지 못했어요.", "No similar faces were found in your allowed gallery.")
                } else {
                    t("후보 ${reviewed.size}장을 찾았어요. 옮길 사진을 직접 선택해 주세요.",
                        "Found ${if (reviewed.size == 1) "1 match" else "${reviewed.size} matches"}. Choose the photos to move.")
                }
                if (report.unreadable > 0) {
                    feedback += t(" 비교하지 못한 사진 ${report.unreadable}장이 있어요.",
                        " ${if (report.unreadable == 1) "1 photo" else "${report.unreadable} photos"} couldn't be compared.")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                showPermissionNeeded()
            } catch (_: Exception) {
                feedback = t("갤러리 사진 비교를 완료하지 못했어요. 다시 시도해 주세요.",
                    "Couldn't finish comparing gallery photos. Try again.")
            } finally {
                progress = null
            }
        }
    }

    val galleryPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        galleryAccess = personPhotoGalleryAccess(context)
        permissionDenied = galleryAccess == PersonPhotoGalleryAccess.NONE
        if (permissionDenied) showPermissionNeeded()
        else if (filterDraft != null) albumRefresh++
        else search()
    }

    fun requestGalleryAccess() {
        clearFindings()
        val permissions = personPhotoGalleryPermissions()
        val requiresSettings = permissionDenied && activity != null &&
            permissions.none { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
        try {
            if (requiresSettings) {
                activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            } else {
                galleryPermission.launch(permissions)
            }
        } catch (_: ActivityNotFoundException) {
            showPermissionNeeded()
        } catch (_: SecurityException) {
            showPermissionNeeded()
        }
    }

    fun scanOrRequestAccess() {
        galleryAccess = personPhotoGalleryAccess(context)
        if (galleryAccess == PersonPhotoGalleryAccess.NONE) requestGalleryAccess() else search()
    }

    LaunchedEffect(scanAfterReference, lifecycle) {
        if (scanAfterReference) lifecycle.withResumed {
            scanAfterReference = false
            scanOrRequestAccess()
        }
    }

    val filterOpen = filterDraft != null
    LaunchedEffect(filterOpen, galleryAccess, albumRefresh, lifecycle) {
        if (filterOpen && galleryAccess != PersonPhotoGalleryAccess.NONE) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                albums = null
                albumLoadFailed = false
                try {
                    albums = listPersonPhotoGallery(context, null).mapNotNull(PersonPhotoMedia::album)
                        .distinctBy(PersonPhotoAlbum::key).sortedBy { it.name.lowercase() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    albumLoadFailed = true
                }
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        galleryAccess = personPhotoGalleryAccess(context)
        if (galleryAccess == PersonPhotoGalleryAccess.NONE && reviewed.isNotEmpty() && pending.isEmpty()) {
            clearFindings()
            showPermissionNeeded()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        albums = null
        if (activity?.isChangingConfigurations != true && pending.isEmpty() &&
            (readingReference || progress != null || confirmingTrash || reviewed.isNotEmpty())
        ) {
            editor.work?.cancel()
            clearFindings()
            feedback = t("갤러리 사진을 다시 검색할 수 있어요.", "You can search the gallery again.")
        }
    }

    val referencePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data?.takeIf { result.resultCode == Activity.RESULT_OK }
        if (uri != null) {
            faces = emptyList()
            referenceIndex = null
            referenceUri = uri
            clearFindings()
            readingReference = true
            editor.work = scope.launch {
                try {
                    faces = matcher.detect(uri)
                    if (faces.isEmpty()) {
                        feedback = t("비교할 수 있는 얼굴을 찾지 못했어요. 다른 기준 사진을 골라 주세요.",
                            "No usable face was found. Choose another reference photo.")
                    } else if (faces.size == 1) {
                        referenceIndex = 0
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    feedback = t("기준 사진에서 얼굴을 확인하지 못했어요.", "Could not detect a face in the reference photo.")
                } finally {
                    readingReference = false
                }
                scanAfterReference = referenceIndex != null
            }
        }
    }

    fun pickReferencePhoto() {
        try {
            referencePicker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
                putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            })
        } catch (_: ActivityNotFoundException) {
            feedback = t("기기에서 사진 선택기를 열 수 없어요.", "Could not open the photo picker.")
        } catch (_: SecurityException) {
            feedback = t("기기에서 사진 선택기를 열 수 없어요.", "Could not open the photo picker.")
        }
    }

    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val affected = pending
        if (affected.isEmpty()) return@rememberLauncherForActivityResult
        if (result.resultCode != Activity.RESULT_OK) {
            pending = emptySet()
            feedback = t("휴지통 이동이 취소됐어요.", "Moving photos to Trash was canceled.")
            return@rememberLauncherForActivityResult
        }
        val candidates = reviewed.filter { it.source in affected }
        editor.work = scope.launch {
            try {
                if (trashApprovedPersonPhotos(context, candidates, affected)) {
                    reviewed = reviewed.filterNot { it.source in affected }
                    selected = emptySet()
                    selectionReview = false
                    feedback = t("사진 ${affected.size}장을 휴지통으로 옮겼어요.", "Moved ${if (affected.size == 1) "1 photo" else "${affected.size} photos"} to Trash.")
                } else {
                    clearFindings()
                    feedback = t("사진이 바뀌었거나 접근할 수 없어요. 다시 검색해 주세요.", "Photos changed or became unavailable. Please scan again.")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                clearFindings()
                feedback = t("사진을 옮기지 못했어요. 다시 검색해 주세요.", "Couldn't move the photos. Please scan again.")
            } finally {
                pending = emptySet()
            }
        }
    }

    fun requestTrash() {
        if (busy || !selectionReview || selected.isEmpty()) return
        val chosen = selected
        val candidates = reviewed.filter { it.source in chosen }
        confirmingTrash = true
        editor.work = scope.launch {
            try {
                val request = createPersonPhotoGalleryTrashRequest(context, candidates, chosen)
                if (request == null) {
                    clearFindings()
                    feedback = t("선택한 사진을 확인할 수 없어요. 갤러리에서 다시 찾아 주세요.",
                        "Could not verify these photos. Search the gallery again.")
                    return@launch
                }
                pending = candidates.filter { it.source in chosen }.mapNotNull { it.trashUri }.toSet()
                trashLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IllegalStateException) {
                pending = emptySet()
                feedback = t("Android 확인창을 열지 못했어요.", "Could not open Android's confirmation screen.")
            } catch (_: SecurityException) {
                pending = emptySet()
                clearFindings()
                showPermissionNeeded()
            } finally {
                confirmingTrash = false
            }
        }
    }

    Dialog(
        onDismissRequest = ::back,
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Surface(
            modifier = Modifier.padding(16.dp).widthIn(max = 560.dp).fillMaxWidth().testTag("person_photo_cleanup"),
            color = MiraPalette.Panel,
            contentColor = MiraPalette.Text,
            shape = RoundedCornerShape(24.dp),
        ) {
            Column {
                val draft = filterDraft
                when {
                    draft != null -> PersonPhotoSearchFilterContent(
                        draft = draft,
                        albums = albums,
                        albumAccess = galleryAccess != PersonPhotoGalleryAccess.NONE,
                        albumLoadFailed = albumLoadFailed,
                        t = t,
                        onDraftChange = { filterDraft = it },
                        onAlbumAccess = ::requestGalleryAccess,
                        onRetryAlbums = { albumRefresh++ },
                        onClose = ::back,
                        onApply = {
                            filterDraft = null
                            if (searchFilter != draft) {
                                searchFilter = draft
                                clearFindings()
                                if (referenceIndex != null && galleryAccess != PersonPhotoGalleryAccess.NONE) search()
                            }
                        },
                    )
                    selectionReview -> PersonPhotoSelectionReview(
                        photos = reviewed.filter { it.source in selected },
                        feedback = feedback,
                        busy = busy,
                        t = t,
                        onBack = ::back,
                        onConfirm = ::requestTrash,
                    )
                    else -> {
                        PanelHeader(t("인물 사진 정리", "Review photos of a person"), "person_photo_close", t, ::back)
                        LazyColumn(
                            modifier = Modifier.weight(1f, fill = false).testTag("person_photo_body"),
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            item {
                                Text(
                                    t("기준 사진 한 장을 고르면 허용한 갤러리에서 같은 인물의 후보를 찾아요. 얼굴 비교는 이 기기에서 진행해요.",
                                        "Choose one reference photo to find similar faces in the gallery you allow. Comparison stays on this device."),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            item {
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = ::pickReferencePhoto,
                                    modifier = Modifier.fillMaxWidth().testTag("person_photo_reference"),
                                ) { Text(t("기준 사진 선택", "Choose reference photo")) }
                            }
                            item {
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = { filterDraft = searchFilter },
                                    modifier = Modifier.fillMaxWidth().testTag("person_photo_filter"),
                                ) {
                                    Text(t("검색 범위", "Search scope") + " · " + personPhotoScopeLabel(searchFilter, t))
                                }
                            }
                            if (readingReference) item {
                                Text(t("기준 사진에서 얼굴을 찾고 있어요…", "Finding faces in the reference photo…"),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            if (faces.size > 1) item {
                                Text(t("찾을 인물의 얼굴을 선택하세요.", "Choose the face to look for."),
                                    style = MaterialTheme.typography.bodySmall)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    itemsIndexed(faces) { index, face ->
                                        val shape = RoundedCornerShape(12.dp)
                                        Image(
                                            face.preview.asImageBitmap(),
                                            t("얼굴 ${index + 1}", "Face ${index + 1}"),
                                            Modifier.size(72.dp).clip(shape)
                                                .border(2.dp, if (index == referenceIndex) MiraPalette.Sage else MiraPalette.Line, shape)
                                                .selectable(selected = index == referenceIndex, enabled = !busy, role = Role.RadioButton) {
                                                    if (referenceIndex != index) {
                                                        referenceIndex = index
                                                        scanOrRequestAccess()
                                                    }
                                                },
                                            contentScale = ContentScale.Crop,
                                        )
                                    }
                                }
                            }
                            if (referenceIndex != null && !busy) {
                                if (galleryAccess != PersonPhotoGalleryAccess.FULL) item {
                                    OutlinedButton(onClick = ::requestGalleryAccess,
                                        modifier = Modifier.fillMaxWidth().testTag("person_photo_gallery")) {
                                        Text(if (galleryAccess == PersonPhotoGalleryAccess.SELECTED) {
                                            t("허용할 사진 변경", "Change allowed photos")
                                        } else {
                                            t("갤러리 접근 허용", "Allow gallery access")
                                        })
                                    }
                                }
                                if (galleryAccess != PersonPhotoGalleryAccess.NONE) item {
                                    OutlinedButton(onClick = ::search, modifier = Modifier.fillMaxWidth()) {
                                        Text(t("갤러리 다시 검색", "Search gallery again"))
                                    }
                                }
                            }
                            progress?.let { scan ->
                                item {
                                    Column(Modifier.testTag("person_photo_progress")) {
                                        if (scan.total == 0) {
                                            Text(t("허용한 갤러리를 확인하고 있어요…", "Checking the accessible gallery…"))
                                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                                        } else {
                                            Text(t("사진 비교 중 · ${scan.compared} / ${scan.total}",
                                                "Comparing photos · ${scan.compared} / ${scan.total}"),
                                                style = MaterialTheme.typography.bodySmall)
                                            LinearProgressIndicator(
                                                progress = { scan.compared.toFloat() / scan.total },
                                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            feedback?.let { message ->
                                item {
                                    Text(message, Modifier.testTag("person_photo_review_summary").semantics { liveRegion = LiveRegionMode.Polite },
                                        color = MiraPalette.Muted,
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            items(reviewed, key = { it.source.toString() }) { photo ->
                                val checked = photo.source in selected
                                PersonPhotoChoice(photo, checked, !busy, t) {
                                    if (it && selected.size >= 2000) {
                                        feedback = t("한 번에 최대 2,000장을 옮길 수 있어요.", "You can move up to 2,000 photos at once.")
                                    } else {
                                        selected = if (it) selected + photo.source else selected - photo.source
                                    }
                                }
                            }
                        }
                        Button(
                            enabled = !busy && selected.isNotEmpty(),
                            onClick = {
                                feedback = null
                                selectionReview = true
                            },
                            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
                                .testTag("person_photo_trash"),
                        ) {
                            Text(if (selected.isEmpty()) t("선택한 사진 검토", "Review selected photos")
                                else t("선택한 사진 ${selected.size}장 검토", "Review ${if (selected.size == 1) "1 selected photo" else "${selected.size} selected photos"}"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonPhotoSelectionReview(
    photos: List<PersonPhotoMedia>,
    feedback: String?,
    busy: Boolean,
    t: MiraCopy,
    onBack: () -> Unit,
    onConfirm: () -> Unit,
) {
    Column {
        PanelHeader(t("선택한 사진 확인", "Review selected photos"), "person_photo_review_back", t, onBack)
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false).testTag("person_photo_review_body"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    feedback ?: t(
                        "사진 ${photos.size}장을 선택했어요. 휴지통으로 옮기려면 Android 확인창에서 승인해 주세요.",
                        "${if (photos.size == 1) "1 photo" else "${photos.size} photos"} selected. Approve the Android prompt to move ${if (photos.size == 1) "it" else "them"} to Trash.",
                    ),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            items(photos, key = { it.source.toString() }) { photo ->
                PersonPhotoChoice(photo, checked = true, enabled = false, t = t)
            }
        }
        Button(
            enabled = !busy && photos.isNotEmpty(),
            onClick = onConfirm,
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
                .testTag("person_photo_review_trash"),
        ) {
            Text(t("사진 ${photos.size}장을 휴지통으로", "Move ${if (photos.size == 1) "1 photo" else "${photos.size} photos"} to Trash"))
        }
    }
}

@Composable
private fun PersonPhotoChoice(
    photo: PersonPhotoMedia,
    checked: Boolean,
    enabled: Boolean,
    t: MiraCopy,
    onChecked: ((Boolean) -> Unit)? = null,
) {
    val resolver = LocalContext.current.contentResolver
    var thumbnail by remember(photo.source) { mutableStateOf<Bitmap?>(null) }
    var previewLoaded by remember(photo.source) { mutableStateOf(false) }
    LaunchedEffect(photo.source) {
        thumbnail = try {
            decodePersonPhotoThumbnail(resolver, photo.source)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        previewLoaded = true
    }

    Surface(shape = RoundedCornerShape(14.dp), color = MiraPalette.Elevated) {
        Column(Modifier.fillMaxWidth()) {
            val bitmap = thumbnail
            if (bitmap != null) {
                Box(Modifier.fillMaxWidth().height(190.dp).clipToBounds()) {
                    Image(
                        bitmap.asImageBitmap(),
                        if (photo.highlight != null) t("일치 후보 얼굴이 표시된 사진", "Photo with the possible match marked")
                            else t("비교 결과 사진", "Candidate photo"),
                        Modifier.matchParentSize(),
                        contentScale = ContentScale.Fit,
                    )
                    photo.highlight?.let { face ->
                        Canvas(Modifier.matchParentSize().testTag("person_photo_match_highlight")) {
                            val frame = ScreenshotBounds(
                                face.left * bitmap.width, face.top * bitmap.height,
                                face.right * bitmap.width, face.bottom * bitmap.height,
                            )
                            val bounds = screenshotBoundsInPreview(
                                frame, bitmap.width, bitmap.height, size.width.roundToInt(), size.height.roundToInt(),
                            ) ?: return@Canvas
                            val corner = Offset(bounds.left, bounds.top)
                            val extent = Size(bounds.right - bounds.left, bounds.bottom - bounds.top)
                            drawRect(Color.Black, topLeft = corner, size = extent, style = Stroke(5.dp.toPx()))
                            drawRect(Color(0xFFFFDA63), topLeft = corner, size = extent, style = Stroke(2.dp.toPx()))
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
                    Text(if (previewLoaded) t("이 사진을 미리 볼 수 없어요.", "Couldn't preview this photo.")
                        else t("미리보기 확인 중", "Loading preview…"), color = MiraPalette.Muted,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            val canSelect = enabled && photo.trashUri != null && bitmap != null
            val row = if (onChecked == null) Modifier.testTag("person_photo_review_item") else {
                Modifier.testTag("person_photo_result")
                    .toggleable(checked, enabled = canSelect, role = Role.Checkbox, onValueChange = onChecked)
            }
            Row(
                row.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onChecked != null) Checkbox(checked, onCheckedChange = null, enabled = canSelect)
                Column {
                    photo.displayName?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted) }
                    if (onChecked != null) Text(t("이 사진 선택", "Select this photo"), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

private suspend fun decodePersonPhotoThumbnail(resolver: ContentResolver, uri: Uri): Bitmap =
    withContext(Dispatchers.IO) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            val scale = minOf(1f, 720f / maxOf(width, height))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
        }
    }
