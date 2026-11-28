param(
    [string]$ProjectRoot = $PSScriptRoot,
    [switch]$AsJson,
    [switch]$Strict
)
$ErrorActionPreference = 'Stop'
$projectDirectory = (Resolve-Path -LiteralPath $ProjectRoot).ProviderPath
$checks = [System.Collections.Generic.List[object]]::new()
function Add-Check([string]$Id, [string]$Status, [string]$Detail, [bool]$Required = $true) {
    $checks.Add([pscustomobject]@{ id = $Id; status = $Status; detail = $Detail; required = $Required })
}
function Read-Report([string]$RelativePath) {
    $reportPath = Join-Path $projectDirectory $RelativePath
    if (!(Test-Path -LiteralPath $reportPath -PathType Leaf)) { return $null }
    try { return Get-Content -LiteralPath $reportPath -Raw | ConvertFrom-Json -ErrorAction Stop }
    catch { return $null } # Never echo file contents or parser errors containing credentials.
}
function Read-Field($Object, [string]$Path) {
    $value = $Object
    foreach ($name in $Path.Split('.')) {
        if ($null -eq $value -or $value -isnot [pscustomobject]) { return $null }
        $property = $value.PSObject.Properties[$name]
        if ($null -eq $property) { return $null }
        $value = $property.Value
    }
    return $value
}
function Has-Text($Value) { return ($Value -is [string]) -and ![string]::IsNullOrWhiteSpace($Value) }
function Is-True($Value) { return ($Value -is [bool]) -and $Value }
function Is-Integer($Value) { return ($Value -is [int]) -or ($Value -is [long]) }
function Is-PublicUrlShape($Value, [string]$Kind) {
    if (!(Has-Text $Value)) { return $false }
    $uri = $null
    if (![uri]::TryCreate($Value, [UriKind]::Absolute, [ref]$uri)) { return $false }
    if ($uri.Scheme -cne 'https' -or $uri.UserInfo -or !$uri.IsDefaultPort -or $uri.Fragment) { return $false }
    try { $query = [uri]::UnescapeDataString($uri.Query) } catch { return $false }
    if ($query -match '[?&][^&=]*(token|secret|password|credential|api.?key|auth)[^&=]*=') { return $false }
    $segments = @($uri.AbsolutePath.Trim('/').Split('/') | Where-Object { $_ })
    if ($Kind -eq 'repository') { return $uri.DnsSafeHost -in @('github.com','gitlab.com') -and $segments.Count -ge 2 }
    if ($Kind -eq 'video') {
        if ($uri.DnsSafeHost -eq 'youtu.be') { return $segments.Count -eq 1 -and $segments[0] -cmatch '^[A-Za-z0-9_-]{11}$' }
        if ($uri.DnsSafeHost -notin @('youtube.com','www.youtube.com')) { return $false }
        return ($uri.AbsolutePath -ceq '/watch' -and $query -cmatch '(?:^\?|&)v=[A-Za-z0-9_-]{11}(?:&|$)') -or
            ($uri.AbsolutePath -cmatch '^/(shorts|embed)/[A-Za-z0-9_-]{11}$')
    }
    return $true # Recommended build URL: shape only; public access is never inferred.
}

$manifest = Read-Report 'docs/submission-manifest.json'
$schema = Read-Field $manifest 'schema_version'
$validManifest = (Is-Integer $schema) -and $schema -eq 1 -and
    (Read-Field $manifest 'project_name') -ceq 'MIRA' -and (Read-Field $manifest 'platform') -ceq 'android'
if (!(Test-Path -LiteralPath (Join-Path $projectDirectory 'docs/submission-manifest.json'))) {
    Add-Check 'submission_manifest' 'MISSING' '제출 메타데이터 파일이 없습니다. docs/submission-manifest.json을 준비하세요.'
} elseif (!$validManifest) {
    Add-Check 'submission_manifest' 'INVALID' '제출 메타데이터 JSON 또는 schema_version/project_name/platform이 올바르지 않습니다.'
    $manifest = $null # Do not inspect untrusted fields from an invalid manifest.
} else { Add-Check 'submission_manifest' 'FORMAT_ONLY' 'MIRA Android 제출 메타데이터 형식을 확인했습니다. 참가 적격이나 공개 접근을 검증하지 않았습니다.' }

$configPath = Join-Path $projectDirectory 'app/google-services.json'
if (!(Test-Path -LiteralPath $configPath -PathType Leaf)) {
    Add-Check 'firebase_config' 'MISSING' 'Firebase Android 설정 파일이 없습니다. 콘솔에서 받은 파일을 로컬에 준비하세요.'
} else {
    $config = Read-Report 'app/google-services.json'
    $matchingClient = @((Read-Field $config 'client') | Where-Object {
        (Read-Field $_ 'client_info.android_client_info.package_name') -ceq 'com.aislebyte.mira'
    })
    $usableClient = @($matchingClient | Where-Object {
        (Has-Text (Read-Field $_ 'client_info.mobilesdk_app_id')) -and
            @((Read-Field $_ 'api_key') | Where-Object { Has-Text (Read-Field $_ 'current_key') }).Count -gt 0
    })
    if ((Has-Text (Read-Field $config 'project_info.project_id')) -and
        (Has-Text (Read-Field $config 'project_info.project_number')) -and $usableClient.Count -gt 0) {
        Add-Check 'firebase_config' 'FORMAT_ONLY' '앱 식별자와 필수 설정 필드를 확인했습니다. 실제 연결·권한·키 유효성은 검사하지 않았습니다.'
    } else {
        Add-Check 'firebase_config' 'INVALID' '설정 JSON을 읽지 못했거나 앱 식별자/필수 필드가 일치하지 않습니다.'
    }
}
$licenseFiles = @('LICENSE', 'LICENSE.txt', 'LICENSE.md', 'COPYING') | Where-Object { Test-Path -LiteralPath (Join-Path $projectDirectory $_) -PathType Leaf }
if (@($licenseFiles).Count -eq 0) {
    Add-Check 'project_license' 'MISSING' '루트 공개 라이선스가 없습니다. 권리자와 라이선스를 결정해야 합니다.'
} else {
    Add-Check 'project_license' 'REVIEW' '라이선스 파일이 있습니다. 권리자 승인·의존성 및 가중치 조건은 별도로 검토하세요.'
}
if ((Test-Path -LiteralPath (Join-Path $projectDirectory 'docs/SUBMISSION_EN.md')) -and
    (Test-Path -LiteralPath (Join-Path $projectDirectory 'docs/TESTING_EN.md'))) {
    $englishStatus = if (Is-True (Read-Field $manifest 'english_materials_reviewed')) { 'REVIEW' } else { 'DRAFT' }
    Add-Check 'english_materials' $englishStatus '영문 설명·설치/시험 자료가 있습니다. 실제 증거·내용과 영어 품질은 최종 검토가 필요합니다.'
} else { Add-Check 'english_materials' 'MISSING' '영문 설명 또는 설치/시험 안내가 없습니다.' }

$verification = Read-Report 'docs/verification-summary.json'
foreach ($item in @(
    @{ id = 'nano_inference'; value = (Read-Field $verification 'real_on_device_inference_verified'); detail = '지원 단말에서 Firebase AI Logic의 실제 Nano 4 실행·모델 확인 증거' },
    @{ id = 'cloud_inference'; value = (Read-Field $verification 'real_cloud_inference_verified'); detail = '별도 승인된 추상 서사의 실제 클라우드 모델 실행 증거' }
)) {
    $reported = ($item.value -is [bool]) -and $item.value
    Add-Check $item.id $(if ($reported) { 'REVIEW' } else { 'UNVERIFIED' }) ($item.detail + $(if ($reported) { ': 보고서의 성공 표시를 수동 검토해야 합니다.' } else { ': 아직 확인되지 않았습니다.' }))
}
$appCheck = Read-Field $verification 'app_check_runtime'
if ($null -eq $appCheck) { $appCheck = Read-Field $verification 'implementation_review.appcheck' }
$tokenExchangeVerified = Is-True (Read-Field $appCheck 'real_token_exchange_verified')
$serverEnforcementVerified = Is-True (Read-Field $appCheck 'server_enforcement_verified')
if ($tokenExchangeVerified -and $serverEnforcementVerified) {
    Add-Check 'app_check_runtime' 'REVIEW' '보고서에 App Check 성공 표시가 있습니다. 실제 토큰 교환·서버 적용 증거를 검토하세요.'
} elseif ($tokenExchangeVerified) {
    Add-Check 'app_check_runtime' 'UNVERIFIED' '토큰 교환 기록이 있습니다. Firebase AI Logic 서버 강제 적용은 아직 확인되지 않았습니다.'
} else {
    Add-Check 'app_check_runtime' 'UNVERIFIED' '실제 App Check 토큰 교환과 Firebase AI Logic 서버 강제 적용 증거를 확인하세요.'
}
$repository = Read-Field $manifest 'public_repository_url'
if ($null -eq $repository -or $repository -ceq '') { Add-Check 'public_repository' 'MISSING' '공개 GitHub/GitLab 저장소 URL이 없습니다.' }
elseif (!(Is-PublicUrlShape $repository 'repository')) { Add-Check 'public_repository' 'INVALID' '저장소 URL 형식·호스트·HTTPS 또는 자격정보 포함 여부를 확인하세요. 값은 출력하지 않습니다.' }
else { Add-Check 'public_repository' 'FORMAT_ONLY' 'GitHub/GitLab URL 형식만 확인했습니다. 실제 공개 접근·소스·라이선스는 수동 확인해야 합니다.' }
$video = Read-Field $manifest 'video_url'
$duration = Read-Field $manifest 'video_duration_seconds'
if ($null -eq $video -or $video -ceq '' -or $null -eq $duration) { Add-Check 'english_video' 'MISSING' '공개 YouTube 영상 URL과 영상 전체 길이(초)를 채우세요.' }
elseif (!(Is-PublicUrlShape $video 'video') -or !(Is-Integer $duration) -or $duration -le 0 -or $duration -gt 180) {
    Add-Check 'english_video' 'INVALID' 'YouTube 영상 URL과 1~180 사이의 정수 길이를 확인하세요. 비밀 값이 있는 URL은 허용하지 않습니다.'
} else { Add-Check 'english_video' 'FORMAT_ONLY' 'YouTube URL·기재 길이만 확인했습니다. 공개 여부·실제 길이·영어/자막·실제 추론 장면은 수동 확인해야 합니다.' }
$build = Read-Field $manifest 'testing_build_url'
if ($null -eq $build -or $build -ceq '') { Add-Check 'testing_build_url' 'MISSING' '배포된 시험 빌드 URL은 권장 사항입니다. 소스의 설치·실행 안내와 심사 접근 조건을 준비하세요.' $false }
elseif (!(Is-PublicUrlShape $build 'build')) { Add-Check 'testing_build_url' 'INVALID' '시험 빌드 URL은 비밀 값 없는 HTTPS 주소로 준비하세요. 실제 접근은 별도 확인합니다.' $false }
else { Add-Check 'testing_build_url' 'FORMAT_ONLY' '권장 시험 빌드 URL 형식만 확인했습니다. 다운로드·설치 가능성은 수동 확인해야 합니다.' $false }
if (Test-Path -LiteralPath (Join-Path $projectDirectory 'docs/BUILD_PERIOD_DISCLOSURE_EN.md')) {
    $disclosureStatus = if (Is-True (Read-Field $manifest 'existing_work_disclosure_reviewed')) { 'REVIEW' } else { 'DRAFT' }
    Add-Check 'existing_work_disclosure' $disclosureStatus '기존 작업·대회 기간 변경 요약 초안이 있습니다. 작성 시점·권리·포함 내역은 수동 검토해야 합니다.'
} else { Add-Check 'existing_work_disclosure' 'MISSING' '기존 작업과 대회 기간 중 변경 요약을 영문으로 준비하세요.' }
$auxiliaryRules = Read-Field $verification 'auxiliary_inference_rules'
if ((Is-True (Read-Field $auxiliaryRules 'organizer_confirmation_received')) -and
    (Is-True (Read-Field $auxiliaryRules 'covers_submitted_build')) -and
    (Has-Text (Read-Field $auxiliaryRules 'evidence_reference'))) {
    Add-Check 'speech_rules' 'REVIEW' '주최측 확인 기록이 있습니다. 실제 답변의 적용 범위와 제출 APK의 보조 추론 경로를 대조하세요.'
} else {
    Add-Check 'speech_rules' 'UNVERIFIED' 'Android STT/TTS·얼굴 탐지, ML Kit OCR·이미지 라벨링, OpenCV 얼굴 모델의 허용 범위는 주최측 확인이 남았습니다.'
}
$voice = Read-Report 'docs/korean-voice-results.json'
if ((Is-True (Read-Field $voice 'real_korean_stt_recognition_verified')) -and (Is-True (Read-Field $voice 'real_korean_tts_synthesis_verified')) -and
    ((Read-Field $voice 'android_instrumentation.tests') -eq 7) -and ((Read-Field $voice 'android_instrumentation.failures') -eq 0) -and
    ((Read-Field $voice 'android_instrumentation.errors') -eq 0) -and ((Read-Field $voice 'android_instrumentation.skipped') -eq 0)) {
    Add-Check 'korean_voice_evidence' 'RECORDED' '기존 한국어 오프라인 선택 계측 7/7 기록이 있습니다. 합성 PCM 인식이며 사람의 마이크·실제 Gemini 증거는 아닙니다.' $false
} else { Add-Check 'korean_voice_evidence' 'UNVERIFIED' '한국어 음성 검증 기록을 읽지 못했거나 성공 조건이 확인되지 않았습니다.' $false }

$report = [pscustomobject]@{
    generated_at = (Get-Date).ToString('o')
    inspection_only = $true
    network_accessed = $false
    contest_eligibility_confirmed = $false
    submission_deadline_kst = '2026-12-01T07:00:00+09:00'
    requires_action = @($checks | Where-Object { $_.required -and $_.status -ne 'RECORDED' }).Count
    recommended_action = @($checks | Where-Object { !$_.required -and $_.status -ne 'RECORDED' }).Count
    checks = $checks.ToArray()
}
if ($AsJson) { $report | ConvertTo-Json -Depth 8 }
else {
    Write-Output 'MIRA 제출 준비 점검 — 파일/기존 기록만 확인, 모델 호출·게시 없음'
    $checks | ForEach-Object { Write-Output ('[{0}] {1}: {2}' -f $_.status, $_.id, $_.detail) }
    Write-Output '이 결과는 참가 적격 판정 또는 실제 추론 검증이 아닙니다.'
}
if ($Strict -and $report.requires_action -gt 0) { exit 2 }
exit 0
