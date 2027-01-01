#!/usr/bin/env bash
# 在本地生成 F-Droid 参考 APK（shizako-fdroid-release.apk），可选上传到对应 GitHub Release。
#
# 为什么只在本地做：keystore 与口令不写入 GitHub Actions secrets，CI 不参与参考包签名。
# 只要产出的参考包与 F-Droid 构建机重建的未签名 APK 字节一致，F-Droid 不关心它是在哪台机器签的。
#
# 流程必须与 fdroiddata recipe 的 prebuild 一致（prebuild 在 subdir=manager 下执行），
# 否则 F-Droid 构建机重建产物与参考包字节不一致（apksigcopier 校验失败，该版本被跳过）：
#   1. 从 git 干净导出指定 ref（默认 HEAD，可传 tag / commit）；
#   2. 与 recipe 相同地删除 manager/build.gradle 的 signing.gradle / signingConfig 行，
#      删除根 build.gradle 的 compileSdkExtension 行（新版本源码已无此行，sed 无副作用）；
#   3. ./gradlew :manager:assembleRelease -Pfdroid -Pkotlin.incremental=false；
#   4. 用本地 signing.properties 指向的 keystore，经 Build Tools 34 apksigner 仅签 v2/v3
#      （>=35 的 apksigner 会让 F-Droid 的 apksigcopier 失败）；
#   5. 校验证书指纹等于 recipe 的 AllowedAPKSigningKeys（直接读配方，不靠手工同步常量）。
#
# 用法：
#   bash tools/fdroid/build-reference-apk.sh [git-ref] [--upload]
# 产物：
#   out/fdroid/shizako-fdroid-release.apk（out/ 已被 gitignore）
# 依赖：
#   JDK 21、Android SDK（ANDROID_HOME 或 ANDROID_SDK_ROOT，需有 build-tools;34.0.0）、
#   git、sed、awk、tar；上传另需 python3/python。
#   仓库根需有 signing.properties 与对应 keystore（均已 gitignore）。
#
# 上传参数（--upload）与可选环境变量：
#   上传目标从 recipe 的 Builds.binary URL 推导（%v 替换为该 ref 的 versionName），
#   保证与 F-Droid 下载参考包的地址完全一致。只上传到「已存在」的 Release：
#   本脚本绝不创建 tag 或 Release，也不会改动 Release 标题/说明。
#   GH_TOKEN / GITHUB_TOKEN  GitHub token（需该仓库 contents 写权限）；也可用 GH_TOKEN_FILE 指向存有 token 的文件
#   UPLOAD_PROXY             可选，上传请求的 HTTP 代理（如 http://127.0.0.1:7890）；不设置则沿用环境变量代理
#   CLOBBER=1                允许覆盖远端已存在的同名但内容不同的资产（默认拒绝覆盖并报错）
#   DRY_RUN=1                只读预演：校验本地包与远端 Release/资产现状，不执行任何上传或删除
#   SKIP_BUILD=1             不重新构建，直接对已有的 out/fdroid/shizako-fdroid-release.apk 验指纹并上传
#   GRADLE_FLAGS             追加给 gradlew 的参数（如本地缓存齐全时 GRADLE_FLAGS=--offline）
#   KEEP_WORK=1              保留临时构建目录用于排查
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
cd "$ROOT"
RECIPE="${RECIPE:-$ROOT/tools/fdroid/com.churan.shizako.yml}"

REF="HEAD"
UPLOAD=0
for arg in "$@"; do
  case "$arg" in
    --upload) UPLOAD=1 ;;
    -h|--help) sed -n '2,45p' "${BASH_SOURCE[0]}"; exit 0 ;;
    -*) echo "error: unknown option $arg" >&2; exit 2 ;;
    *) REF="$arg" ;;
  esac
done

if [ ! -f "$RECIPE" ]; then
  echo "error: recipe not found: $RECIPE" >&2
  exit 1
fi

EXPECTED_CERT="$(sed -n 's/^AllowedAPKSigningKeys:[[:space:]]*\([0-9a-fA-F]\{64\}\).*/\1/p' "$RECIPE" | head -1 | tr 'A-F' 'a-z')"
if [ -z "$EXPECTED_CERT" ]; then
  echo "error: AllowedAPKSigningKeys not found in $RECIPE" >&2
  exit 1
fi
BINARY_TEMPLATE="$(awk '
  /^[[:space:]]*binary:[[:space:]]*$/ { if (getline line) { gsub(/^[[:space:]]+|[[:space:]]+$/, "", line); print line; exit } }
  /^[[:space:]]*binary:/ { sub(/^[[:space:]]*binary:[[:space:]]*/, ""); gsub(/[[:space:]]+$/, ""); print; exit }
' "$RECIPE")"
if [ -z "$BINARY_TEMPLATE" ]; then
  echo "error: Builds.binary URL not found in $RECIPE" >&2
  exit 1
fi

# 上传前先确认 token 可用（--upload 且非 DRY_RUN 必需；DRY_RUN 有 token 也会顺带做只读鉴权检查）
TOKEN="${GH_TOKEN:-${GITHUB_TOKEN:-}}"
if [ -z "$TOKEN" ] && [ -n "${GH_TOKEN_FILE:-}" ] && [ -f "$GH_TOKEN_FILE" ]; then
  TOKEN="$(tr -d ' \t\r\n' < "$GH_TOKEN_FILE")"
fi
if [ "$UPLOAD" = "1" ] && [ "${DRY_RUN:-0}" != "1" ] && [ -z "$TOKEN" ]; then
  echo "error: --upload requires GH_TOKEN (or GITHUB_TOKEN / GH_TOKEN_FILE)" >&2
  exit 1
fi

if ! git rev-parse --verify "$REF^{commit}" >/dev/null 2>&1; then
  echo "error: git ref not found: $REF" >&2
  exit 1
fi
REF_COMMIT="$(git rev-parse "$REF^{commit}")"
VERSION="$(git show "$REF:build.gradle" | sed -n 's/.*versionName = "\(.*\)"/\1/p' | head -1)"
if [ -z "$VERSION" ]; then
  echo "error: cannot read versionName from $REF:build.gradle" >&2
  exit 1
fi
BINARY_URL="${BINARY_TEMPLATE//%v/$VERSION}"
echo "ref=$REF commit=$REF_COMMIT version=$VERSION"
echo "binary url (from recipe): $BINARY_URL"

OUT_DIR="$ROOT/out/fdroid"
OUT="$OUT_DIR/shizako-fdroid-release.apk"
mkdir -p "$OUT_DIR"

# SDK / Java / apksigner（构建或验指纹都需要）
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
  [ -x "$JAVA_BIN" ] || JAVA_BIN="$JAVA_HOME/bin/java.exe"
else
  JAVA_BIN="$(command -v java || true)"
fi
if [ -z "$JAVA_BIN" ] || [ ! -x "$JAVA_BIN" ]; then
  echo "error: java not found (set JAVA_HOME to JDK 21)" >&2
  exit 1
fi

if [ "${SKIP_BUILD:-0}" != "1" ]; then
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
    echo "error: signing.properties missing required KEYSTORE_* fields" >&2
    exit 1
  fi
  # signing.gradle 在 manager/ 下解析 KEYSTORE_FILE（通常写作 ../shizako.jks）
  KS_DIR="$(cd "$ROOT/manager/$(dirname "$KS_FILE_PROP")" 2>/dev/null && pwd)" || true
  if [ -z "$KS_DIR" ]; then
    echo "error: keystore directory not found for KEYSTORE_FILE=$KS_FILE_PROP" >&2
    exit 1
  fi
  KS_PATH="$KS_DIR/$(basename "$KS_FILE_PROP")"
  if [ ! -f "$KS_PATH" ]; then
    echo "error: keystore not found: $KS_PATH" >&2
    exit 1
  fi

  # 工作目录放在仓库 out/（ASCII 路径）下：Windows 用户目录含中文时 Gradle 会出问题
  WORK="$(mktemp -d "$ROOT/out/fdroid-ref.XXXXXX")"
  cleanup() { rm -rf "$WORK" 2>/dev/null || true; }
  trap cleanup EXIT
  if [ "${KEEP_WORK:-0}" = "1" ]; then
    echo "KEEP_WORK=1: workdir will be kept at $WORK"
    trap - EXIT
  fi

  git archive "$REF" | tar -x -C "$WORK"

  # 与 recipe prebuild 一致（prebuild 工作目录为 manager/）
  sed -i -e '/signing.gradle/d' "$WORK/manager/build.gradle"
  sed -i -e '/signingConfig signingConfigs.sign/d' "$WORK/manager/build.gradle"
  sed -i -e '/compileSdkExtension/d' "$WORK/build.gradle"

  # Windows 默认 TEMP 常落在含中文的用户目录，AGP prefab 批处理经 cmd.exe 会乱码失败
  WORK_TMP_POSIX="$WORK/.tmp"
  mkdir -p "$WORK_TMP_POSIX"
  WORK_TMP="$WORK_TMP_POSIX"
  if command -v cygpath >/dev/null 2>&1; then
    WORK_TMP="$(cygpath -w "$WORK_TMP_POSIX")"
  fi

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

  rm -f "$OUT"
  export FDROID_KS_PASS="$KS_PASS" FDROID_KS_KEY_PASS="$KS_KEY_PASS"
  "$JAVA_BIN" -jar "$APKSIGNER_JAR" sign \
    --ks "$KS_PATH" --ks-key-alias "$KS_ALIAS" \
    --ks-pass env:FDROID_KS_PASS --key-pass env:FDROID_KS_KEY_PASS \
    --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
    --out "$OUT" "$UNSIGNED"
  unset FDROID_KS_PASS FDROID_KS_KEY_PASS
else
  echo "SKIP_BUILD=1: reusing $OUT"
fi

if [ ! -f "$OUT" ]; then
  echo "error: reference APK not found: $OUT" >&2
  exit 1
fi
CERT="$("$JAVA_BIN" -jar "$APKSIGNER_JAR" verify --print-certs "$OUT" \
  | sed -n 's/^Signer #1 certificate SHA-256 digest: //p' | tr 'A-F' 'a-z')"
echo "cert: $CERT"
if [ "$CERT" != "$EXPECTED_CERT" ]; then
  echo "error: signer certificate ($CERT) does not match AllowedAPKSigningKeys ($EXPECTED_CERT)" >&2
  if [ "${SKIP_BUILD:-0}" != "1" ]; then rm -f "$OUT"; fi
  exit 1
fi
sha256sum "$OUT" 2>/dev/null || true

if [ "$UPLOAD" != "1" ]; then
  echo "OK: $OUT"
  exit 0
fi

# 上传：目标完全由 recipe 的 binary URL 决定；只传已存在 Release 的资产，绝不建 Release/tag
PY_BIN="${PYTHON_BIN:-}"
if [ -z "$PY_BIN" ]; then
  if command -v python3 >/dev/null 2>&1 && python3 -c 'import sys' >/dev/null 2>&1; then
    PY_BIN=python3
  else
    PY_BIN=python
  fi
fi

export FDROID_UPLOAD_URL="$BINARY_URL" FDROID_UPLOAD_FILE="$OUT" FDROID_UPLOAD_TOKEN="$TOKEN"
export FDROID_UPLOAD_CLOBBER="${CLOBBER:-0}" FDROID_UPLOAD_DRY_RUN="${DRY_RUN:-0}" FDROID_UPLOAD_PROXY="${UPLOAD_PROXY:-}"
"$PY_BIN" - <<'PYEOF'
import hashlib, json, os, sys, urllib.error, urllib.parse, urllib.request

url = os.environ['FDROID_UPLOAD_URL']
apk = os.environ['FDROID_UPLOAD_FILE']
token = os.environ['FDROID_UPLOAD_TOKEN']
clobber = os.environ['FDROID_UPLOAD_CLOBBER'] == '1'
dry_run = os.environ['FDROID_UPLOAD_DRY_RUN'] == '1'
proxy = os.environ.get('FDROID_UPLOAD_PROXY') or ''

u = urllib.parse.urlparse(url)
parts = [p for p in u.path.split('/') if p]
# 期望路径：/<owner>/<repo>/releases/download/<tag>/<asset>
if u.scheme != 'https' or u.netloc != 'github.com' or len(parts) != 6 \
        or parts[2] != 'releases' or parts[3] != 'download':
    sys.exit(f'error: binary URL is not a GitHub release download URL: {url}')
owner, repo, tag = parts[0], parts[1], urllib.parse.unquote(parts[4])
asset = urllib.parse.unquote(parts[5])

if proxy:
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({'http': proxy, 'https': proxy}))
else:
    opener = urllib.request.build_opener()

def req(method, api_url, data=None, headers=None, raw=False):
    h = {'User-Agent': 'shizako-fdroid-reference', 'Accept': 'application/vnd.github+json'}
    if token:
        h['Authorization'] = 'Bearer ' + token
    if headers:
        h.update(headers)
    r = urllib.request.Request(api_url, data=data, headers=h, method=method)
    try:
        with opener.open(r, timeout=60) as resp:
            body = resp.read()
            return resp.status, dict(resp.headers), (body if raw else (json.loads(body) if body else {}))
    except urllib.error.HTTPError as e:
        detail = e.read().decode('utf-8', 'replace')[:400]
        sys.exit(f'error: GitHub API {method} {api_url} failed: HTTP {e.code} {detail}')

api = f'https://api.github.com/repos/{owner}/{repo}'
st, hdrs, rel = req('GET', f'{api}/releases/tags/{urllib.parse.quote(tag, safe="")}')
print(f'release id={rel["id"]} tag={rel["tag_name"]} draft={rel.get("draft")}')
if dry_run:
    print('DRY_RUN=1: no upload or delete performed')

data = open(apk, 'rb').read()
local_sha = hashlib.sha256(data).hexdigest()
existing = next((a for a in rel.get('assets', []) if a['name'] == asset), None)

if existing:
    remote_sha = (existing.get('digest') or '').replace('sha256:', '').lower()
    if remote_sha == local_sha:
        print(f'Remote asset already identical (sha256={local_sha}); nothing to do.')
        sys.exit(0)
    if not clobber:
        sys.exit(f'refused: remote asset {asset} already exists with different content '
                 f'(remote={remote_sha or "unknown"}, local={local_sha}). Set CLOBBER=1 to replace.')
    print(f'existing asset differs (remote={remote_sha or "unknown"}); CLOBBER=1 allowed')
    if not dry_run:
        req('DELETE', f'{api}/releases/assets/{existing["id"]}')

if dry_run:
    print(f'DRY_RUN would upload {asset} ({len(data)} bytes, sha256={local_sha}) to release {tag}')
    sys.exit(0)

up_url = (f'https://uploads.github.com/repos/{owner}/{repo}/releases/{rel["id"]}/assets'
          f'?name={urllib.parse.quote(asset)}')
st, _, uploaded = req('POST', up_url, data=data, headers={'Content-Type': 'application/vnd.android.package-archive'})
if st not in (200, 201):
    sys.exit(f'error: unexpected upload status {st}')
print(f'uploaded: {uploaded.get("browser_download_url")}')
print(f'sha256: {local_sha}')
PYEOF
