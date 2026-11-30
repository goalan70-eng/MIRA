package com.aislebyte.mira.documents

import android.os.Build
import android.net.Uri
import android.view.View
import android.view.contentcapture.ContentCaptureManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.aislebyte.mira.ui.MiraPalette
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SecureDocumentPanel(
    ko: Boolean,
    initialDocument: Uri? = null,
    onInitialDocumentConsumed: () -> Unit = {},
    acceptedShare: Boolean = false,
    onClose: () -> Unit,
) {
    fun t(korean: String, english: String) = if (ko) korean else english
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<DocumentReviewResult?>(null) }
    var keyword by remember { mutableStateOf<String?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    val currentLoad = remember { DocumentLoad() }

    fun clearDocument() {
        currentLoad.job?.cancel()
        currentLoad.job = null
        result = null
        keyword = null
        reading = false
    }

    fun close() {
        selecting = false
        clearDocument()
        onClose()
    }

    fun startReview(uri: Uri, shared: Boolean = false) {
        clearDocument()
        reading = true
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                // The chooser result can arrive before the activity is RESUMED again.
                lifecycle.withResumed { Unit }
                result = reviewLocalDocument(context, uri, shared)
            } finally {
                if (currentLoad.job === coroutineContext[Job]) {
                    reading = false
                    currentLoad.job = null
                }
            }
        }
        currentLoad.job = job
        job.start()
    }

    val picker = rememberLauncherForActivityResult(ChooseLocalDocument()) { uri ->
        if (selecting) {
            selecting = false
            uri?.let { startReview(it) }
        }
    }
    LaunchedEffect(Unit) {
        initialDocument?.let { uri ->
            onInitialDocumentConsumed()
            startReview(uri, acceptedShare)
        }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) clearDocument()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            selecting = false
            clearDocument()
        }
    }

    val review = (result as? DocumentReviewResult.Ready)?.review
    val issue = (result as? DocumentReviewResult.Failure)?.issue
    val evidence = remember(review, keyword) { keyword?.let { review?.evidence(it) }.orEmpty() }
    Dialog(
        onDismissRequest = ::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        SuppressDocumentContentCapture()
        Surface(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 560.dp).fillMaxWidth().heightIn(max = 720.dp)
                .testTag("secure_document_panel"),
            shape = RoundedCornerShape(24.dp),
            color = MiraPalette.Panel,
            contentColor = MiraPalette.Text,
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        t("보안 문서 검토", "Secure document review"),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    TextButton(onClick = ::close, modifier = Modifier.testTag("secure_document_close")) {
                        Text(t("닫기", "Close"))
                    }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false).testTag("secure_document_body"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Text(
                            t(
                                "선택한 문서는 기기에서만 읽습니다. 화면을 벗어나면 검토 결과가 지워집니다.",
                                "MIRA reads the selected document only on this device. Leaving this screen clears the review.",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    item {
                        OutlinedButton(
                            enabled = !selecting && !reading,
                            modifier = Modifier.fillMaxWidth().testTag("secure_document_choose"),
                            onClick = {
                                clearDocument()
                                selecting = true
                                try {
                                    picker.launch(Unit)
                                } catch (_: Exception) {
                                    selecting = false
                                    result = DocumentReviewResult.Failure(DocumentIssue.UNAVAILABLE)
                                }
                            },
                        ) {
                            Text(if (review == null) t("기기 파일 선택", "Choose local file")
                                else t("다른 기기 파일 선택", "Choose another local file"))
                        }
                    }
                    if (reading) {
                        item {
                            Column(
                                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text(t("기기에서 문서를 읽는 중…", "Reading the document on this device…"))
                            }
                        }
                    }
                    if (issue != null) {
                        item {
                            Text(
                                issue.message(ko),
                                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    if (review == null && !reading) {
                        item {
                            Text(
                                if (Build.VERSION.SDK_INT >= 35) {
                                    t("PDF · 10 MiB / 60쪽까지 · 스캔 인식 최대 ${MAX_OCR_PAGES}쪽\nTXT · 256 KiB까지 (UTF-8, BOM이 있는 UTF-16)",
                                      "PDF · Up to 10 MiB and 60 pages · OCR for up to $MAX_OCR_PAGES pages\nTXT · Up to 256 KiB (UTF-8 or UTF-16 with BOM)")
                                } else {
                                    t("TXT · 256 KiB까지 (UTF-8, BOM이 있는 UTF-16)\nPDF는 Android 15 이상에서 읽을 수 있습니다.",
                                      "TXT · Up to 256 KiB (UTF-8 or UTF-16 with BOM)\nPDF requires Android 15 or later.")
                                },
                                color = MiraPalette.Muted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    if (review != null) {
                        item {
                            DocumentSectionHeading(t("원문 발췌 요약", "Key excerpts"))
                            val count = review.sourceCount
                            Text(
                                if (review.pdf) t("$count 쪽 검토", "${if (count == 1) "1 PDF page" else "$count PDF pages"} checked")
                                else t("$count 줄 검토", "${if (count == 1) "1 text line" else "$count text lines"} checked"),
                                color = MiraPalette.Muted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        items(review.summary) { quote -> SourceQuote(quote, review, ko) }
                        if (review.ocrPdfPages.isNotEmpty()) {
                            item {
                                Text(
                                    t("스캔에서 인식한 글자는 원본과 대조해 주세요.",
                                        "Check OCR text against the original."),
                                    color = MiraPalette.Muted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        if (review.unreadOcrPages.isNotEmpty()) {
                            item {
                                val locations = formatLocations(review.unreadOcrPages, true, ko)
                                Text(
                                    t("스캔 인식 미완료 · $locations", "OCR incomplete · $locations"),
                                    color = MiraPalette.Muted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        if (review.uncheckedImages) {
                            item {
                                Text(
                                    t("본문이 있는 페이지의 그림 속 글자는 확인하지 못했을 수 있어요. 원본을 확인해 주세요.",
                                        "Text inside images on text pages may have been skipped. Check the original."),
                                    color = MiraPalette.Muted,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.testTag("secure_document_unchecked_images"),
                                )
                            }
                        }
                        if (review.blankPdfPages.isNotEmpty()) {
                            item {
                                val locations = formatLocations(review.blankPdfPages, true, ko)
                                Text(
                                    t("텍스트 미검출 $locations", "No text found on $locations."),
                                    color = MiraPalette.Muted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        if (review.keywords.isNotEmpty()) {
                            item {
                                DocumentSectionHeading(t("근거 찾기", "Find in document"))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (term in review.keywords) {
                                        FilterChip(
                                            selected = keyword == term,
                                            onClick = { keyword = if (keyword == term) null else term },
                                            label = { Text(term, maxLines = 1) },
                                        )
                                    }
                                }
                            }
                            items(evidence) { quote -> SourceQuote(quote, review, ko) }
                        }
                        item {
                            DocumentSectionHeading(t("민감정보 징후", "Possible sensitive data"))
                            Text(
                                t("텍스트 형식으로 추정한 위치입니다. 실제 내용은 원문에서 확인해 주세요.",
                                  "These locations are based on text patterns. Check them against the original."),
                                color = MiraPalette.Muted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (review.indicators.isEmpty()) {
                            item {
                                Text(when {
                                    review.unreadOcrPages.isNotEmpty() -> t("읽은 텍스트에서 감지된 징후가 없어요. 미완료 페이지의 원본을 확인해 주세요.",
                                        "No sensitive-data patterns found in the reviewed text. Check the original pages marked incomplete.")
                                    review.uncheckedImages -> t("읽은 텍스트에서 감지된 징후가 없어요. 그림은 원본을 확인해 주세요.",
                                        "No sensitive-data patterns found in the reviewed text. Check images in the original.")
                                    else -> t("감지된 징후가 없습니다.", "No sensitive-data patterns found.")
                                })
                            }
                        }
                        items(review.indicators) { indicator ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(indicator.kind.title(ko), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    formatLocations(indicator.locations, review.pdf, ko),
                                    color = MiraPalette.Muted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private class DocumentLoad {
    var job: Job? = null
}

@Composable
private fun SuppressDocumentContentCapture() {
    val view = LocalView.current
    DisposableEffect(view) {
        // Compose can emit virtual text events directly to an inherited content capture session.
        val capture = view.context.getSystemService(ContentCaptureManager::class.java)
        val restoreCapture = capture?.isContentCaptureEnabled == true
        if (restoreCapture) capture.setContentCaptureEnabled(false)
        val oldCapture = view.importantForContentCapture
        val oldAutofill = view.importantForAutofill
        val oldTouchFilter = view.filterTouchesWhenObscured
        val wasSensitive = Build.VERSION.SDK_INT >= 34 && view.isAccessibilityDataSensitive
        view.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        view.filterTouchesWhenObscured = true
        if (Build.VERSION.SDK_INT >= 34) view.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
        onDispose {
            view.importantForContentCapture = oldCapture
            view.importantForAutofill = oldAutofill
            view.filterTouchesWhenObscured = oldTouchFilter
            if (restoreCapture) capture.setContentCaptureEnabled(true)
            if (Build.VERSION.SDK_INT >= 34) {
                view.setAccessibilityDataSensitive(
                    if (wasSensitive) View.ACCESSIBILITY_DATA_SENSITIVE_YES else View.ACCESSIBILITY_DATA_SENSITIVE_AUTO,
                )
            }
        }
    }
}

@Composable
private fun DocumentSectionHeading(title: String) {
    HorizontalDivider()
    Text(title, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun SourceQuote(quote: DocumentQuote, review: DocumentReview, ko: Boolean) {
    val location = formatLocations(listOf(quote.location), review.pdf, ko)
    val label = if (quote.location in review.ocrPdfPages) {
        location + if (ko) " · 스캔 인식" else " · OCR"
    } else {
        location
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            label,
            color = MiraPalette.Sage,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(quote.text, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun formatLocations(locations: List<Int>, pdf: Boolean, ko: Boolean): String {
    val numbers = locations.take(8).joinToString(", ")
    val source = if (ko) {
        if (pdf) "$numbers 쪽" else "$numbers 줄"
    } else {
        val unit = if (pdf) "page" else "line"
        val plural = if (locations.size == 1) "" else "s"
        "$unit$plural $numbers"
    }
    val extra = locations.size - 8
    return if (extra <= 0) source else "$source (+$extra)"
}

private fun DocumentIndicatorKind.title(ko: Boolean): String = when (this) {
    DocumentIndicatorKind.EMAIL -> if (ko) "이메일 주소" else "Email address"
    DocumentIndicatorKind.PHONE -> if (ko) "전화번호" else "Phone number"
    DocumentIndicatorKind.KOREAN_ID -> if (ko) "주민등록번호 형식" else "Korean ID number pattern"
    DocumentIndicatorKind.ACCOUNT -> if (ko) "계좌·카드번호" else "Account or card number"
    DocumentIndicatorKind.SECRET -> if (ko) "인증 정보" else "Credentials"
}

private fun DocumentIssue.message(ko: Boolean): String {
    fun t(korean: String, english: String) = if (ko) korean else english
    return when (this) {
        DocumentIssue.UNAVAILABLE -> t("문서 검토를 시작할 수 없습니다. 파일을 다시 선택해 주세요.", "Couldn't start document review. Choose the file again.")
        DocumentIssue.LOCAL_FILES_ONLY -> t(
            "MIRA의 ‘기기 파일 선택’에서 내부 저장소나 다운로드 폴더의 파일을 다시 선택해 주세요.",
            "Use “Choose local file” in MIRA to select the file from internal storage or Downloads.",
        )
        DocumentIssue.INVALID_FILE -> t("문서를 읽을 수 없습니다. 파일이 손상됐는지 확인해 주세요.", "Couldn't read the document. Check whether the file is damaged.")
        DocumentIssue.UNSUPPORTED_TEXT -> t("UTF-8 또는 BOM이 있는 UTF-16 텍스트 파일을 선택해 주세요.", "Choose a UTF-8 or UTF-16 (with BOM) text file.")
        DocumentIssue.UNSUPPORTED_PDF_VERSION -> t("PDF에서 텍스트를 읽으려면 Android 15 이상이 필요합니다.", "Reading text from PDFs requires Android 15 or later.")
        DocumentIssue.ENCRYPTED_PDF -> t("암호가 걸렸거나 암호화 표시가 있는 PDF는 검토할 수 없습니다.", "This PDF is password-protected or marked as encrypted.")
        DocumentIssue.NO_TEXT -> t("읽을 수 있는 텍스트를 찾지 못했습니다. 스캔의 글자가 선명한지 확인해 주세요.",
            "No readable text was found. Check that the text in the scan is clear.")
        DocumentIssue.OCR_UNAVAILABLE -> t(
            "스캔 인식을 완료할 수 없습니다. 더 짧거나 글자가 선명한 파일을 선택해 주세요.",
            "OCR couldn't finish. Try a shorter document or a clearer scan.",
        )
        DocumentIssue.FILE_LIMIT -> t("파일 크기가 한도를 초과합니다. PDF 10 MiB, TXT 256 KiB까지 지원합니다.",
            "The file exceeds the size limit of 10 MiB for PDF or 256 KiB for TXT.")
        DocumentIssue.PAGE_LIMIT -> t("60쪽 이하의 PDF를 선택해 주세요.", "Choose a PDF with 60 pages or fewer.")
        DocumentIssue.TEXT_LIMIT -> t("텍스트가 96,000자를 넘습니다. 검토할 범위가 더 짧은 파일을 선택해 주세요.",
            "The document has more than 96,000 characters. Choose a shorter file.")
        DocumentIssue.TIMED_OUT -> t("문서를 제시간에 읽지 못했어요. 다시 시도하거나 더 작은 파일을 선택해 주세요.",
            "The document took too long to read. Try again or choose a smaller file.")
    }
}