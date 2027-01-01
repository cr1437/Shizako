#!/usr/bin/env bash
# 生成 F-Droid 参考 APK（shizako-fdroid-release.apk）。
#
# 流程必须与 fdroiddata recipe 的 prebuild 一致，否则 F-Droid 构建机重建产物
# 与参考包字节不一致（apksigcopier 校验失败，该版本会被跳过发布）：
#   1. 从 git 干净导出源码（默认 HEAD，可传 tag / commit）；
#   2. 与 recipe 相同地删掉 manager 的 signing.gradle 引入与 signingConfig 行，
#      让 -Pfdroid release 产物保持未签名；
#   3. ./gradlew :manager:assembleRelease -Pfdroid -Pkotlin.incremental=false
#   4. 用本地 signing.properties / shizako.jks 的 release key，经 Build Tools 34
#      apksigner 仅 v2/v3 签名（>=35 的 apksigner 会让 F-Droid 的 apksigcopier 失败）；
#   5. 校验证书指纹等于配方 AllowedAPKSigningKeys 的固定值。
#
# 用法：
#   bash tools/fdroid/build-reference-apk.sh [git-ref]
# 产物：
#   out/fdroid/shizako-fdroid-release.apk（out/ 已被 gitignore）
# 依赖：
#   JDK 21、Android SDK（ANDROID_HOME 或 ANDROID_SDK_ROOT，需有 build-tools;34.0.0）、
#   git、sed、tar；仓库根需有 signing.properties 与对应的 shizako.jks（均已 gitignore）。
set -euo pipefail

# 与 tools/fdroid/com.churan.shizako.yml 的 AllowedAPKSigningKeys 一致
EXPECTED_CERT="515baf0c727f2afbaba8a22379a05f8f2cc98682e5beb24fb166565acc9f9c8a"
REF="${1:-HEAD}"

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

if [ ! -f signing.properties ]; then
  echo "error: signing.properties not found in $ROOT" >&2
  exit 1
fi

# 读取 signing.properties（不打印内容）
prop() {
  grep -E "^[[:space:]]*$1[[:space:]]*=" signing.properties | tail -1 \
    | sed -e 's/^[^=]*=//' -e 's/\r$//'
}
KS_PASS="$(prop KEYSTORE_PASSWORD)"
KS_ALIAS="$(prop KEYSTORE_ALIAS)"
KS_KEY_PASS="$(prop KEYSTORE_ALIAS_PASSWORD)"
KS_FILE_PROP="$(prop KEYSTORE_FILE)"
if [ -z "$KS_PASS" ] || [ -z "$KS_ALIAS" ] || [ -z "$KS_KEY_PASS" ] || [ -z "$KS_FILE_PROP" ]; then
  echo "error: signing.properties is missing KEYSTORE_PASSWORD / KEYSTORE_ALIAS / KEYSTORE_ALIAS_PASSWORD / KEYSTORE_FILE" >&2
  exit 1
fi
# signing.gradle 在 manager/ 下解析 KEYSTORE_FILE（通常写作 ../shizako.jks）
KS_PATH="$(cd "$ROOT/manager" && cd "$(dirname "$KS_FILE_PROP")" && pwd)/$(basename "$KS_FILE_PROP")"
if [ ! -f "$KS_PATH" ]; then
  echo "error: keystore not found: $KS_PATH" >&2
  exit 1
fi

# Git Bash / MSYS 下环境变量可能还是 Windows 路径，统一成 POSIX 形式
if command -v cygpath >/dev/null 2>&1; then
  [ -n "${JAVA_HOME:-}" ] && JAVA_HOME="$(cygpath -u "$JAVA_HOME")"
  [ -n "${ANDROID_HOME:-}" ] && ANDROID_HOME="$(cygpath -u "$ANDROID_HOME")"
  [ -n "${ANDROID_SDK_ROOT:-}" ] && ANDROID_SDK_ROOT="$(cygpath -u "$ANDROID_SDK_ROOT")"
fi

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ]; then
  echo "error: ANDROID_HOME / ANDROID_SDK_ROOT is not set" >&2
  exit 1
fi
APKSIGNER_JAR="$SDK/build-tools/34.0.0/lib/apksigner.jar"
if [ ! -f "$APKSIGNER_JAR" ]; then
  echo "error: Build Tools 34.0.0 is required: $APKSIGNER_JAR not found" >&2
  exit 1
fi

if [ -n "${JAVA_HOME:-}" ]; then
  JAVA_BIN="$JAVA_HOME/bin/java"
else
  JAVA_BIN="$(command -v java || true)"
fi
if [ -z "$JAVA_BIN" ] || [ ! -x "$JAVA_BIN" ]; then
  echo "error: java not found (set JAVA_HOME to JDK 21)" >&2
  exit 1
fi

# 工作目录放在仓库 out/（ASCII 路径）下：Windows 用户目录含中文时 Gradle 会出问题
mkdir -p "$ROOT/out"
WORK="$(mktemp -d "$ROOT/out/fdroid-ref.XXXXXX")"
cleanup() { rm -rf "$WORK"; }
trap cleanup EXIT
if [ "${KEEP_WORK:-0}" = "1" ]; then
  echo "KEEP_WORK=1: workdir will be kept at $WORK"
  trap - EXIT
fi

# 干净导出指定 ref，避免工作区未提交改动混入参考包
git archive "$REF" | tar -x -C "$WORK"

VERSION="$(sed -n 's/.*versionName = "\(.*\)"/\1/p' "$WORK/build.gradle" | head -1)"
if [ -z "$VERSION" ]; then
  echo "error: cannot read versionName from build.gradle" >&2
  exit 1
fi
echo "ref=$REF version=$VERSION"

# 与 fdroiddata recipe 的 prebuild 一致（compileSdkExtension 在新版本源码里已不存在，sed 无副作用）
sed -i -e '/signing.gradle/d' "$WORK/manager/build.gradle"
sed -i -e '/signingConfig signingConfigs.sign/d' "$WORK/manager/build.gradle"
sed -i -e '/compileSdkExtension/d' "$WORK/build.gradle"

# Windows 上默认 TEMP 常落在含中文的用户目录（C:\Users\<中文名>\AppData\Local\Temp），
# AGP 的 prefab 批处理经 cmd.exe 会乱码失败；统一指到 ASCII 的临时目录。
WORK_TMP_POSIX="$WORK/.tmp"
mkdir -p "$WORK_TMP_POSIX"
WORK_TMP="$WORK_TMP_POSIX"
if command -v cygpath >/dev/null 2>&1; then
  WORK_TMP="$(cygpath -w "$WORK_TMP_POSIX")"
fi

# 可选：给 Gradle 追加参数（例如本地缓存已齐全时 GRADLE_FLAGS=--offline）
GRADLE_FLAGS="${GRADLE_FLAGS:-}"
(
  cd "$WORK"
  # shellcheck disable=SC2086
  TMPDIR="$WORK_TMP_POSIX" TMP="$WORK_TMP" TEMP="$WORK_TMP" \
    ./gradlew $GRADLE_FLAGS :manager:assembleRelease -Pfdroid -Pkotlin.incremental=false --no-daemon --console=plain
)

UNSIGNED="$WORK/manager/build/outputs/apk/release/shizako-${VERSION}-f-release.apk"
if [ ! -f "$UNSIGNED" ]; then
  echo "error: unsigned APK not found: $UNSIGNED" >&2
  exit 1
fi

OUT_DIR="$ROOT/out/fdroid"
mkdir -p "$OUT_DIR"
OUT="$OUT_DIR/shizako-fdroid-release.apk"
rm -f "$OUT"

export FDROID_KS_PASS="$KS_PASS" FDROID_KS_KEY_PASS="$KS_KEY_PASS"
"$JAVA_BIN" -jar "$APKSIGNER_JAR" sign \
  --ks "$KS_PATH" --ks-key-alias "$KS_ALIAS" \
  --ks-pass env:FDROID_KS_PASS --key-pass env:FDROID_KS_KEY_PASS \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT" "$UNSIGNED"
unset FDROID_KS_PASS FDROID_KS_KEY_PASS

CERT="$("$JAVA_BIN" -jar "$APKSIGNER_JAR" verify --print-certs "$OUT" \
  | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')"
echo "cert: $CERT"
if [ "$CERT" != "$EXPECTED_CERT" ]; then
  echo "error: signer certificate does not match AllowedAPKSigningKeys ($EXPECTED_CERT); removing output" >&2
  rm -f "$OUT"
  exit 1
fi

echo "OK: $OUT"
sha256sum "$OUT" 2>/dev/null || true
