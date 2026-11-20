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
import com.aislebyte.mira.photos.MAX_QUIZ_CANDIDATES
import com.aislebyte.mira.photos.QuizPhoto
import com.aislebyte.mira.photos.isTravelQuizScene
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.aislebyte.mira.photos.MAX_QUIZ_PHOTOS
import com.aislebyte.mira.photos.PersonPhotoGalleryAccess
import com.aislebyte.mira.photos.personPhotoGalleryAccess
import com.aislebyte.mira.photos.personPhotoGalleryPermissions
import com.aislebyte.mira.photos.randomQuizPhotos
import com.aislebyte.mira.photos.QuizQuestion
import com.aislebyte.mira.photos.buildPhotoQuiz
import com.aislebyte.mira.photos.readQuizPhoto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val PREVIEW_EDGE = 480

internal data class PicturedQuestion(val question: QuizQuestion, val preview: Bitmap)
internal data class QuizRound(
    val questions: List<PicturedQuestion>,
    val unusable: Int,
    val overLimit: Int,
    val missingLocation: Int,
    val missingDate: Int,
)

internal suspend fun prepareQuiz(
    context: Context,
    selected: List<Uri>,
    overLimit: Int,
    includeLocation: Boolean,
    ko: Boolean,
): QuizRound = withContext(Dispatchers.IO) {
    val previews = mutableMapOf<String, Bitmap>()
    val photos = mutableListOf<QuizPhoto>()
    var examined = 0
    val options = ImageLabelerOptions.Builder().setConfidenceThreshold(0.60f).build()
    ImageLabeling.getClient(options).use { labeler ->
        for (uri in selected.distinct()) {
            ensureActive()
            if (photos.size >= MAX_QUIZ_PHOTOS) break
            examined++
            val photo = readQuizPhoto(context, uri, includeLocation) ?: continue
            val bitmap = try {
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
                continue
            }
            // One small image at a time, on the IO dispatcher, using the APK's bundled model.
            val labels = Tasks.await(labeler.process(InputImage.fromBitmap(bitmap, 0)))
            if (isTravelQuizScene(labels.map { it.text to it.confidence })) {
                photos += photo
                previews[photo.id] = bitmap
            } else {
                bitmap.recycle()
            }
        }
    }
    val questions = buildPhotoQuiz(photos, ko).map { PicturedQuestion(it, previews.getValue(it.photo.id)) }
    QuizRound(
        questions = questions,
        unusable = examined - questions.size,
        overLimit = overLimit,
        missingLocation = if (includeLocation) questions.count {
            it.question.photo.latitude == null || it.question.photo.longitude == null
        } else 0,
        missingDate = questions.count { it.question.photo.date == null },
    )
}

@Composable
internal fun PhotoQuizPanel(t: MiraCopy, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // URIs, metadata, answers and pixels belong only to this instance of the open dialog.
    var round by remember { mutableStateOf<QuizRound?>(null) }
    var index by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf<String?>(null) }
    var score by remember { mutableIntStateOf(0) }
    var includeLocation by remember { mutableStateOf(false) }
    var awaitingPermission by remember { mutableStateOf(false) }
    var awaitingGallery by remember { mutableStateOf(false) }
    var awaitingPicker by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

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
        photos: suspend () -> List<Uri>,
    ) {
        if (loading) return
        if (notice != dateOnly) notice = ""
        val permitted = includeLocation && ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (includeLocation && !permitted) {
            includeLocation = false
            notice = dateOnly
        }
        loading = true
        scope.launch {
            try {
                val prepared = prepareQuiz(context, photos(), overLimit, permitted, t.ko)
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

    fun startRandomQuiz() = startQuiz { randomQuizPhotos(context, MAX_QUIZ_CANDIDATES) }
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
                    Text(t("내 사진 퀴즈", "My photo quiz"), Modifier.weight(1f).semantics { heading() },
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
                            Text(t("여행 사진을 고르거나 갤러리에서 무작위로 찾아보세요. 기기에서 바다·산·유적지 같은 풍경을 찾아 최대 ${MAX_QUIZ_PHOTOS}문제를 내요. 닫으면 사진 선택과 점수를 지워요.",
                                "Choose travel photos or draw from your allowed gallery. MIRA looks for scenery such as beaches, mountains and landmarks on your device, for up to $MAX_QUIZ_PHOTOS questions. Closing clears the selection and score."))
                            val controlsEnabled = !loading && !awaitingPermission && !awaitingPicker && !awaitingGallery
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
                            Text(t("이 옵션을 켜면 선택한 사진의 원본에 기록된 GPS를 읽어요.",
                                "When enabled, MIRA reads GPS information embedded in the selected originals."),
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
                            }, enabled = controlsEnabled, modifier = Modifier.testTag("quiz_choose")) {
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
                            }, enabled = controlsEnabled, modifier = Modifier.testTag("quiz_random")) {
                                Text(t("허용한 갤러리에서 무작위로 풀기", "Play with random photos from allowed gallery"))
                            }
                            if (loading) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text(t("선택한 사진을 확인하고 있어요…", "Checking selected photos…"))
                            }
                        } else {
                            if (index == 0) {
                                if (current.overLimit > 0) Text(t("선택 순서에서 ${MAX_QUIZ_PHOTOS}장을 넘는 ${current.overLimit}장은 건너뛰었어요.",
                                    "Skipped ${current.overLimit} selections beyond the first $MAX_QUIZ_PHOTOS."))
                                if (current.unusable > 0) Text(t("여행 풍경이나 촬영 정보를 확인할 수 없는 사진 ${current.unusable}장은 건너뛰었어요.",
                                    "Skipped ${current.unusable} photos without recognizable scenery or readable capture information."))
                                if (current.missingDate > 0) Text(t("촬영일을 읽을 수 없는 ${current.missingDate}장은 촬영 위치를 사용했어요.",
                                    "Used photo locations for ${current.missingDate} photos with unavailable capture dates."))
                                if (current.missingLocation > 0) Text(t("촬영 위치를 읽을 수 없는 ${current.missingLocation}장은 촬영일을 사용했어요.",
                                    "Used capture dates for ${current.missingLocation} photos with unavailable location."))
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
                                        Text(if (index == current.questions.lastIndex) t("결과 보기", "See result") else t("다음 문제", "Next question"))
                                    }
                                }
                            } else if (current.questions.isEmpty()) {
                                Text(t("이번 사진에서는 출제할 풍경을 찾지 못했어요. 촬영일이나 허용한 위치 정보가 있는 여행지·풍경 사진을 골라 주세요.",
                                    "No qualifying scenes in this selection. Try travel or landscape photos with capture dates or permitted location data."), Modifier.testTag("quiz_empty"))
                            } else {
                                Text(t("${current.questions.size}문제 중 ${score}개를 맞혔어요!", "You answered $score of ${current.questions.size} correctly!"),
                                    Modifier.testTag("quiz_result").semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                                Button(::restart, modifier = Modifier.testTag("quiz_restart")) { Text(t("다시 풀기", "Play again")) }
                            }
                            TextButton(onClick = {
                                round = null
                                includeLocation = false
                                notice = ""
                                restart()
                            }, modifier = Modifier.testTag("quiz_reselect")) { Text(t("다른 사진 선택", "Choose different photos")) }
                        }
                    }
                }
            }
        }
    }
}
