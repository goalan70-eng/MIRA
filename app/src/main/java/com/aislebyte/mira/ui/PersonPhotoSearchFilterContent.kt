package com.aislebyte.mira.ui

import android.app.DatePickerDialog
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.aislebyte.mira.photos.PersonPhotoAlbum
import com.aislebyte.mira.photos.PersonPhotoSearchFilter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun PersonPhotoSearchFilterContent(
    draft: PersonPhotoSearchFilter,
    albums: List<PersonPhotoAlbum>?,
    albumAccess: Boolean,
    albumLoadFailed: Boolean,
    t: MiraCopy,
    onDraftChange: (PersonPhotoSearchFilter) -> Unit,
    onAlbumAccess: () -> Unit,
    onRetryAlbums: () -> Unit,
    onClose: () -> Unit,
    onApply: () -> Unit,
) {
    val activity = LocalActivity.current
    var albumMenu by remember { mutableStateOf(false) }

    fun pickDate(initial: LocalDate?, onPicked: (LocalDate) -> Unit) {
        if (activity == null) return
        val date = initial ?: LocalDate.now()
        val picker = DatePickerDialog(
            activity,
            { _, year, month, day -> onPicked(LocalDate.of(year, month + 1, day)) },
            date.year, date.monthValue - 1, date.dayOfMonth,
        )
        picker.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        picker.show()
    }

    Column {
        PanelHeader(t("사진 검색 범위", "Photo search scope"), "person_photo_filter_back", t, onClose)
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(t("촬영 기간", "Date taken"), style = MaterialTheme.typography.titleSmall)
            Text(
                t("촬영일이 없는 사진은 기기에 추가된 날짜를 사용해요.", "For photos without a capture date, MIRA uses the date they were added."),
                style = MaterialTheme.typography.bodySmall,
                color = MiraPalette.Muted,
            )
            OutlinedButton(
                onClick = { pickDate(draft.from ?: draft.through) { onDraftChange(draft.copy(from = it)) } },
                modifier = Modifier.fillMaxWidth().testTag("person_photo_filter_start"),
            ) {
                Text(draft.from?.let { t("시작", "From") + " · " + formatPersonPhotoDate(it, t) }
                    ?: t("시작일 선택", "Choose start date"))
            }
            OutlinedButton(
                onClick = { pickDate(draft.through ?: draft.from) { onDraftChange(draft.copy(through = it)) } },
                modifier = Modifier.fillMaxWidth().testTag("person_photo_filter_end"),
            ) {
                Text(draft.through?.let { t("종료", "Through") + " · " + formatPersonPhotoDate(it, t) }
                    ?: t("종료일 선택", "Choose end date"))
            }
            if (!draft.hasValidDates) {
                Text(t("종료일을 시작일 이후로 설정해 주세요.", "Set the end date on or after the start date."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (draft.from != null || draft.through != null) {
                TextButton(onClick = { onDraftChange(draft.copy(from = null, through = null)) }) {
                    Text(t("기간 제한 지우기", "Clear date limits"))
                }
            }

            Text(t("앨범", "Album"), style = MaterialTheme.typography.titleSmall)
            when {
                !albumAccess -> OutlinedButton(
                    onClick = onAlbumAccess,
                    modifier = Modifier.fillMaxWidth().testTag("person_photo_filter_album_access"),
                ) { Text(t("앨범을 보려면 사진 접근 허용", "Allow photo access to choose an album")) }
                albumLoadFailed -> OutlinedButton(onClick = onRetryAlbums, modifier = Modifier.fillMaxWidth()) {
                    Text(t("앨범 다시 불러오기", "Reload albums"))
                }
                albums == null -> Text(t("허용한 앨범 확인 중…", "Checking accessible albums…"),
                    style = MaterialTheme.typography.bodySmall, color = MiraPalette.Muted)
                else -> Box(Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { albumMenu = true },
                        modifier = Modifier.fillMaxWidth().testTag("person_photo_filter_album"),
                    ) { Text(draft.album?.name ?: t("모든 앨범", "All albums")) }
                    DropdownMenu(
                        expanded = albumMenu,
                        onDismissRequest = { albumMenu = false },
                        modifier = Modifier.heightIn(max = 300.dp),
                    ) {
                        DropdownMenuItem(
                            text = { Text(t("모든 앨범", "All albums")) },
                            onClick = {
                                albumMenu = false
                                onDraftChange(draft.copy(album = null))
                            },
                        )
                        for (album in albums) {
                            DropdownMenuItem(
                                text = { Text(album.name) },
                                onClick = {
                                    albumMenu = false
                                    onDraftChange(draft.copy(album = album))
                                },
                            )
                        }
                    }
                }
            }
        }
        Button(
            onClick = onApply,
            enabled = draft.hasValidDates,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)
                .testTag("person_photo_filter_apply"),
        ) { Text(t("검색 범위 적용", "Apply search scope")) }
    }
}

internal fun personPhotoScopeLabel(filter: PersonPhotoSearchFilter, t: MiraCopy): String {
    val from = filter.from?.let { formatPersonPhotoDate(it, t) }
    val through = filter.through?.let { formatPersonPhotoDate(it, t) }
    val dates = when {
        from != null && through != null -> "$from – $through"
        from != null -> t("$from 이후", "From $from")
        through != null -> t("${through}까지", "Through $through")
        else -> null
    }
    return listOfNotNull(dates, filter.album?.name).joinToString(" · ")
        .ifBlank { t("전체 갤러리", "All accessible photos") }
}

private fun formatPersonPhotoDate(date: LocalDate, t: MiraCopy): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(if (t.ko) Locale.KOREAN else Locale.ENGLISH))
