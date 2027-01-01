#!/usr/bin/env bash
# Cross-platform equivalent of tools/agent/Test-AgentContext.ps1 for Linux / macOS / CI.
# Checks the same invariants: AGENTS.md markers, the three tracked Markdown files
# (plus an optional local-only gitignored F-version SOP),
# release draft state, and runs tools/agent/Test-ProjectDocs.py.
set -u

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="${1:-$(cd "$SCRIPT_DIR/../.." && pwd)}"

AGENTS_FILE="$REPO_ROOT/AGENTS.md"
MD_ROOT="$REPO_ROOT/md"
ERRORS=0

fail() {
    ERRORS=$((ERRORS + 1))
    echo "ERROR: $*"
}

if [ ! -f "$AGENTS_FILE" ]; then
    fail "Missing project rules: $AGENTS_FILE"
else
    for marker in \
        'Invoke-AgentGate.ps1' \
        'Test-AgentContext.ps1' \
        '-Profile Fast' \
        'build/agent-gate/' \
        'AWAITING_HUMAN_REVIEW' \
        'Android Virtual Device / AVD' \
        'local proxy / VPN' \
        'versionCode    450'; do
        if ! grep -qF -- "$marker" "$AGENTS_FILE"; then
            fail "AGENTS.md missing required marker: $marker"
        fi
    done
fi

if [ ! -d "$MD_ROOT" ]; then
    fail "Missing Markdown directory: $MD_ROOT"
else
    shopt -s nullglob
    md_files=("$MD_ROOT"/*.md)
    md_count=${#md_files[@]}
    tracked_count=0
    agent_count=0
    project_count=0
    for file in "${md_files[@]}"; do
        name="$(basename "$file")"
        if [ "$name" != "F版发布流程.md" ]; then
            tracked_count=$((tracked_count + 1))
        fi
        case "$name" in
            *agent*.md) agent_count=$((agent_count + 1)) ;;
        esac
        case "$name" in
            shizako*.md) project_count=$((project_count + 1)) ;;
        esac
        case "$name" in
            *agent*.md|shizako*.md|F版发布流程.md) ;;
            *)
                fail "Unexpected Markdown under md/: $name. Merge it into a canonical document or explicitly update the gate after user approval."
                ;;
        esac
    done
    if [ "$agent_count" -ne 1 ]; then
        fail "Expected exactly 1 Agent experience Markdown, found $agent_count."
    fi
    if [ "$project_count" -ne 2 ]; then
        fail "Expected exactly 2 Shizako Markdown files, found $project_count."
    fi
    if [ "$tracked_count" -ne 3 ]; then
        fail "Expected exactly 3 tracked Markdown files in md/ (F-version SOP is local-only and optional), found $tracked_count."
    fi

    if [ "$md_count" -gt 0 ]; then
        for marker in \
            'IShizukuService' \
            'IStorageProxy' \
            'tools/agent/Invoke-AgentGate.ps1' \
            'PowerShell' \
            'AIDL' \
            'adb' \
            'sdkmanager' \
            'SAF'; do
            if ! grep -qF -- "$marker" "${md_files[@]}"; then
                fail "Canonical Markdown missing expected content marker: $marker"
            fi
        done
    fi

    release_draft=""
    for file in "${md_files[@]}"; do
        case "$(basename "$file")" in
            shizako*日志.md) release_draft="$file" ;;
        esac
    done
    if [ -z "$release_draft" ] || [ ! -f "$release_draft" ]; then
        fail "Missing cross-session release draft."
    else
        if ! grep -qF -- 'STATUS: ACCUMULATING' "$release_draft"; then
            fail "Release draft is not in ACCUMULATING state or was not reset after release."
        fi
        if [ ! -w "$release_draft" ]; then
            fail "Release draft is not writable: $release_draft"
        fi
    fi
fi

# Run the full repository Markdown audit on every context-gate invocation.
DOCS_VALIDATOR="$REPO_ROOT/tools/agent/Test-ProjectDocs.py"
if [ ! -f "$DOCS_VALIDATOR" ]; then
    fail "Missing full document validator: $DOCS_VALIDATOR"
else
    PYTHON_BIN=""
    for candidate in python3 python; do
        if command -v "$candidate" >/dev/null 2>&1; then
            PYTHON_BIN="$candidate"
            break
        fi
    done
    if [ -z "$PYTHON_BIN" ]; then
        fail "Python not found; cannot run full Markdown validation."
    else
        if ! "$PYTHON_BIN" "$DOCS_VALIDATOR" "$REPO_ROOT"; then
            fail "Full Markdown validation failed."
        fi
    fi
fi

if [ "$ERRORS" -gt 0 ]; then
    echo "AGENT_CONTEXT=FAIL"
    exit 1
fi

echo "AGENT_CONTEXT=PASS"
echo "CANONICAL_MARKDOWN=$tracked_count"
echo "RELEASE_DRAFT=ACCUMULATING"
echo "RELEASE_DRAFT_WRITABLE=TRUE"
