param(
    [ValidateSet('Status','ImportConfig','Signatures')][string]$Task = 'Status',
    [string]$ConfigPath,
    [string]$ExpectedProjectId,
    [string]$ProjectRoot = $PSScriptRoot
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath $ProjectRoot).ProviderPath
$target = Join-Path $root 'app/google-services.json'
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
function Inspect-Config([string]$Path) {
    $result = [ordered]@{ status = 'INVALID'; reason = ''; package_name = 'com.aislebyte.mira'; network_accessed = $false; appcheck_token_exchange_verified = $false; gemini_inference_verified = $false }
    if (!(Test-Path -LiteralPath $Path -PathType Leaf)) { $result.status = 'MISSING'; $result.reason = 'Firebase Android configuration has not been imported.'; return [pscustomobject]$result }
    try { $config = Get-Content -LiteralPath $Path -Raw | ConvertFrom-Json -ErrorAction Stop }
    catch { $result.reason = 'Configuration is unreadable or malformed JSON.'; return [pscustomobject]$result }
    $projectId = Read-Field $config 'project_info.project_id'
    $number = [string](Read-Field $config 'project_info.project_number')
    if ($projectId -isnot [string] -or [string]::IsNullOrWhiteSpace($projectId) -or $number -notmatch '^\d+$') { $result.reason = 'Project metadata is missing or invalid.'; return [pscustomobject]$result }
    if ($ExpectedProjectId -and $projectId -cne $ExpectedProjectId) { $result.reason = 'Project ID does not match the explicitly selected project.'; return [pscustomobject]$result }
    $clients = @((Read-Field $config 'client') | Where-Object { (Read-Field $_ 'client_info.android_client_info.package_name') -ceq 'com.aislebyte.mira' })
    if ($clients.Count -ne 1) { $result.reason = 'Exactly one matching Android application ID is required (case sensitive).'; return [pscustomobject]$result }
    $appId = Read-Field $clients[0] 'client_info.mobilesdk_app_id'
    if ($appId -isnot [string] -or $appId -cnotmatch '^1:(\d+):android:[0-9a-f]+$' -or $Matches[1] -cne $number) { $result.reason = 'Android Firebase app ID does not match the project number.'; return [pscustomobject]$result }
    $keys = @((Read-Field $clients[0] 'api_key') | Where-Object { (Read-Field $_ 'current_key') -cmatch '^AIza[0-9A-Za-z_-]{35}$' })
    if ($keys.Count -eq 0) { $result.reason = 'A Firebase Android API key in the expected format is required.'; return [pscustomobject]$result }
    $result.status = 'FORMAT_ONLY'; $result.reason = 'Local format matches; console registration, key validity, App Check and inference are not verified.'
    $result.project_id = $projectId; $result.firebase_app_id = $appId
    return [pscustomobject]$result
}
if ($Task -eq 'Signatures') {
    $env:JAVA_HOME = 'D:/Android/Android Studio1/jbr'
    $env:ANDROID_HOME = 'D:/Android/Sdk'
    $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
    $env:GRADLE_USER_HOME = 'D:/DevCaches/gradle'
    Push-Location $root
    try {
        $raw = (& .\gradlew.bat :app:signingReport --offline --console=plain 2>&1 | Out-String)
        if ($LASTEXITCODE -ne 0) { throw 'Gradle signing report failed. No signing material was exported.' }
        $block = [regex]::Match($raw, '(?ms)^Variant: debug\r?\n.*?(?=^----------|\z)').Value
        $sha1 = [regex]::Match($block, '(?m)^SHA1: ([A-F0-9:]+)').Groups[1].Value
        $sha256 = [regex]::Match($block, '(?m)^SHA-256: ([A-F0-9:]+)').Groups[1].Value
        if (!$sha1 -or !$sha256) { throw 'Debug certificate fingerprints could not be read.' }
        [pscustomobject]@{ package_name='com.aislebyte.mira'; certificate_kind='DEBUG_NOT_RELEASE'; sha1=$sha1; sha256=$sha256; signing_key_exported=$false; model_called=$false } | ConvertTo-Json
    } finally { Pop-Location }
} elseif ($Task -eq 'ImportConfig') {
    if (!$ConfigPath -or !$ExpectedProjectId) { throw 'ImportConfig requires ConfigPath and ExpectedProjectId from the Firebase console.' }
    $inspection = Inspect-Config $ConfigPath
    if ($inspection.status -ne 'FORMAT_ONLY') { throw $inspection.reason }
    $ignore = Join-Path $root '.gitignore'
    if (!(Test-Path -LiteralPath $ignore) -or !((Get-Content -LiteralPath $ignore) -ccontains 'app/google-services.json')) { throw 'Protect app/google-services.json in .gitignore before importing.' }
    if (Test-Path -LiteralPath $target) {
        if ((Get-FileHash -LiteralPath $target).Hash -ne (Get-FileHash -LiteralPath $ConfigPath).Hash) { throw 'An existing different configuration is present. It was preserved; inspect it before replacing manually.' }
    } else { Copy-Item -LiteralPath $ConfigPath -Destination $target }
    $inspection | ConvertTo-Json
} else { Inspect-Config $target | ConvertTo-Json }
$global:LASTEXITCODE = 0
