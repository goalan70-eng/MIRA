param([ValidateSet('verify','build','test','lint','install','studio','readiness','firebase','signatures')][string]$Task = 'verify')
$ErrorActionPreference = 'Stop'
if ($Task -eq 'readiness') { & (Join-Path $PSScriptRoot 'check-submission.ps1'); return }
if ($Task -eq 'firebase') { & (Join-Path $PSScriptRoot 'firebase-setup.ps1') -Task Status; return }
if ($Task -eq 'signatures') { & (Join-Path $PSScriptRoot 'firebase-setup.ps1') -Task Signatures; return }
$env:JAVA_HOME = 'D:\Android\Android Studio1\jbr'
$env:ANDROID_HOME = 'D:\Android\Sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:ANDROID_AVD_HOME = 'D:\Android\AVD'
$env:GRADLE_USER_HOME = 'D:\DevCaches\gradle'
if (!(Test-Path -LiteralPath "$env:JAVA_HOME\bin\java.exe")) { throw 'Configure JAVA_HOME in dev.ps1 for your D: Android Studio installation.' }
Push-Location $PSScriptRoot
try {
    if ($Task -eq 'studio') {
        Start-Process -FilePath 'D:\Android\Android Studio1\bin\studio64.exe' -ArgumentList ('"' + $PSScriptRoot + '"')
    } else {
        if ($Task -in @('verify','test')) {
            $readinessChecks = (& (Join-Path $PSScriptRoot 'test-submission-readiness.ps1') | Out-String)
            if ($LASTEXITCODE -ne 0) { Write-Output $readinessChecks; throw 'Submission checker regression tests failed.' }
            $readinessResult = $readinessChecks | ConvertFrom-Json
            Write-Output ('Submission checker: {0} tests, {1} failures' -f $readinessResult.tests, $readinessResult.failures)
            $firebaseChecks = (& (Join-Path $PSScriptRoot 'test-firebase-setup.ps1') | Out-String)
            if ($LASTEXITCODE -ne 0) { Write-Output $firebaseChecks; throw 'Firebase setup helper regression tests failed.' }
            $firebaseResult = $firebaseChecks | ConvertFrom-Json
            Write-Output ('Firebase setup helper: {0} tests, {1} failures' -f $firebaseResult.tests, $firebaseResult.failures)
        }
        $gradleTasks = @(switch ($Task) {
            'verify' { @(':core:test', ':app:testDebugUnitTest', ':app:assembleDebug', ':app:assembleDebugAndroidTest', ':app:lintDebug') }
            'build' { @(':app:assembleDebug') }
            'test' { @(':core:test', ':app:testDebugUnitTest') }
            'lint' { @(':app:lintDebug') }
            'install' { @(':app:installDebug') }
        })
        & .\gradlew.bat @gradleTasks --console=plain
        if ($LASTEXITCODE -ne 0) { throw "Gradle failed with exit code $LASTEXITCODE" }
    }
} finally { Pop-Location }
