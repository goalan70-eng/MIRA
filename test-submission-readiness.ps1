$ErrorActionPreference = 'Stop'
$checker = Join-Path $PSScriptRoot 'check-submission.ps1'
$fixtureParent = Join-Path $PSScriptRoot '.gradle'
$fixtureRoot = Join-Path $fixtureParent ('readiness-fixture-' + [guid]::NewGuid().ToString('N'))
$outcomes = [System.Collections.Generic.List[object]]::new()
$sentinel = 'SYNTHETIC_SECRET_DO_NOT_ECHO'
New-Item -ItemType Directory -Path (Join-Path $fixtureRoot 'app'), (Join-Path $fixtureRoot 'docs') -Force | Out-Null
function Inspect-Fixture([switch]$StrictEnvironment) {
    if ($StrictEnvironment) {
        $raw = (& { Set-StrictMode -Version Latest; & $checker -ProjectRoot $fixtureRoot -AsJson } | Out-String)
    } else { $raw = (& $checker -ProjectRoot $fixtureRoot -AsJson | Out-String) }
    if ($raw.Contains($sentinel)) { throw 'Fixture value was disclosed' }
    $parsed = $raw | ConvertFrom-Json
    if ($parsed.contest_eligibility_confirmed -or $parsed.network_accessed) { throw 'Read-only contract violated' }
    return $parsed
}
function Assert-Status($Report, [string]$Id, [string]$Expected) {
    $found = @($Report.checks | Where-Object { $_.id -eq $Id })
    if ($found.Count -ne 1 -or $found[0].status -ne $Expected) { throw ('Unexpected status for ' + $Id) }
}
function Record-Case([string]$Name, [scriptblock]$Action) {
    try { & $Action; $outcomes.Add([pscustomobject]@{ case = $Name; passed = $true }) }
    catch { $outcomes.Add([pscustomobject]@{ case = $Name; passed = $false; error_type = $_.Exception.GetType().Name }) }
}
function Save-Fixture([string]$Path, $Value) {
    $Value | ConvertTo-Json -Depth 15 | Set-Content -LiteralPath (Join-Path $fixtureRoot $Path) -Encoding UTF8
}
try {
    Record-Case 'missing_config_and_reports' { Assert-Status (Inspect-Fixture) 'firebase_config' 'MISSING' }
    Record-Case 'strict_missing_reports' { Assert-Status (Inspect-Fixture -StrictEnvironment) 'nano_inference' 'UNVERIFIED' }
    Set-Content -LiteralPath (Join-Path $fixtureRoot 'app/google-services.json') -Value ('{bad_json:' + $sentinel) -Encoding UTF8
    Record-Case 'malformed_config_redacted' { Assert-Status (Inspect-Fixture) 'firebase_config' 'INVALID' }
    Record-Case 'strict_malformed_config' { Assert-Status (Inspect-Fixture -StrictEnvironment) 'firebase_config' 'INVALID' }
    $fakeConfig = @{ project_info = @{ project_id = 'fixture'; project_number = '123' }; client = @(@{
        client_info = @{ mobilesdk_app_id = 'fixture'; android_client_info = @{ package_name = 'wrong.fixture' } }
        api_key = @(@{ current_key = $sentinel })
    }) }
    Save-Fixture 'app/google-services.json' $fakeConfig
    Record-Case 'wrong_package_redacted' { Assert-Status (Inspect-Fixture) 'firebase_config' 'INVALID' }
    $fakeConfig.client[0].client_info.android_client_info.package_name = 'Com.Aislebyte.Mira'
    Save-Fixture 'app/google-services.json' $fakeConfig
    Record-Case 'package_case_is_exact' { Assert-Status (Inspect-Fixture) 'firebase_config' 'INVALID' }
    $fakeConfig.client[0].client_info.android_client_info.package_name = 'com.aislebyte.mira'
    Save-Fixture 'app/google-services.json' $fakeConfig
    Record-Case 'valid_config_format_only' { Assert-Status (Inspect-Fixture) 'firebase_config' 'FORMAT_ONLY' }
    Save-Fixture 'docs/verification-summary.json' @{ real_on_device_inference_verified = 'true'; real_cloud_inference_verified = $false }
    Record-Case 'typed_evidence_not_coerced' { Assert-Status (Inspect-Fixture) 'nano_inference' 'UNVERIFIED' }
    Record-Case 'strict_partial_reports' { Assert-Status (Inspect-Fixture -StrictEnvironment) 'app_check_runtime' 'UNVERIFIED' }
    Save-Fixture 'docs/verification-summary.json' @{ real_on_device_inference_verified = $true; real_cloud_inference_verified = $true }
    Record-Case 'reported_success_requires_review' { Assert-Status (Inspect-Fixture) 'nano_inference' 'REVIEW' }
    Record-Case 'default_exit_code_after_nonzero_child' {
        $childShell = Join-Path $PSHOME 'pwsh.exe'
        if (!(Test-Path -LiteralPath $childShell)) { $childShell = Join-Path $PSHOME 'powershell.exe' }
        & $childShell -NoProfile -Command 'exit 9'
        $null = Inspect-Fixture
        if ($LASTEXITCODE -ne 0) { throw 'Inspection inherited an unrelated process exit code' }
    }
    Record-Case 'strict_exit_code' {
        $childShell = Join-Path $PSHOME 'pwsh.exe'
        if (!(Test-Path -LiteralPath $childShell)) { $childShell = Join-Path $PSHOME 'powershell.exe' }
        $raw = (& $childShell -NoProfile -File $checker -ProjectRoot $fixtureRoot -AsJson -Strict | Out-String)
        if ($LASTEXITCODE -ne 2 -or $raw.Contains($sentinel)) { throw 'Strict-mode exit/redaction contract violated' }
    }
    Record-Case 'missing_submission_manifest' { Assert-Status (Inspect-Fixture) 'submission_manifest' 'MISSING' }
    Set-Content -LiteralPath (Join-Path $fixtureRoot 'docs/submission-manifest.json') -Value ('{bad:' + $sentinel) -Encoding UTF8
    Record-Case 'malformed_manifest_redacted' { Assert-Status (Inspect-Fixture -StrictEnvironment) 'submission_manifest' 'INVALID' }
    $manifest = @{ schema_version=1;project_name='MIRA';platform='android';public_repository_url=$null;video_url=$null;video_duration_seconds=$null;testing_build_url=$null;english_materials_reviewed=$false;existing_work_disclosure_reviewed=$false }
    Save-Fixture 'docs/submission-manifest.json' $manifest
    Record-Case 'manifest_missing_assets_is_not_ready' {
        $report=Inspect-Fixture -StrictEnvironment
        Assert-Status $report 'submission_manifest' 'FORMAT_ONLY'
        Assert-Status $report 'public_repository' 'MISSING'
        Assert-Status $report 'english_video' 'MISSING'
        if ($report.requires_action -eq 0) { throw 'Missing assets were accepted' }
    }
    $manifest.schema_version='1'; Save-Fixture 'docs/submission-manifest.json' $manifest
    Record-Case 'manifest_schema_is_typed' { Assert-Status (Inspect-Fixture) 'submission_manifest' 'INVALID' }
    $manifest.schema_version=1; $manifest.public_repository_url='https://github.com/mira-fixture/fixture'; Save-Fixture 'docs/submission-manifest.json' $manifest
    Record-Case 'repository_url_is_only_shape_checked' { Assert-Status (Inspect-Fixture) 'public_repository' 'FORMAT_ONLY' }
    $manifest.public_repository_url='https://github.com.evil.invalid/mira/fixture'; Save-Fixture 'docs/submission-manifest.json' $manifest
    Record-Case 'lookalike_repository_domain_rejected' { Assert-Status (Inspect-Fixture) 'public_repository' 'INVALID' }
    $manifest.public_repository_url='https://'+$sentinel+'@github.com/mira/fixture'; Save-Fixture 'docs/submission-manifest.json' $manifest
    Record-Case 'credential_url_is_redacted_and_rejected' { Assert-Status (Inspect-Fixture) 'public_repository' 'INVALID' }
    $manifest.public_repository_url='http://github.com/mira/fixture'; Save-Fixture 'docs/submission-manifest.json' $manifest
    Record-Case 'non_https_repository_rejected' { Assert-Status (Inspect-Fixture) 'public_repository' 'INVALID' }
    $manifest.public_repository_url=$null; $manifest.video_url='https://www.youtube.com/watch?v=abcdefghijk'; $manifest.video_duration_seconds=180
    Save-Fixture 'docs/submission-manifest.json' $manifest
    Record-Case 'three_minute_video_is_only_shape_checked' { Assert-Status (Inspect-Fixture) 'english_video' 'FORMAT_ONLY' }
    $manifest.video_duration_seconds=181; Save-Fixture 'docs/submission-manifest.json' $manifest
    Record-Case 'overlong_video_rejected' { Assert-Status (Inspect-Fixture) 'english_video' 'INVALID' }
    $manifest.video_duration_seconds='179'; Save-Fixture 'docs/submission-manifest.json' $manifest
    Record-Case 'video_duration_is_not_coerced_from_text' { Assert-Status (Inspect-Fixture) 'english_video' 'INVALID' }
    $manifest.video_duration_seconds=0; Save-Fixture 'docs/submission-manifest.json' $manifest
    Record-Case 'zero_duration_rejected' { Assert-Status (Inspect-Fixture) 'english_video' 'INVALID' }
    $manifest.video_duration_seconds=170; $manifest.video_url='https://www.youtube.com/'; Save-Fixture 'docs/submission-manifest.json' $manifest
    Record-Case 'youtube_homepage_is_not_a_video' { Assert-Status (Inspect-Fixture) 'english_video' 'INVALID' }
    $manifest.video_url='https://youtu.be/abcdefghijk?token='+$sentinel; Save-Fixture 'docs/submission-manifest.json' $manifest
    Record-Case 'video_secret_query_is_redacted_and_rejected' { Assert-Status (Inspect-Fixture) 'english_video' 'INVALID' }
    $manifest.video_url=$null; Save-Fixture 'docs/submission-manifest.json' $manifest
    Record-Case 'existing_work_disclosure_is_required' { Assert-Status (Inspect-Fixture) 'existing_work_disclosure' 'MISSING' }
    Save-Fixture 'docs/verification-summary.json' @{ app_check_runtime=@{real_token_exchange_verified='true';server_enforcement_verified='true'};implementation_review=@{appcheck=@{real_token_exchange_verified='true';server_enforcement_verified='true'}} }
    Record-Case 'app_check_claims_require_booleans' { Assert-Status (Inspect-Fixture) 'app_check_runtime' 'UNVERIFIED' }
    Save-Fixture 'docs/verification-summary.json' @{ app_check_runtime=@{real_token_exchange_verified=$true;server_enforcement_verified=$true} }
    Record-Case 'canonical_app_check_evidence_requires_review' { Assert-Status (Inspect-Fixture) 'app_check_runtime' 'REVIEW' }
    $auxiliaryRules = @{ organizer_confirmation_received=$true; covers_submitted_build=$false; evidence_reference=$sentinel }
    Save-Fixture 'docs/verification-summary.json' @{ auxiliary_inference_rules=$auxiliaryRules }
    Record-Case 'auxiliary_rules_partial_scope_is_unverified' { Assert-Status (Inspect-Fixture) 'speech_rules' 'UNVERIFIED' }
    $auxiliaryRules.covers_submitted_build=$true
    $auxiliaryRules.organizer_confirmation_received='true'
    Save-Fixture 'docs/verification-summary.json' @{ auxiliary_inference_rules=$auxiliaryRules }
    Record-Case 'auxiliary_rules_require_typed_confirmation' { Assert-Status (Inspect-Fixture) 'speech_rules' 'UNVERIFIED' }
    $auxiliaryRules.organizer_confirmation_received=$true
    Save-Fixture 'docs/verification-summary.json' @{ auxiliary_inference_rules=$auxiliaryRules }
    Record-Case 'auxiliary_rules_evidence_requires_manual_review' { Assert-Status (Inspect-Fixture) 'speech_rules' 'REVIEW' }
    Save-Fixture 'docs/korean-voice-results.json' @{real_korean_stt_recognition_verified='true';real_korean_tts_synthesis_verified='true';android_instrumentation=@{tests=7;failures=0;errors=0;skipped=0}}
    Record-Case 'voice_evidence_flags_require_booleans' { Assert-Status (Inspect-Fixture) 'korean_voice_evidence' 'UNVERIFIED' }
    Record-Case 'hosted_build_url_is_recommended' {
        $check=@((Inspect-Fixture).checks | Where-Object { $_.id -eq 'testing_build_url' })
        if ($check.Count -ne 1 -or $check[0].required -ne $false) { throw 'Hosted URL was made mandatory' }
    }
    $failures = @($outcomes | Where-Object { !$_.passed }).Count
    [pscustomobject]@{ tests = $outcomes.Count; failures = $failures; cases = $outcomes.ToArray() } | ConvertTo-Json -Depth 8
    if ($failures -gt 0) { exit 1 }
    exit 0
} finally {
    $resolvedFixture = (Resolve-Path -LiteralPath $fixtureRoot).ProviderPath
    $resolvedParent = (Resolve-Path -LiteralPath $fixtureParent).ProviderPath.TrimEnd('\') + '\'
    if (!$resolvedFixture.StartsWith($resolvedParent, [StringComparison]::OrdinalIgnoreCase) -or
        !(Split-Path -Leaf $resolvedFixture).StartsWith('readiness-fixture-')) { throw 'Unexpected fixture path; cleanup stopped' }
    Remove-Item -LiteralPath $resolvedFixture -Recurse -Force
}
