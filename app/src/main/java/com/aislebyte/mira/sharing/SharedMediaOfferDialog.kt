package com.aislebyte.mira.sharing

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.aislebyte.mira.ui.MiraCopy

@Composable
internal fun SharedMediaOfferDialog(
    t: MiraCopy,
    offer: SharedMediaOffer,
    onOpen: (SharedFile) -> Unit,
    onClose: () -> Unit,
) {
    val file = offer.file
    AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.testTag("shared_media_offer"),
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(t("공유한 파일 열기", "Open shared file")) },
        text = {
            Text(if (offer.invalidText) t("일반 텍스트나 로그를 나누어 다시 공유해 주세요. 한 번에 최대 32,000자, UTF-8 기준 96,000바이트이며 줄바꿈·탭 외 제어문자는 지원하지 않아요.",
                "Share plain text or logs in chunks of up to 32,000 characters (96,000 UTF-8 bytes). Control characters other than line breaks and tabs aren't supported.") else when (file?.kind) {
                SharedKind.PHOTO -> t("이 이미지의 개인정보 가리기 편집기를 열까요?",
                    "Open the redaction editor for this image?")
                SharedKind.DOCUMENT -> t("이 파일을 기기 안에서 검토할까요?", "Review this file on this device?")
                null -> t("읽을 수 있는 이미지나 PDF·TXT 파일 한 개를 공유해 주세요. 앱에서 직접 선택할 수도 있어요.",
                    "Share one readable image, PDF, or TXT file. You can also select a file directly in MIRA.")
            })
        },
        confirmButton = {
            if (file != null) {
                TextButton(onClick = { onOpen(file) }, modifier = Modifier.testTag("shared_media_open")) {
                    Text(t("열기", "Open"))
                }
            } else TextButton(onClick = onClose) { Text(t("닫기", "Close")) }
        },
        dismissButton = {
            if (file != null) {
                TextButton(onClick = onClose, modifier = Modifier.testTag("shared_media_cancel")) {
                    Text(t("취소", "Cancel"))
                }
            }
        },
    )
}
