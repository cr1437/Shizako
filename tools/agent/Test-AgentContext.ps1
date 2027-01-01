[CmdletBinding()]
param(
    [string]$RepoRoot
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

if (-not $RepoRoot) {
    $RepoRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
}

$AgentsFile = Join-Path $RepoRoot 'AGENTS.md'
$MdRoot = Join-Path $RepoRoot 'md'

$errors = [System.Collections.Generic.List[string]]::new()

if (-not (Test-Path -LiteralPath $AgentsFile)) {
    $errors.Add("Missing project rules: $AgentsFile")
}
else {
    $agentsText = Get-Content -LiteralPath $AgentsFile -Raw -Encoding utf8

    # Keep this script ASCII-only so Windows PowerShell 5.1 can parse it without a BOM.
    foreach ($marker in @(
        'Invoke-AgentGate.ps1',
        'Test-AgentContext.ps1',
        '-Profile Fast',
        'build/agent-gate/',
        'AWAITING_HUMAN_REVIEW',
        'Android Virtual Device / AVD',
        'local proxy / VPN',
        'versionCode    450'
    )) {
        if (-not $agentsText.Contains($marker)) {
            $errors.Add("AGENTS.md missing required marker: $marker")
        }
    }

}

if (-not (Test-Path -LiteralPath $MdRoot)) {
    $errors.Add("Missing Markdown directory: $MdRoot")
}
else {
    $actualMd = @(
        Get-ChildItem -LiteralPath $MdRoot -Filter '*.md' -File |
            Select-Object -ExpandProperty Name
    )

    # 'F' + U+7248 U+53D1 U+5E03 U+6D41 U+7A0B + '.md' (local-only, gitignored; keep this file ASCII-only)
    $fdroidSopName = 'F' + [char]0x7248 + [char]0x53D1 + [char]0x5E03 + [char]0x6D41 + [char]0x7A0B + '.md'
    $trackedMd = @($actualMd | Where-Object { $_ -ne $fdroidSopName })

    if ($trackedMd.Count -ne 3) {
        $errors.Add("Expected exactly 3 tracked Markdown files in md/ (F-version SOP is local-only and optional), found $($trackedMd.Count).")
    }

    $agentDocs = @($trackedMd | Where-Object { $_ -like '*agent*.md' })
    $projectDocs = @($trackedMd | Where-Object { $_ -like 'shizako*.md' })
    if ($agentDocs.Count -ne 1) {
        $errors.Add("Expected exactly 1 Agent experience Markdown, found $($agentDocs.Count).")
    }
    if ($projectDocs.Count -ne 2) {
        $errors.Add("Expected exactly 2 Shizako Markdown files, found $($projectDocs.Count).")
    }

    foreach ($name in $actualMd) {
        if ($name -eq $fdroidSopName) {
            continue
        }
        if ($name -notlike '*agent*.md' -and $name -notlike 'shizako*.md') {
            $errors.Add(
                "Unexpected Markdown under md/: $name. Merge it into a canonical document " +
                "or explicitly update Test-AgentContext.ps1 after user approval."
            )
        }
    }

    $architectureExamples = @(
        'IShizukuService',
        'IStorageProxy',
        'tools/agent/Invoke-AgentGate.ps1'
    )
    $experienceExamples = @(
        'PowerShell',
        'AIDL',
        'adb',
        'sdkmanager',
        'SAF'
    )

    $allText = ($actualMd | ForEach-Object {
        Get-Content -LiteralPath (Join-Path $MdRoot $_) -Raw -Encoding utf8
    }) -join "`n"

    foreach ($marker in $architectureExamples + $experienceExamples) {
        if (-not $allText.Contains($marker)) {
            $errors.Add("Canonical Markdown missing expected content marker: $marker")
        }
    }

    $releaseDraft = Join-Path $MdRoot (
        'shizako' + [char]0x66F4 + [char]0x65B0 + [char]0x65E5 + [char]0x5FD7 + '.md'
    )
    if (-not (Test-Path -LiteralPath $releaseDraft)) {
        $errors.Add('Missing cross-session release draft.')
    }
    else {
        $releaseText = Get-Content -LiteralPath $releaseDraft -Raw -Encoding utf8
        if (-not $releaseText.Contains('STATUS: ACCUMULATING')) {
            $errors.Add('Release draft is not in ACCUMULATING state or was not reset after release.')
        }
        try {
            $releaseStream = [IO.File]::Open(
                $releaseDraft,
                [IO.FileMode]::Open,
                [IO.FileAccess]::ReadWrite,
                [IO.FileShare]::Read
            )
            $releaseStream.Dispose()
        }
        catch {
            $errors.Add("Release draft is not writable: $($_.Exception.Message)")
        }
    }
}

# Run the full repository Markdown audit on every context-gate invocation.
$DocsValidator = Join-Path $RepoRoot 'tools\agent\Test-ProjectDocs.py'
if (-not (Test-Path -LiteralPath $DocsValidator)) {
    $errors.Add("Missing full document validator: $DocsValidator")
}
else {
    $python = Get-Command python -ErrorAction SilentlyContinue
    if (-not $python) {
        $errors.Add('Python not found; cannot run full Markdown validation.')
    }
    else {
        & $python.Source $DocsValidator $RepoRoot
        if ($LASTEXITCODE -ne 0) {
            $errors.Add("Full Markdown validation failed with exit code $LASTEXITCODE.")
        }
    }
}

if ($errors.Count -gt 0) {
    Write-Host 'AGENT_CONTEXT=FAIL'
    foreach ($item in $errors) {
        Write-Host "ERROR: $item"
    }
    exit 1
}

Write-Host 'AGENT_CONTEXT=PASS'
Write-Host "CANONICAL_MARKDOWN=$($trackedMd.Count)"
Write-Host 'RELEASE_DRAFT=ACCUMULATING'
Write-Host 'RELEASE_DRAFT_WRITABLE=TRUE'
