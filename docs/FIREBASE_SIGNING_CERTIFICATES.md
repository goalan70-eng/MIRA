# Firebase Android 등록용 서명 지문

2026-11-15 실제 `:app:signingReport`로 확인했습니다. 패키지명은 **com.aislebyte.mira**입니다. 아래는 현재 개발 APK의 **debug 인증서** 지문이며 키 파일·비밀번호·App Check 토큰이 아닙니다.

SHA-1:

```text
54:24:C1:CC:D1:00:60:2A:94:FB:B2:7B:F9:89:95:5C:1D:98:48:2F
```

SHA-256:

```text
39:DB:99:E7:37:0C:56:61:A0:D6:A7:86:C4:D0:A0:A2:76:F6:14:CF:E7:D6:D9:D1:22:E8:79:78:F0:89:C8:08
```

키를 바꾸거나 다른 개발 PC로 옮기면 `./dev.ps1 signatures`로 다시 확인하세요. 기존 서명 키는 이동·교체하지 않았습니다. 현재 release APK는 unsigned이므로 출시용 Play Integrity에 등록할 release/App Signing 인증서 지문은 아직 준비되지 않았습니다. debug 지문 등록만으로 release Play Integrity 설정이 완료되지는 않습니다.
