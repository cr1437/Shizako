[CmdletBinding()]
param(
    [ValidateSet('Fast', 'Compile', 'Module', 'Full', 'Custom')]
    [string]$Profile = 'Fast',

    [string]$Module = ':manager',

    [string[]]$Tests = @(),

    [string[]]$Tasks = @(),

    [switch]$Offline,

    [switch]$DryRun,

    [ValidateRange(1, 16)]
    [int]$MaxWorkers = 4,

    [string]$LogRoot
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$RepoRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
$Wrapper = Join-Path $RepoRoot 'gradle\wrapper\gradle-wrapper.jar'

function Resolve-Java {
    if ($env:JAVA_HOME) {
        $candidate = Join-Path $env:JAVA_HOME 'bin\java.exe'
        if (Test-Path -LiteralPath $candidate) {
            return $candidate
        }
    }

    $fallback = 'E:\build-env\sdk\jdk\jdk-21.0.2\bin\java.exe'
    if (Test-Path -LiteralPath $fallback) {
        return $fallback
    }

    throw 'JDK 21 java.exe not found. Set JAVA_HOME to a JDK 21 installation.'
}

function Resolve-GradleHome {
    if ($env:GRADLE_USER_HOME -and (Test-Path -LiteralPath $env:GRADLE_USER_HOME)) {
        return (Resolve-Path -LiteralPath $env:GRADLE_USER_HOME).Path
    }

    $fallback = 'E:\build-env\gradle-home'
    if (Test-Path -LiteralPath $fallback) {
        return $fallback
    }

    throw 'GRADLE_USER_HOME not found. Set it to the prepared Gradle home.'
}

function Resolve-AndroidSdk {
    $candidates = @($env:ANDROID_SDK_ROOT, $env:ANDROID_HOME, 'E:\build-env\sdk') |
        Where-Object { $_ }

    foreach ($candidate in $candidates) {
        if (Test-Path -LiteralPath $candidate) {
            return (Resolve-Path -LiteralPath $candidate).Path
        }
    }

    throw 'Android SDK not found. Set ANDROID_SDK_ROOT.'
}

if (-not (Test-Path -LiteralPath $Wrapper)) {
    throw "Gradle wrapper jar not found: $Wrapper"
}

$java = Resolve-Java
$javaHome = Split-Path -Parent (Split-Path -Parent $java)
$gradleHome = Resolve-GradleHome
$androidSdk = Resolve-AndroidSdk

$env:JAVA_HOME = $javaHome
$env:GRADLE_USER_HOME = $gradleHome
$env:ANDROID_SDK_ROOT = $androidSdk
$env:ANDROID_HOME = $androidSdk

if ($Tests.Count -gt 0 -and $Profile -notin @('Fast', 'Custom')) {
    throw '-Tests is only valid with -Profile Fast or Custom.'
}

if ($Profile -eq 'Custom' -and $Tasks.Count -eq 0) {
    throw '-Profile Custom requires at least one Gradle task via -Tasks.'
}

$gradleTasks = switch ($Profile) {
    'Fast' { @("$Module`:testDebugUnitTest") }
    'Compile' { @("$Module`:assembleDebug") }
    'Module' { @("$Module`:assembleDebug", "$Module`:testDebugUnitTest") }
    'Full' { @("$Module`:assembleDebug", "$Module`:testDebugUnitTest", "$Module`:assembleRelease") }
    'Custom' { @($Tasks) }
}

$testArgs = @()
foreach ($pattern in $Tests) {
    $testArgs += @('--tests', $pattern)
}

$gradleArgs = @(
    '-Xmx1g',
    '-classpath', $Wrapper,
    'org.gradle.wrapper.GradleWrapperMain'
) + @($gradleTasks) + $testArgs + @(
    '--no-daemon',
    '--console=plain',
    "-Dorg.gradle.jvmargs=-Xmx3g",
    "--max-workers=$MaxWorkers"
)

if ($Offline) {
    $gradleArgs += '--offline'
}

$displayArgs = $gradleArgs | ForEach-Object {
    if ($_ -match '\s') { '"' + ($_ -replace '"', '\"') + '"' } else { $_ }
}
$displayCommand = '"' + $java + '" ' + ($displayArgs -join ' ')

Write-Host "Repo:    $RepoRoot"
Write-Host "Java:    $java"
Write-Host "Gradle:  $gradleHome"
Write-Host "SDK:     $androidSdk"
Write-Host "Profile: $Profile"
Write-Host "Command: $displayCommand"

if ($DryRun) {
    Write-Host 'DRY_RUN'
    exit 0
}

if (-not $LogRoot) {
    $LogRoot = Join-Path $RepoRoot 'build\agent-gate'
}
New-Item -ItemType Directory -Path $LogRoot -Force | Out-Null

$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$logFile = Join-Path $LogRoot "$stamp-$($Profile.ToLowerInvariant()).log"
$summaryFile = Join-Path $LogRoot "$stamp-$($Profile.ToLowerInvariant()).json"
$startedAt = Get-Date

$header = @(
    "started=$($startedAt.ToString('o'))"
    "repo=$RepoRoot"
    "profile=$Profile"
    "command=$displayCommand"
    ''
)
[IO.File]::WriteAllText(
    $logFile,
    ($header -join [Environment]::NewLine) + [Environment]::NewLine,
    [Text.UTF8Encoding]::new($false)
)

$child = $null
Push-Location $RepoRoot
try {
    # Windows PowerShell 5 wraps ordinary native stderr output as
    # NativeCommandError. An independent hidden process with redirected
    # stdout/stderr keeps javac warnings from truncating the gate; only the
    # process exit code decides success.
    $quotedArgs = foreach ($argument in $gradleArgs) {
        if ($argument -match '\s') {
            '"' + $argument + '"'
        } else {
            $argument
        }
    }
    $startInfo = New-Object System.Diagnostics.ProcessStartInfo
    $startInfo.FileName = $java
    $startInfo.Arguments = $quotedArgs -join ' '
    $startInfo.WorkingDirectory = $RepoRoot
    $startInfo.UseShellExecute = $false
    $startInfo.CreateNoWindow = $true
    $startInfo.RedirectStandardOutput = $true
    $startInfo.RedirectStandardError = $true

    $child = New-Object System.Diagnostics.Process
    $child.StartInfo = $startInfo
    if (-not $child.Start()) {
        throw 'Failed to start Gradle process.'
    }
    $stdoutTask = $child.StandardOutput.ReadToEndAsync()
    $stderrTask = $child.StandardError.ReadToEndAsync()
    $child.WaitForExit()
    $stdoutText = $stdoutTask.Result
    $stderrText = $stderrTask.Result
    $exitCode = $child.ExitCode
    $outputText = $stdoutText + $stderrText
    if ($outputText) {
        Write-Host $outputText
        [IO.File]::AppendAllText(
            $logFile,
            $outputText,
            [Text.UTF8Encoding]::new($false)
        )
    }
}
finally {
    if ($child) {
        $child.Dispose()
    }
    Pop-Location
}

$endedAt = Get-Date
$status = if ($exitCode -eq 0) { 'PASS' } else { 'FAIL' }
$logText = [IO.File]::ReadAllText($logFile, [Text.Encoding]::UTF8)
$buildLines = @(
    $logText -split '\r?\n' |
        Where-Object { $_ -match 'BUILD SUCCESSFUL|BUILD FAILED|FAILURE:' } |
        ForEach-Object { $_.Trim() }
)

$summary = [ordered]@{
    status = $status
    exitCode = $exitCode
    humanReview = 'REQUIRED'
    agentState = 'AWAITING_HUMAN_REVIEW'
    androidRuntimeTest = 'ANDROID_VM_REQUIRED'
    profile = $Profile
    startedAt = $startedAt.ToString('o')
    endedAt = $endedAt.ToString('o')
    durationSeconds = [math]::Round(($endedAt - $startedAt).TotalSeconds, 1)
    command = $displayCommand
    log = $logFile
    buildStatus = $buildLines
}
$summary | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath $summaryFile -Encoding utf8

Write-Host ''
Write-Host "AGENT_GATE=$status EXIT=$exitCode DURATION=$($summary.durationSeconds)s"
Write-Host 'HUMAN_REVIEW=REQUIRED'
Write-Host 'AGENT_STATE=AWAITING_HUMAN_REVIEW'
Write-Host 'ANDROID_RUNTIME_TEST=ANDROID_VM_REQUIRED'
Write-Host "LOG=$logFile"
Write-Host "SUMMARY=$summaryFile"

exit $exitCode
