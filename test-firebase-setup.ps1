$ErrorActionPreference = 'Stop'
$helper = Join-Path $PSScriptRoot 'firebase-setup.ps1'
$parent = Join-Path $PSScriptRoot '.gradle'
$fixture = Join-Path $parent ('firebase-setup-fixture-' + [guid]::NewGuid().ToString('N'))
$outcomes = [System.Collections.Generic.List[object]]::new()
$key = 'AIza' + ('A' * 35) # Synthetic shape only, not a real credential.
$sentinel = 'SYNTHETIC_SECRET_DO_NOT_ECHO'
New-Item -ItemType Directory -Path (Join-Path $fixture 'app') -Force | Out-Null
Set-Content -LiteralPath (Join-Path $fixture '.gitignore') -Value 'app/google-services.json' -Encoding utf8
$source = Join-Path $fixture 'download.json'
$target = Join-Path $fixture 'app/google-services.json'
$config = @{ project_info=@{project_id='mira-fixture';project_number='12345'}; client=@(@{client_info=@{mobilesdk_app_id='1:12345:android:abcdef';android_client_info=@{package_name='com.aislebyte.mira'}};api_key=@(@{current_key=$key})}) }
function Save-Source { $config | ConvertTo-Json -Depth 12 | Set-Content -LiteralPath $source -Encoding utf8 }
function Call-Helper([string]$Task='Status') {
    $argsList = @{Task=$Task;ProjectRoot=$fixture;ExpectedProjectId='mira-fixture'}
    if ($Task -eq 'ImportConfig') { $argsList.ConfigPath=$source }
    $raw = (& $helper @argsList | Out-String)
    if ($raw.Contains($key) -or $raw.Contains($sentinel)) { throw 'Secret appeared in tool output' }
    $value=$raw | ConvertFrom-Json
    if ($value.network_accessed -or $value.appcheck_token_exchange_verified -or $value.gemini_inference_verified) { throw 'Offline inspection claimed runtime access' }
    return $value
}
function Case([string]$Name,[scriptblock]$Body) {
    try { & $Body; $outcomes.Add([pscustomobject]@{case=$Name;passed=$true}) }
    catch { $outcomes.Add([pscustomobject]@{case=$Name;passed=$false;error_type=$_.Exception.GetType().Name}) }
}
function Expect-Rejection {
    $rejected=$false
    try { $null=Call-Helper 'ImportConfig' } catch {
        if ($_.Exception.Message.Contains($key) -or $_.Exception.Message.Contains($sentinel)) { throw 'Secret appeared in an error' }
        $rejected=$true
    }
    if (!$rejected -or (Test-Path -LiteralPath $target)) { throw 'Invalid import was not rejected without writing' }
}
try {
    Case 'missing_configuration' { if ((Call-Helper).status -ne 'MISSING') { throw 'Missing expected' } }
    Case 'malformed_json_is_redacted' { Set-Content -LiteralPath $source -Value ('{'+$sentinel); Expect-Rejection }
    Case 'missing_fields_in_strict_mode' { Set-Content -LiteralPath $source -Value '{}'; & { Set-StrictMode -Version Latest; Expect-Rejection } }
    Case 'wrong_package' { $config.client[0].client_info.android_client_info.package_name='other.app'; Save-Source; Expect-Rejection }
    Case 'package_is_case_sensitive' { $config.client[0].client_info.android_client_info.package_name='Com.Aislebyte.Mira'; Save-Source; Expect-Rejection }
    $config.client[0].client_info.android_client_info.package_name='com.aislebyte.mira'
    Case 'wrong_project' { $config.project_info.project_id='other-fixture'; Save-Source; Expect-Rejection }
    $config.project_info.project_id='mira-fixture'
    Case 'wrong_project_number' { $config.client[0].client_info.mobilesdk_app_id='1:99999:android:abcdef'; Save-Source; Expect-Rejection }
    $config.client[0].client_info.mobilesdk_app_id='1:12345:android:abcdef'
    Case 'placeholder_key_is_rejected' { $config.client[0].api_key[0].current_key=$sentinel; Save-Source; Expect-Rejection }
    $config.client[0].api_key[0].current_key=$key
    Case 'duplicate_app_is_ambiguous' { $config.client=@($config.client[0],$config.client[0]); Save-Source; Expect-Rejection }
    $config.client=@($config.client[0])
    Case 'unprotected_config_is_not_imported' { Set-Content -LiteralPath (Join-Path $fixture '.gitignore') -Value ''; Save-Source; Expect-Rejection }
    Set-Content -LiteralPath (Join-Path $fixture '.gitignore') -Value 'app/google-services.json'
    Case 'valid_import_is_only_format_checked' { Save-Source; if ((Call-Helper 'ImportConfig').status -ne 'FORMAT_ONLY') { throw 'Format status expected' }; if (!(Test-Path -LiteralPath $target)) { throw 'Copy missing' } }
    Case 'reimport_identical_file_is_safe' { $before=(Get-FileHash -LiteralPath $target).Hash; $null=Call-Helper 'ImportConfig'; if ((Get-FileHash -LiteralPath $target).Hash -ne $before) { throw 'Existing file changed' } }
    Case 'different_existing_config_is_preserved' {
        $before=(Get-FileHash -LiteralPath $target).Hash
        $config.client[0].api_key[0].current_key='AIza'+('B'*35); Save-Source
        $rejected=$false; try { $null=Call-Helper 'ImportConfig' } catch { $rejected=$true }
        if (!$rejected -or (Get-FileHash -LiteralPath $target).Hash -ne $before) { throw 'Overwrite guard failed' }
    }
    Case 'status_in_strict_mode' { & { Set-StrictMode -Version Latest; if ((Call-Helper).status -ne 'FORMAT_ONLY') { throw 'Format expected' } } }
    $failures=@($outcomes | Where-Object { !$_.passed }).Count
    [pscustomobject]@{tests=$outcomes.Count;failures=$failures;cases=$outcomes.ToArray()} | ConvertTo-Json -Depth 6
    if ($failures) { exit 1 }; exit 0
} finally {
    $resolved=(Resolve-Path -LiteralPath $fixture).ProviderPath
    $allowed=(Resolve-Path -LiteralPath $parent).ProviderPath.TrimEnd('\')+'\'
    if (!$resolved.StartsWith($allowed,[StringComparison]::OrdinalIgnoreCase) -or !(Split-Path -Leaf $resolved).StartsWith('firebase-setup-fixture-')) { throw 'Fixture cleanup path check failed' }
    Remove-Item -LiteralPath $resolved -Recurse -Force
}
