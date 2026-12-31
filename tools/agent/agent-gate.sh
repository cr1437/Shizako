#!/usr/bin/env bash
# Cross-platform equivalent of tools/agent/Invoke-AgentGate.ps1 for Linux / macOS / CI.
# Profiles: Fast | Compile | Module | Full | Custom
# Evidence (log + JSON summary) is written to build/agent-gate/.
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"

usage() {
    cat <<'EOF'
Usage: tools/agent/agent-gate.sh [options]

  -p, --profile <Fast|Compile|Module|Full|Custom>   Verification profile (default: Fast)
  -m, --module <gradle module>                      Module path (default: :manager)
  -t, --tests <pattern>                             Test filter, repeatable (Fast / Custom only)
      --tasks <task>                                Gradle task, repeatable (Custom only)
      --offline                                     Pass --offline to Gradle
      --dry-run                                     Print the resolved command and exit
      --max-workers <1-16>                          Gradle max workers (default: 4)
      --log-root <dir>                              Evidence directory (default: build/agent-gate)
  -h, --help                                        Show this help

Profiles:
  Fast     <module>:testDebugUnitTest
  Compile  <module>:assembleDebug
  Module   <module>:assembleDebug + <module>:testDebugUnitTest
  Full     <module>:assembleDebug + <module>:testDebugUnitTest + <module>:assembleRelease
  Custom   exactly the tasks given via --tasks
EOF
}

PROFILE="Fast"
MODULE=":manager"
TESTS=()
TASKS=()
OFFLINE=0
DRY_RUN=0
MAX_WORKERS=4
LOG_ROOT=""

while [ $# -gt 0 ]; do
    case "$1" in
        -p|--profile) PROFILE="${2:-}"; shift 2 ;;
        -m|--module) MODULE="${2:-}"; shift 2 ;;
        -t|--tests) TESTS+=("${2:-}"); shift 2 ;;
        --tasks) TASKS+=("${2:-}"); shift 2 ;;
        --offline) OFFLINE=1; shift ;;
        --dry-run) DRY_RUN=1; shift ;;
        --max-workers) MAX_WORKERS="${2:-}"; shift 2 ;;
        --log-root) LOG_ROOT="${2:-}"; shift 2 ;;
        -h|--help) usage; exit 0 ;;
        *) echo "Unknown argument: $1" >&2; usage >&2; exit 2 ;;
    esac
done

case "$PROFILE" in
    Fast|Compile|Module|Full|Custom) ;;
    *) echo "Invalid profile: $PROFILE (expected Fast, Compile, Module, Full or Custom)" >&2; exit 2 ;;
esac

if [ "${#TESTS[@]}" -gt 0 ] && [ "$PROFILE" != "Fast" ] && [ "$PROFILE" != "Custom" ]; then
    echo "--tests is only valid with --profile Fast or Custom." >&2
    exit 2
fi
if [ "$PROFILE" = "Custom" ] && [ "${#TASKS[@]}" -eq 0 ]; then
    echo "--profile Custom requires at least one Gradle task via --tasks." >&2
    exit 2
fi
if ! [[ "$MAX_WORKERS" =~ ^[0-9]+$ ]] || [ "$MAX_WORKERS" -lt 1 ] || [ "$MAX_WORKERS" -gt 16 ]; then
    echo "--max-workers must be an integer between 1 and 16." >&2
    exit 2
fi

WRAPPER="$REPO_ROOT/gradle/wrapper/gradle-wrapper.jar"
if [ ! -f "$WRAPPER" ]; then
    echo "Gradle wrapper jar not found: $WRAPPER" >&2
    exit 1
fi

# ---- toolchain resolution -------------------------------------------------
JAVA_BIN=""
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    JAVA_BIN="$JAVA_HOME/bin/java"
else
    JAVA_BIN="$(command -v java 2>/dev/null || true)"
fi
if [ -z "$JAVA_BIN" ]; then
    echo "JDK 21 java not found. Set JAVA_HOME to a JDK 21 installation." >&2
    exit 1
fi
if [ -z "${JAVA_HOME:-}" ]; then
    REAL_JAVA="$(readlink -f "$JAVA_BIN" 2>/dev/null || echo "$JAVA_BIN")"
    JAVA_HOME="$(dirname "$(dirname "$REAL_JAVA")")"
fi
export JAVA_HOME

GRADLE_HOME_DISPLAY="${GRADLE_USER_HOME:-(default ~/.gradle)}"

ANDROID_SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [ -z "$ANDROID_SDK" ]; then
    for candidate in "$HOME/Android/Sdk" "/usr/local/lib/android/sdk" "$HOME/Library/Android/sdk"; do
        if [ -d "$candidate" ]; then
            ANDROID_SDK="$candidate"
            break
        fi
    done
fi
if [ -z "$ANDROID_SDK" ] || [ ! -d "$ANDROID_SDK" ]; then
    echo "Android SDK not found. Set ANDROID_SDK_ROOT." >&2
    exit 1
fi
export ANDROID_SDK_ROOT="$ANDROID_SDK"
export ANDROID_HOME="$ANDROID_SDK"

# ---- tasks ----------------------------------------------------------------
GRADLE_TASKS=()
case "$PROFILE" in
    Fast) GRADLE_TASKS=("$MODULE:testDebugUnitTest") ;;
    Compile) GRADLE_TASKS=("$MODULE:assembleDebug") ;;
    Module) GRADLE_TASKS=("$MODULE:assembleDebug" "$MODULE:testDebugUnitTest") ;;
    Full) GRADLE_TASKS=("$MODULE:assembleDebug" "$MODULE:testDebugUnitTest" "$MODULE:assembleRelease") ;;
    Custom) GRADLE_TASKS=("${TASKS[@]}") ;;
esac

TEST_ARGS=()
for pattern in ${TESTS[@]+"${TESTS[@]}"}; do
    TEST_ARGS+=(--tests "$pattern")
done

GRADLE_ARGS=(
    -Xmx1g
    -classpath "$WRAPPER"
    org.gradle.wrapper.GradleWrapperMain
    "${GRADLE_TASKS[@]}"
)
if [ "${#TEST_ARGS[@]}" -gt 0 ]; then
    GRADLE_ARGS+=("${TEST_ARGS[@]}")
fi
GRADLE_ARGS+=(
    --no-daemon
    --console=plain
    "-Dorg.gradle.jvmargs=-Xmx3g"
    "--max-workers=$MAX_WORKERS"
)
if [ "$OFFLINE" -eq 1 ]; then
    GRADLE_ARGS+=(--offline)
fi

print_cmd() {
    local part
    printf '"%s"' "$1"
    shift
    for part in "$@"; do
        if [[ "$part" == *" "* ]]; then
            printf ' "%s"' "$part"
        else
            printf ' %s' "$part"
        fi
    done
    printf '\n'
}

DISPLAY_COMMAND="$(print_cmd "$JAVA_BIN" "${GRADLE_ARGS[@]}")"

echo "Repo:    $REPO_ROOT"
echo "Java:    $JAVA_BIN"
echo "Gradle:  $GRADLE_HOME_DISPLAY"
echo "SDK:     $ANDROID_SDK"
echo "Profile: $PROFILE"
echo "Command: $DISPLAY_COMMAND"

if [ "$DRY_RUN" -eq 1 ]; then
    echo "DRY_RUN"
    exit 0
fi

# ---- run ------------------------------------------------------------------
if [ -z "$LOG_ROOT" ]; then
    LOG_ROOT="$REPO_ROOT/build/agent-gate"
fi
mkdir -p "$LOG_ROOT"

PROFILE_LC="$(printf '%s' "$PROFILE" | tr 'A-Z' 'a-z')"
STAMP="$(date +%Y%m%d-%H%M%S)"
LOG_FILE="$LOG_ROOT/$STAMP-$PROFILE_LC.log"
SUMMARY_FILE="$LOG_ROOT/$STAMP-$PROFILE_LC.json"
STARTED_AT="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
START_SECONDS=$SECONDS

{
    echo "started=$STARTED_AT"
    echo "repo=$REPO_ROOT"
    echo "profile=$PROFILE"
    echo "command=$DISPLAY_COMMAND"
    echo
} > "$LOG_FILE"

OUT_FILE="$(mktemp)"
(
    cd "$REPO_ROOT" && "$JAVA_BIN" "${GRADLE_ARGS[@]}"
) >"$OUT_FILE" 2>&1
EXIT_CODE=$?
cat "$OUT_FILE" >> "$LOG_FILE"
cat "$OUT_FILE"
rm -f "$OUT_FILE"

ENDED_AT="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
DURATION=$((SECONDS - START_SECONDS))
if [ "$EXIT_CODE" -eq 0 ]; then
    STATUS="PASS"
else
    STATUS="FAIL"
fi

PYTHON_BIN=""
for candidate in python3 python; do
    if command -v "$candidate" >/dev/null 2>&1; then
        PYTHON_BIN="$candidate"
        break
    fi
done
if [ -n "$PYTHON_BIN" ]; then
    "$PYTHON_BIN" - "$SUMMARY_FILE" "$LOG_FILE" "$STATUS" "$EXIT_CODE" "$PROFILE" \
        "$STARTED_AT" "$ENDED_AT" "$DURATION" "$DISPLAY_COMMAND" <<'PY'
import json, re, sys
summary, log, status, exit_code, profile, started, ended, duration, command = sys.argv[1:10]
build_lines = []
try:
    with open(log, encoding="utf-8", errors="replace") as fh:
        for line in fh:
            if re.search(r"BUILD SUCCESSFUL|BUILD FAILED|FAILURE:|BUILD FAILED", line):
                build_lines.append(line.strip())
except OSError:
    pass
data = {
    "status": status,
    "exitCode": int(exit_code),
    "humanReview": "REQUIRED",
    "agentState": "AWAITING_HUMAN_REVIEW",
    "androidRuntimeTest": "ANDROID_VM_REQUIRED",
    "profile": profile,
    "startedAt": started,
    "endedAt": ended,
    "durationSeconds": int(duration),
    "command": command,
    "log": log,
    "buildStatus": build_lines,
}
with open(summary, "w", encoding="utf-8") as fh:
    json.dump(data, fh, ensure_ascii=False, indent=2)
    fh.write("\n")
PY
else
    echo "Python not found; skipping JSON summary." >&2
fi

echo
echo "AGENT_GATE=$STATUS EXIT=$EXIT_CODE DURATION=${DURATION}s"
echo "HUMAN_REVIEW=REQUIRED"
echo "AGENT_STATE=AWAITING_HUMAN_REVIEW"
echo "ANDROID_RUNTIME_TEST=ANDROID_VM_REQUIRED"
echo "LOG=$LOG_FILE"
echo "SUMMARY=$SUMMARY_FILE"

exit "$EXIT_CODE"
