package com.aislebyte.mira.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.ContextCompat
import com.aislebyte.mira.photos.QuizPhoto
import com.aislebyte.mira.photos.isTravelQuizScene
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.runInterruptible
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.aislebyte.mira.photos.MAX_QUIZ_QUESTIONS
import com.aislebyte.mira.photos.MAX_QUIZ_PHOTOS
import com.aislebyte.mira.photos.PersonPhotoGalleryAccess
import com.aislebyte.mira.photos.personPhotoGalleryAccess
import com.aislebyte.mira.photos.personPhotoGalleryPermissions
import com.aislebyte.mira.photos.prioritizedQuizGalleryPhotos
import com.aislebyte.mira.photos.isGeneralMemoryPhotoScene
import com.aislebyte.mira.photos.PhotoQuizRules
import com.aislebyte.mira.photos.QuizFocus
import com.aislebyte.mira.photos.QuizQuestion
import com.aislebyte.mira.photos.nearbyQuizPlace
import com.aislebyte.mira.photos.buildPhotoQuiz
import com.aislebyte.mira.photos.readQuizPhoto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val PREVIEW_EDGE = 480
private val inlineExecutor = Executor { it.run() }

internal data class PicturedQuestion(val question: QuizQuestion, val preview: Bitmap)
internal data class QuizRound(
    val questions: List<PicturedQuestion>,
    val unusable: Int,
    val overLimit: Int,
    val missingLocation: Int,
    val missingDate: Int,
    val requested: Int,
    val unmatchedLocation: Int = 0,
    val classificationTimedOut: Boolean = false,
)

private fun decodeQuizPreview(context: Context, uri: Uri): Bitmap? = try {
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val size = info.size
        val scale = minOf(1.0, PREVIEW_EDGE.toDouble() / maxOf(size.width, size.height))
        decoder.setTargetSize(maxOf(1, (size.width * scale).roundToInt()), maxOf(1, (size.height * scale).roundToInt()))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

internal suspend fun prepareQuiz(
    context: Context,
    selected: List<Uri>,
    overLimit: Int,
    includeLocation: Boolean,
    ko: Boolean,
    questionCount: Int = MAX_QUIZ_QUESTIONS,
    classificationTimeoutMs: Long = 15_000,
    rules: PhotoQuizRules = PhotoQuizRules(),
    allowGeneralPhotoFallback: Boolean = false,
    boundedGalleryScan: Boolean = false,
    scanBudgetMs: Long = if (boundedGalleryScan) 20_000 else 30_000,
    onProgress: (checked: Int, found: Int) -> Unit = { _, _ -> },
    classify: ((ImageLabeler, Bitmap) -> Task<Boolean>)? = null,
): QuizRound = withContext(Dispatchers.IO) {
    require(questionCount in 1..MAX_QUIZ_QUESTIONS)
    val previews = mutableMapOf<String, Bitmap>()
    val photos = mutableListOf<QuizPhoto>()
    val fallbackCandidates = mutableListOf<Pair<QuizPhoto, Bitmap>>()
    var examined = 0
    var timedOutPhotos = 0
    var classifiedAttempts = 0
    var unmatchedLocation = 0
    var classificationTimedOut = false
    val scanDeadline = android.os.SystemClock.elapsedRealtime() + scanBudgetMs
    var fallbackFilledAt: Int? = null
    fun remainingMs() = scanDeadline - android.os.SystemClock.elapsedRealtime()
    val options = ImageLabelerOptions.Builder().setConfidenceThreshold(0.55f).build()
    var retained: Set<Bitmap> = emptySet()
    try {
        ImageLabeling.getClient(options).use { labeler ->
            val candidates = selected.distinct().let { if (boundedGalleryScan) it.take(120) else it }
            for (uri in candidates) {
                ensureActive()
                if (photos.size >= questionCount || (boundedGalleryScan && fallbackFilledAt?.let { examined - it >= 24 } == true)) break
                if (remainingMs() <= 0L) {
                    classificationTimedOut = true
                    break
                }
                examined++
                onProgress(examined, photos.size)
                val photo = if (boundedGalleryScan) {
                    kotlinx.coroutines.withTimeoutOrNull(remainingMs().coerceAtLeast(1L)) { readQuizPhoto(context, uri, includeLocation) }
                } else readQuizPhoto(context, uri, includeLocation)
                if (photo == null) continue
                val hasLocation = includeLocation && photo.latitude != null && photo.longitude != null
                if (photo.date == null && !hasLocation) continue
                val bitmap = if (boundedGalleryScan) {
                    var decoded: Bitmap? = null
                    try {
                        kotlinx.coroutines.withTimeoutOrNull(remainingMs().coerceAtLeast(1L)) {
                            runInterruptible { decodeQuizPreview(context, uri).also { decoded = it } }
                        }?.also { decoded = null }
                    } finally {
                        decoded?.recycle()
                    }
                } else decodeQuizPreview(context, uri)
                if (bitmap == null) continue
                val perPhotoCap = if (classifiedAttempts == 0) 8_000L else 4_000L
                val timeout = if (boundedGalleryScan) minOf(classificationTimeoutMs, perPhotoCap, remainingMs().coerceAtLeast(1L))
                    else minOf(classificationTimeoutMs, remainingMs().coerceAtLeast(1L))
                classifiedAttempts++
                var pending: Task<*>? = null
                var keepPreview = false
                try {
                    var generalMemoryEligible = false
                    val scenic = try {
                        if (classify != null) {
                            val task = classify(labeler, bitmap)
                            pending = task
                            runInterruptible { Tasks.await(task, timeout, TimeUnit.MILLISECONDS) }
                        } else {
                            val task = labeler.process(InputImage.fromBitmap(bitmap, 0)).continueWith(inlineExecutor) { labels ->
                                labels.result.map { it.text to it.confidence }
                            }
                            pending = task
                            val extracted = runInterruptible { Tasks.await(task, timeout, TimeUnit.MILLISECONDS) }
                            if (isTravelQuizScene(extracted)) true else {
                                if (allowGeneralPhotoFallback && fallbackCandidates.size < questionCount &&
                                    isGeneralMemoryPhotoScene(extracted)) {
                                    generalMemoryEligible = true
                                }
                                false
                            }
                        }
                    } catch (_: TimeoutException) {
                        classificationTimedOut = true
                        timedOutPhotos++
                        if (!allowGeneralPhotoFallback) break
                        continue
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw CancellationException("Photo classification interrupted").apply { initCause(e) }
                    } catch (_: Exception) {
                        false
                    }
                    ensureActive()
                    if (!scenic) {
                        if (generalMemoryEligible) {
                            val usableLocation = !hasLocation || nearbyQuizPlace(photo) != null
                            if (usableLocation || photo.date != null) {
                                fallbackCandidates += photo to bitmap
                                keepPreview = true
                                if (fallbackFilledAt == null && photos.size + fallbackCandidates.size >= questionCount) fallbackFilledAt = examined
                            }
                        }
                        continue
                    }
                    if (hasLocation && nearbyQuizPlace(photo) == null) {
                        unmatchedLocation++
                        if (photo.date == null) continue
                    }
                    photos += photo
                    if (fallbackFilledAt == null && photos.size + fallbackCandidates.size >= questionCount) fallbackFilledAt = examined
                    previews[photo.id] = bitmap
                    keepPreview = true
                    onProgress(examined, photos.size)
                } finally {
                    if (!keepPreview) {
                        // ML Kit may still be reading the pixels after the coroutine stops waiting.
                        val task = pending
                        if (task == null || task.isComplete) bitmap.recycle()
                        else task.addOnCompleteListener(inlineExecutor) { bitmap.recycle() }
                    }
                }
            }
        }
        if (allowGeneralPhotoFallback && photos.size < questionCount) {
            val usedIds = photos.mapTo(mutableSetOf()) { it.id }
            for ((candidate, bitmap) in fallbackCandidates) {
                ensureActive()
                if (photos.size >= questionCount) break
                if (candidate.id in usedIds) continue
                val hasLocation = includeLocation && candidate.latitude != null && candidate.longitude != null
                if (hasLocation && nearbyQuizPlace(candidate) == null) {
                    unmatchedLocation++
                    if (candidate.date == null) continue
                }
                photos += candidate
                previews[candidate.id] = bitmap
                usedIds += candidate.id
                onProgress(examined, photos.size)
            }
        }
        val questions = buildPhotoQuiz(photos, ko, rules = rules).map { PicturedQuestion(it, previews.getValue(it.photo.id)) }
        QuizRound(
            questions = questions,
            requested = questionCount,
            unusable = (examined - questions.size - timedOutPhotos).coerceAtLeast(0),
            overLimit = overLimit,
            missingLocation = if (includeLocation) questions.count {
                it.question.photo.latitude == null || it.question.photo.longitude == null
            } else 0,
            unmatchedLocation = unmatchedLocation,
            classificationTimedOut = classificationTimedOut && (!boundedGalleryScan || questions.size < questionCount),
            missingDate = questions.count { it.question.photo.date == null },
        ).also { round -> retained = round.questions.mapTo(mutableSetOf()) { it.preview } }
    } finally {
        val prepared = previews.values.toSet() + fallbackCandidates.map { it.second }
        prepared.forEach { if (it !in retained) it.recycle() }
    }
}

// Private round data lives only in the room's memory until the dialog closes.
internal class PhotoQuizProgress(val initialCount: String = "5") {
    val rules = mutableStateOf<PhotoQuizRules?>(null)
    val round = mutableStateOf<QuizRound?>(null)
    val index = mutableIntStateOf(0)
    val picked = mutableStateOf<String?>(null)
    val score = mutableIntStateOf(0)
    val loading = mutableStateOf(false)
    val checkedCount = mutableIntStateOf(0)
    val foundCount = mutableIntStateOf(0)
    val notice = mutableStateOf("")
    var preparation: kotlinx.coroutines.Job? = null
}

@Composable
internal fun PhotoQuizPanel(t: MiraCopy, progress: PhotoQuizProgress, scope: kotlinx.coroutines.CoroutineScope, onClose: () -> Unit,
    suggestRules: (suspend () -> PhotoQuizRules?)? = null) {
    val context = LocalContext.current.applicationContext
    var round by progress.round
    var rules by progress.rules
    var requestingRules by remember(progress) { mutableStateOf(false) }
    var index by progress.index
    var picked by progress.picked
    var countText by rememberSaveable { mutableStateOf(progress.initialCount) }
    val questionCount = countText.toIntOrNull()?.takeIf { it in 1..MAX_QUIZ_QUESTIONS && countText.all { c -> c in '0'..'9' } }
    var score by progress.score
    var includeLocation by rememberSaveable { mutableStateOf(false) }
    var awaitingPermission by rememberSaveable { mutableStateOf(false) }
    var awaitingGallery by rememberSaveable { mutableStateOf(false) }
    var awaitingPicker by rememberSaveable { mutableStateOf(false) }
    var loading by progress.loading
    var checkedCount by progress.checkedCount
    var foundCount by progress.foundCount
    var notice by progress.notice

    if (requestingRules) LaunchedEffect(progress) {
        val proposal = try {
            kotlinx.coroutines.withTimeoutOrNull(15_000) { suggestRules?.invoke() }
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) { null }
        ensureActive()
        if (requestingRules) {
            if (proposal == null) notice = t("규칙을 받지 못했어요. 현재 규칙으로 계속할 수 있어요.",
                "Couldn't get new rules. You can play with the current rules.")
            else rules = proposal
            requestingRules = false
        }
    }

    val dateOnly = t("사진 위치 권한을 사용할 수 없어 촬영일로 퀴즈를 만들어요.",
        "Photo location access is unavailable. The quiz will use capture dates.")
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (awaitingPermission) {
            awaitingPermission = false
            includeLocation = granted
            notice = if (granted) "" else dateOnly
        }
    }
    fun startQuiz(
        overLimit: Int = 0,
        unreadableSelections: Int = 0,
        allowGeneralPhotoFallback: Boolean = false,
        boundedGalleryScan: Boolean = false,
        photos: suspend () -> List<Uri>,
    ) {
        val count = questionCount ?: return
        if (loading || requestingRules) return
        val roundRules = rules ?: PhotoQuizRules()
        if (notice != dateOnly) notice = ""
        val permitted = includeLocation && ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (includeLocation && !permitted) {
            includeLocation = false
            notice = dateOnly
        }
        checkedCount = 0
        foundCount = 0
        loading = true
        progress.preparation = scope.launch {
            try {
                val prepared = prepareQuiz(
                    context = context,
                    selected = photos(),
                    overLimit = overLimit,
                    includeLocation = permitted,
                    ko = t.ko,
                    questionCount = count,
                    rules = roundRules,
                    allowGeneralPhotoFallback = allowGeneralPhotoFallback,
                    boundedGalleryScan = boundedGalleryScan,
                    onProgress = { checked, found ->
                        checkedCount = checked
                        foundCount = found
                    },
                )
                round = prepared.copy(unusable = prepared.unusable + unreadableSelections)
                index = 0
                picked = null
                score = 0
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notice = t("사진을 읽을 수 없어요. 다른 사진을 선택하거나 다시 시도해 주세요.",
                    "Couldn't read the photos. Choose other photos or try again.")
            } finally {
                loading = false
            }
        }
    }

    fun startRandomQuiz() = startQuiz(allowGeneralPhotoFallback = true, boundedGalleryScan = true) { prioritizedQuizGalleryPhotos(context) }
    val galleryDenied = t("갤러리 접근을 허용하면 무작위로 풀 수 있어요. 사진을 직접 선택할 수도 있어요.",
        "Allow gallery access to play a random round. You can also choose photos yourself.")
    val galleryPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (awaitingGallery) {
            awaitingGallery = false
            if (personPhotoGalleryAccess(context) != PersonPhotoGalleryAccess.NONE) startRandomQuiz()
            else notice = galleryDenied
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (!awaitingPicker) return@rememberLauncherForActivityResult
        awaitingPicker = false
        val data = result.data
        if (result.resultCode != Activity.RESULT_OK || data == null) return@rememberLauncherForActivityResult
        val clip = data.clipData
        val count = clip?.itemCount ?: if (data.data == null) 0 else 1
        val uris = if (clip != null) {
            (0 until minOf(count, MAX_QUIZ_PHOTOS)).mapNotNull { clip.getItemAt(it).uri }
        } else listOfNotNull(data.data)
        startQuiz(
            overLimit = maxOf(0, count - MAX_QUIZ_PHOTOS),
            unreadableSelections = minOf(count, MAX_QUIZ_PHOTOS) - uris.size,
            allowGeneralPhotoFallback = true,
        ) { uris }
    }

    fun restart() {
        index = 0
        score = 0
        picked = null
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("내 사진 추억 퀴즈", "Photo memory quiz"), Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onClose, modifier = Modifier.testTag("quiz_close")) {
                        Text(t("닫기", "Close"))
                    }
                }
                val current = round
                key(current, index) {
                    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(remember { ScrollState(0) }),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (notice.isNotEmpty()) Text(notice, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        if (current == null) {
                            Text(t("여행 사진을 고르거나 갤러리에서 무작위로 찾아보세요. 기기에서 바다·산·유적지 같은 풍경을 찾아 최대 ${MAX_QUIZ_QUESTIONS}문제를 내요. 닫으면 사진 선택과 점수를 지워요.",
                                "Choose travel photos or let MIRA pick random ones from your gallery. On this device, MIRA looks for scenic shots—like beaches, mountains, and landmarks—for up to $MAX_QUIZ_QUESTIONS questions. Closing clears your selection and score."))
                            val controlsEnabled = !requestingRules && !loading && !awaitingPermission && !awaitingPicker && !awaitingGallery
                            OutlinedTextField(value = countText, onValueChange = { countText = it }, singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("quiz_question_count"), enabled = controlsEnabled,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                label = { Text(t("문제 수", "Number of questions")) },
                                isError = questionCount == null,
                                supportingText = { Text(t("1~${MAX_QUIZ_QUESTIONS} 사이의 숫자를 입력하세요.", "Enter a number from 1 to $MAX_QUIZ_QUESTIONS.")) })
                            Row(Modifier.fillMaxWidth().testTag("quiz_location")
                                .toggleable(value = includeLocation, enabled = controlsEnabled, role = Role.Checkbox) { enabled ->
                                    notice = ""
                                    if (!enabled) includeLocation = false
                                    else if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) ==
                                        PackageManager.PERMISSION_GRANTED) includeLocation = true
                                    else {
                                        awaitingPermission = true
                                        try {
                                            locationPermission.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
                                        } catch (_: Exception) {
                                            awaitingPermission = false
                                            includeLocation = false
                                            notice = dateOnly
                                        }
                                    }
                                }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Checkbox(includeLocation, onCheckedChange = null, enabled = controlsEnabled)
                                Text(t("촬영 위치 문제도 포함", "Include photo location questions"))
                            }
                            Text(t("사진에 저장된 위치로 가까운 지역을 기기에서 찾아요. 지역을 찾을 수 없으면 촬영일을 사용해요.",
                                "On this device, MIRA uses each photo's location to find a nearby place, or falls back to the date taken."),
                                style = MaterialTheme.typography.bodySmall)
                            Button(onClick = {
                                awaitingPicker = true
                                try {
                                    picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                                        addCategory(Intent.CATEGORY_OPENABLE)
                                        type = "image/*"
                                        putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                    })
                                } catch (_: Exception) {
                                    awaitingPicker = false
                                    notice = t("사진 선택기를 열 수 없어요.", "Couldn't open the photo picker.")
                                }
                            }, enabled = controlsEnabled && questionCount != null, modifier = Modifier.testTag("quiz_choose")) {
                                Text(t("사진 선택", "Choose photos"))
                            }
                            OutlinedButton(onClick = {
                                if (personPhotoGalleryAccess(context) != PersonPhotoGalleryAccess.NONE) startRandomQuiz()
                                else {
                                    awaitingGallery = true
                                    try {
                                        galleryPermission.launch(personPhotoGalleryPermissions())
                                    } catch (_: Exception) {
                                        awaitingGallery = false
                                        notice = galleryDenied
                                    }
                                }
                            }, enabled = controlsEnabled && questionCount != null, modifier = Modifier.testTag("quiz_random")) {
                                Text(t("허용한 갤러리에서 무작위로 풀기", "Play with random gallery photos"))
                            }
                            if (suggestRules != null) {
                                Text(t("Gemini는 문제 유형과 보기 수만 정해요. 사진, 촬영 정보, 정답, 점수는 기기에 남아요.",
                                    "Gemini can pick the question type and number of choices. Photos, capture details, answers and scores stay on this device."),
                                    style = MaterialTheme.typography.bodySmall)
                                rules?.let { rule ->
                                    val focus = when (rule.focus) {
                                        QuizFocus.DATE -> t("날짜 우선", "Dates first")
                                        QuizFocus.PLACE -> t("장소 우선", "Places first")
                                        QuizFocus.MIXED -> t("날짜와 장소", "Dates and places")
                                    }
                                    Text(t("$focus · 보기 ${rule.options}개", "$focus · ${rule.options} choices"),
                                        Modifier.testTag("quiz_active_rules"))
                                }
                                if (requestingRules) {
                                    TextButton({ requestingRules = false }, Modifier.testTag("quiz_cancel_rules")) {
                                        Text(t("규칙 요청 취소", "Cancel rule request"))
                                    }
                                } else {
                                    OutlinedButton({ notice = ""; requestingRules = true }, enabled = controlsEnabled,
                                        modifier = Modifier.testTag("quiz_request_rules")) {
                                        Text(t("Gemini에게 규칙 맡기기", "Let Gemini choose the rules"))
                                    }
                                    if (rules != null) TextButton({ rules = null; notice = "" }, enabled = controlsEnabled) {
                                        Text(t("기본 규칙 사용", "Use default rules"))
                                    }
                                }
                            }
                            if (loading) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                val targetCount = questionCount ?: MAX_QUIZ_QUESTIONS
                                Text(
                                    if (checkedCount > 0) t(
                                        "추억 사진을 찾고 있어요… (확인 ${checkedCount}장 · 후보 ${foundCount}/${targetCount})",
                                        "Finding photos for your quiz… ($checkedCount checked · $foundCount/$targetCount found)",
                                    ) else t("사진을 확인하고 있어요…", "Checking photos…"),
                                    modifier = Modifier.testTag("quiz_search_progress"),
                                )
                                TextButton(
                                    onClick = { progress.preparation?.cancel() },
                                    modifier = Modifier.testTag("quiz_cancel_search"),
                                ) {
                                    Text(t("검색 취소", "Cancel search"))
                                }
                            }
                        } else {
                            if (index == 0) {
                                val available = current.questions.size
                                if (current.classificationTimedOut) Text(t(
                                    "풍경 판별에 시간이 오래 걸려 여기서 멈췄어요. 확인을 마친 사진만 사용해요.",
                                    "Scenery detection timed out. Only photos already checked are included."))
                                if (available in 1 until current.requested) Text(t(
                                    "${current.requested}문제를 요청했어요. 조건에 맞는 사진이 ${available}장이라 ${available}문제로 시작해요.",
                                    "You requested ${current.requested} questions. This round has $available " +
                                        (if (available == 1) "question" else "questions") + " based on the matching photos found."),
                                    Modifier.testTag("quiz_short_round"))
                                if (current.overLimit > 0) Text(t("선택 순서에서 ${MAX_QUIZ_PHOTOS}장을 넘는 ${current.overLimit}장은 건너뛰었어요.",
                                    "Skipped ${if (current.overLimit == 1) "1 photo" else "${current.overLimit} photos"} beyond the $MAX_QUIZ_PHOTOS-photo limit."))
                                if (current.unusable > 0) Text(t("여행 풍경이나 촬영 정보를 확인할 수 없는 사진 ${current.unusable}장은 건너뛰었어요.",
                                    "Skipped ${if (current.unusable == 1) "1 photo" else "${current.unusable} photos"} without recognizable scenery or date/location info."))
                                if (current.unmatchedLocation > 0) Text(t(
                                    "사진 ${current.unmatchedLocation}장의 GPS 근처에서 저장된 지명을 찾지 못했어요. 이 사진은 촬영일이 있을 때만 날짜 문제로 사용해요.",
                                    "Couldn't match a nearby place for ${if (current.unmatchedLocation == 1) "1 photo" else "${current.unmatchedLocation} photos"}. ${if (current.unmatchedLocation == 1) "It" else "They"} can still be used for date questions if a date is available."),
                                    Modifier.testTag("quiz_unmatched_location"))
                                if (current.missingDate > 0) Text(t("촬영일을 읽을 수 없는 ${current.missingDate}장은 촬영 위치를 사용했어요.",
                                    "Used location instead for ${if (current.missingDate == 1) "1 photo" else "${current.missingDate} photos"} missing a date."))
                                if (current.missingLocation > 0) Text(t("촬영 위치를 읽을 수 없는 ${current.missingLocation}장은 촬영일을 사용했어요.",
                                    "Used the date instead for ${if (current.missingLocation == 1) "1 photo" else "${current.missingLocation} photos"} without location info."))
                            }
                            val item = current.questions.getOrNull(index)
                            if (item != null) {
                                val q = item.question
                                Text(t("${current.questions.size}문제 중 ${index + 1}번째", "Question ${index + 1} of ${current.questions.size}"),
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                                Image(item.preview.asImageBitmap(), t("문제 ${index + 1}의 선택한 사진", "Selected photo for question ${index + 1}"),
                                    Modifier.fillMaxWidth().height(156.dp))
                                Text(q.prompt, Modifier.testTag("quiz_prompt").semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                                q.choices.forEachIndexed { option, answer ->
                                    OutlinedButton(onClick = {
                                        if (picked == null) {
                                            picked = answer
                                            if (answer == q.answer) score++
                                        }
                                    }, enabled = picked == null, modifier = Modifier.fillMaxWidth().testTag("quiz_option_$option")) {
                                        Text(answer)
                                    }
                                }
                                if (picked != null) {
                                    val feedback = if (picked == q.answer) t("정답이에요!", "Correct!")
                                        else t("정답은 ${q.answer}입니다.", "The correct answer is ${q.answer}.")
                                    Text("$feedback ${q.explanation}", Modifier.testTag("quiz_feedback").semantics { liveRegion = LiveRegionMode.Polite })
                                    Button({
                                        if (picked != null) {
                                            picked = null
                                            index++
                                        }
                                    }, modifier = Modifier.testTag("quiz_next")) {
                                        Text(if (index == current.questions.lastIndex) t("결과 보기", "See results") else t("다음 문제", "Next question"))
                                    }
                                }
                            } else if (current.questions.isEmpty()) {
                                if (!current.classificationTimedOut) Text(t("이번 사진에서는 출제할 풍경을 찾지 못했어요. 촬영일이나 허용한 위치 정보가 있는 여행지·풍경 사진을 골라 주세요.",
                                    "No usable travel or landscape photos were found. Try photos that include a date or location."), Modifier.testTag("quiz_empty"))
                            } else {
                                Text(t("${current.questions.size}문제 중 ${score}개를 맞혔어요!", "You answered $score of ${current.questions.size} correctly!"),
                                    Modifier.testTag("quiz_result").semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                                Button(::restart, modifier = Modifier.testTag("quiz_restart")) { Text(t("같은 문제 다시 풀기", "Retry this round")) }
                            }
                            TextButton(onClick = {
                                round = null
                                includeLocation = false
                                notice = ""
                                restart()
                            }, modifier = Modifier.testTag("quiz_reselect")) { Text(t("새 퀴즈", "New quiz")) }
                        }
                    }
                }
            }
        }
    }
}
