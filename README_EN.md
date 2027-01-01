<div align="center">

<img src="docs/assets/banner.jpg" alt="Silhouette banner illustration of Shizako" width="820" />

# Shizako

## Borrow privileged Android APIs through your catgirl assistant — no root, no flashing

*让猫耳看板娘替你「借」系统权限 —— 不 Root、不刷机*

[简体中文](README.md) | **English**

Android privileged manager built on the Shizuku API · by [Churan](https://github.com/cr1437)

<a href="https://repo.tinix.ai/en/project/cr1437-shizako-90a80d85-d4fd-46cb-90cb-1d10067bab19#1"><img src="docs/shizako-tinix-badge-shizuku-api.svg" alt="TiniX Repo Trending: #1 Repository of the Week (#shizuku-api weekly topic winner)" width="336" height="78" /></a> <a href="https://repo.tinix.ai/en/project/cr1437-shizako-90a80d85-d4fd-46cb-90cb-1d10067bab19#1"><img src="docs/shizako-tinix-badge-rootless.svg" alt="TiniX Repo Trending: #1 Repository of the Week (#rootless weekly topic winner)" width="336" height="78" /></a><br /><br />
<a href="https://repo.tinix.ai/en/project/cr1437-shizako-90a80d85-d4fd-46cb-90cb-1d10067bab19#1"><img src="docs/shizako-tinix-badge-mascot.svg" alt="TiniX Repo Trending: #1 Repository of the Week (#mascot weekly topic winner)" width="336" height="78" /></a>

<!-- Except for the official F-Droid download badge, all badges are self-hosted under docs/
     and referenced with relative paths so they load reliably even where shields.io is blocked.
     The three changing metrics
     (version / downloads / star) are regenerated automatically by
     .github/workflows/badges.yml on a schedule and after every release. -->
[![Version](docs/badge-version.svg)](https://github.com/cr1437/Shizako/releases)
[![Downloads](docs/badge-downloads.svg)](https://github.com/cr1437/Shizako/releases)
[![Star](docs/badge-star.svg)](https://github.com/cr1437/Shizako)
[![Platform](docs/badge-platform.svg)](https://github.com/cr1437/Shizako/releases)
[![Uses](docs/badge-based-on.svg)](https://github.com/RikkaApps/Shizuku-API)
[![License](docs/badge-license.svg)](LICENSE)

[<img src="docs/assets/icons/readme/book-open.svg" width="15" height="15" alt="" /> Website](https://cr1437.github.io/Shizako/) · [<img src="docs/assets/icons/readme/download.svg" width="15" height="15" alt="" /> Download latest](https://github.com/cr1437/Shizako/releases) · [<img src="docs/assets/icons/readme/download.svg" width="15" height="15" alt="" /> Get it on F-Droid](https://f-droid.org/packages/com.churan.shizako/) · [<img src="docs/assets/icons/readme/message-circle.svg" width="15" height="15" alt="" /> Report an issue](https://github.com/cr1437/Shizako/issues) · <img src="docs/assets/icons/readme/star.svg" width="15" height="15" alt="" /> Star her

</div>

---

> "Hi, I'm **Shizako** `(ฅ'ω'ฅ)`
>
> Your phone is full of 'system-only' goodies — silent installs, freezing apps, tweaking
> permissions, reading system settings — that only the system itself can touch. Root gets
> you the key, sure, but at what cost: brick warnings, warranty gone, banking apps turning
> their back on you.
>
> So I took another road: I run a small privileged process for you (wake me up over wireless
> debugging, USB or root), then **lend** that privilege to the apps you trust. Lend, not give —
> every app needs your explicit nod for a pass, and you can revoke it any time."

---

## <img src="docs/assets/icons/readme/star.svg" width="20" height="20" alt="" /> Honors

- **TiniX Repo Trending weekly leaderboard**: on the November 4, 2026 weekly chart, Shizako took **#1 Repository of the week** in four topics — `shizuku-api`, `rootless`, `mascot` and `catgirl` — with 10 weekly achievements recorded in total. [View the honors page](https://repo.tinix.ai/en/project/cr1437-shizako-90a80d85-d4fd-46cb-90cb-1d10067bab19#1)

---

## <img src="docs/assets/icons/readme/zap.svg" width="20" height="20" alt="" /> What she can do

| Feature | Description |
|------|------|
| Root-free privilege | Near-root powers through ADB / wireless debugging — no disassembly, no flashing, no cold sweat |
| Permission passes | Every app needs your explicit approval on first connect; revoke any time |
| Official ecosystem | Apps written against the official Shizuku-API connect **without changing a single line** |
| Dhizuku mode | Optional Device Owner mode for Dhizuku-API apps; persistent privilege with no root or wireless debugging, but it does not start the Shizuku-compatible main service; supports transferring Device Owner to another app |
| Three UI styles | Switch freely between **Material 3 (Expressive), Liquid Glass and Miuix**; custom wallpapers (glass-pipeline styles), preset theme colors, system dynamic color (Android 12+) and pure-black night theme; Miuix falls back to solid surfaces on Android 13 and below |
| Onboarding wizard | Step-by-step first-run guide (language, UI style, permissions, activation method and wake-up inside the guide); disclaimer requires a 10-second countdown plus checkbox confirmation |
| Main service and privilege modes | Root / wireless debugging / PC ADB start the main service; Dhizuku (Device Owner) separately provides persistent privileges to Dhizuku-API apps |
| Privileged storage proxy | The server exposes a restricted file API as shell/root: layered fallback (direct / shell / run-as / content) + canonical root allowlist & symlink re-checks + full audit; third-party apps need a separate per-app grant |
| Install trust list + batch queue | Trusted callers and system callers install with privilege; single plain APKs from untrusted callers go to the system installer when available, while XAPK / APKS, batches or unavailable system installer go to the manual queue |
| EXEC_SHELL automation | Broadcast entry with token bound to package name and certificate; on Android 14+ also verifies the system broadcast sender package, with results returned to the token-bound package (settings entry shown in advanced mode) |
| Batch grants / templates | Multi-select grant and revoke with impact confirmation, built-in + custom templates, SAF export / import |
| Recommended app downloads | Download common tools (Brevent, BlackBox / 小黑屋, Ice Box, Island, Scene, Hail) directly inside the app (GitHub build only; each target app still requests permission itself at runtime) |
| Compatibility bridge | Built-in provider relay, zero-change connection for Shizuku-API clients; only its own authority — **no upstream identity is taken** |
| Tasker support | Broadcasts to start / stop the service, activate Dhizuku, query status, trigger downloads |
| API audit | Full record of which app called which privileged API (including storage proxy / installer / automation details), viewable in settings |
| Auto update | GitHub build checks by default when returning to foreground (60s debounce, can be disabled in settings) and shows an in-app downloadable dialog; switches to fallback mirrors for version checks when GitHub is blocked (in-app self-update is disabled in F-Droid builds) |
| Crash logs | Crashes are written to the app's external private dir and exported as a copy to public `Download/Shizako-crash-*.txt` |

---

## <img src="docs/assets/icons/readme/package.svg" width="20" height="20" alt="" /> Installer: trust list + batch queue

- **Privileged direct install**: apps in the trust list, Shizako itself and system callers (uid 1000 / `android`)
  install with privilege; the decision order is fixed (caller first, then policy, installation last). The trust
  list is maintained in "Settings → Installer → Trusted install sources".
- **External requests**: apps outside the trust list cannot use privileged silent install. A single plain APK
  (including `.apk.1`) goes to the system installer when available (with "install unknown apps" allowed);
  XAPK / APKS, multiple files or an unavailable system installer open Shizako's manual queue and require the
  user to press Start. If the caller identity cannot be determined (including an unavailable `launchedFromUid`)
  or the package/UID/signature does not match the trust record, the request is denied outright.
- **Batch queue**: submit several packages at once — sequential, one failure doesn't stop the batch,
  pausable / cancellable / retryable; supports plain APK, WeChat-style `.apk.1`, XAPK (with splits and OBB),
  and APKS (bundletool output).
- **History**: every install records source, format, duration, result and failure reason, keeping up to 200 entries.

---

## <img src="docs/assets/icons/readme/terminal.svg" width="20" height="20" alt="" /> Automation: EXEC_SHELL

- Broadcast action `com.churan.shizako.action.EXEC_SHELL`, handled by the standalone `ExecShellReceiver`,
  requiring an explicit component + valid token, and checking that the token's bound package signature matches;
- **Sender identity verification**: on Android 14 (API 34)+, the system-provided broadcast sender package/UID
  must match the token-bound package and missing sender info fails closed. On Android 7–13 (API 24–33) the system
  does not expose a broadcast sender package, so only static token + bound-package signature checks run (a leaked
  token there could trigger execution, but its output is never delivered to the attacker);
- results come back via `com.churan.shizako.action.EXEC_SHELL_RESULT` addressed to the **token-bound package**
  (`setPackage`), not broadcast to arbitrary listeners;
- tokens are generated and rotated in "Settings → Automation" (**visible only in advanced mode**; hidden in the
  default simple mode). The command's first word must be whitelisted (`am` does not allow `amx`), with a timeout
  limit (5–300s).

---

## <img src="docs/assets/icons/readme/menu.svg" width="20" height="20" alt="" /> Batch grants and permission templates

- Long-press in the app list (or the top-right "Select" menu) for multi-select, batch grant / revoke with
  impact confirmation, progress and a result report;
- 3 built-in templates (**Read-only shell, Installer only, Module management**) + custom templates, with SAF
  export / import (rename / skip / overwrite on conflict; built-in templates cannot be overwritten);
- every batch operation is written to the audit log (with a batch ID) with grant snapshots; review and undo a
  batch in the "Batch history" section at the bottom of the "Permission templates" page (items without a
  snapshot are marked skipped rather than removing grants blindly).

---

## <img src="docs/assets/icons/readme/smartphone.svg" width="20" height="20" alt="" /> Get her home

### Step 1: Adopt

[<img src="https://f-droid.org/badge/get-it-on.png"
    alt="Get it on F-Droid"
    height="80">](https://f-droid.org/packages/com.churan.shizako)

Download the latest APK from [Releases](https://github.com/cr1437/Shizako/releases), or install it from [F-Droid](https://f-droid.org/packages/com.churan.shizako/).

The version currently published on F-Droid (`zako4.21-f`) is still built and signed by F-Droid's own key, may lag behind GitHub, and has a different signature from GitHub release builds — the two channels cannot install over each other, so update within the channel you installed from. Migration to "reproducible builds + developer signing" is in progress (once merged, new F-Droid builds will use the developer certificate below, matching GitHub packages; moving from an old F-Droid-signed install to that key will require one uninstall/reinstall).

### Step 2: Wake her up

| Method | Requirement | For |
|----------|------|---------|
| Wireless debugging | Android 11+, enable wireless debugging and scan / pair | You who can't be bothered with a cable |
| PC ADB | Run the in-app `adb` command on a computer once; no version limit | You with a computer nearby |
| Root | Wake her straight from an existing root environment | The hardcore rooted player |
| Dhizuku (Device Owner, optional) | Run `adb shell dpm set-device-owner com.churan.shizako/moe.shizuku.manager.dhizuku.DhizukuAdminReceiver` on a computer once (no accounts allowed on the device). Dhizuku-API apps can then borrow Device Owner privileges without root or wireless debugging; this does not start the main service used by regular Shizuku-API apps | You need Dhizuku-API privileges |

A step-by-step illustrated guide lives on the [website activation page](https://cr1437.github.io/Shizako/act/);
the flow matches upstream Shizuku, so the [upstream setup guide](https://shizuku.rikka.app/guide/setup/)
also applies with Shizuku swapped for Shizako.

**Xiaomi / Redmi (MIUI) Device Owner note:** If the component matches the command above but `dpm` reports `SecurityException: Calling identity is not authorized`, Android is rejecting the ADB shell at its caller-authorization check, before it examines Shizako's admin receiver. This is a vendor restriction that no in-app Shizako toggle can bypass. First try enabling “USB debugging (Security settings)” and “Install via USB” in Developer options (names vary by MIUI version), following the [Tasker MIUI guidance](https://tasker.joaoapps.com/userguide/en/help/ah_device_owner.html). If those toggles require a Xiaomi account, sign in as required to enable them, then sign out and remove every account on the device before retrying the original command. Other errors such as `already some accounts on the device` or `Unknown admin` have different causes and need different fixes.

### Step 3: Hand out passes

Open the app you want to authorise and Shizako shows the permission dialog — agree, and the power is theirs;
decline, and it's a polite goodbye. Every pass is recorded and revocable from settings at any time.

---

## <img src="docs/assets/icons/readme/plug.svg" width="20" height="20" alt="" /> Ecosystem compatibility

### A manager built on the Shizuku API

The `api/` directory vendors the full [Shizuku-API](https://github.com/RikkaApps/Shizuku-API) source
(MIT License). The wire protocol, interfaces and calling conventions are the same as upstream — the exact
changes are documented in [api/SHIZAKO-CHANGES.md](api/SHIZAKO-CHANGES.md).

### Official apps connect directly

Shizako uses the Shizuku API to communicate with the privileged service. Apps written against the official `dev.rikka.shizuku:api` (MT Manager, Ice Box,
SystemUI Tuner, …) connect **with no code changes and no recompilation**:

| App written against | Official Shizuku | Shizako |
|----------|:---:|:---:|
| official `dev.rikka.shizuku:api` | <img src="docs/assets/icons/readme/shield-check.svg" width="16" height="16" alt="" /> | <img src="docs/assets/icons/readme/shield-check.svg" width="16" height="16" alt="" /> |
| this repo's `api/` | <img src="docs/assets/icons/readme/shield-check.svg" width="16" height="16" alt="" /> | <img src="docs/assets/icons/readme/shield-check.svg" width="16" height="16" alt="" /> |

The server only checks "did it request permission", not "which permission name"; first connection still
shows the authorisation dialog — your nod is what counts.

### Dhizuku compatibility: she is her own Device Owner

- This path provides the Dhizuku-API Device Owner channel only; the regular Shizuku-compatible main service still requires Root, wireless debugging, or computer ADB
- Once set as Device Owner, Dhizuku-API apps use Shizako as Dhizuku, **without code changes**
- Privilege forwarding happens entirely inside the Shizako process; the system sees Shizako as the caller —
  no system-binder backdoor is opened for third parties
- Every Dhizuku-API app gets an authorisation dialog on first use, lands in the local whitelist, and can be
  revoked on the "Dhizuku-authorized apps" page
- The compatibility layer is written independently (wire protocol aligned with Dhizuku-API), does not depend
  on the GPL Dhizuku-API library, and Shizako stays Apache-2.0
- Supports transferring Device Owner to another app: on the "Apps → Dhizuku apps" tab tap "Transfer device
  owner" (Android 9+; target must be an installed Device Admin declaring `<support-transfer-ownership />`).
  After transfer succeeds, Dhizuku mode turns off automatically and the local whitelist is cleared. Shizako
  itself also declares `<support-transfer-ownership />`, so it can receive ownership from another owner.

### <img src="docs/assets/icons/readme/shield-check.svg" width="19" height="19" alt="" /> Coexistence with official Shizuku, and verifying official builds

Shizako uses its **own** package name (`com.churan.shizako`) and permission names, and only declares its own
provider authority `com.churan.shizako.shizuku`. It does **not** use the upstream package name
`moe.shizuku.privileged.api`, the `Shizuku` app name, `moe.shizuku.manager.permission.*` permissions, the
upstream provider authority or the upstream icons, so it can be installed alongside official Shizuku.
(Historically the GitHub build bundled a "compatibility stub" occupying the upstream package name to please
clients that hard-code the old name; that scheme is removed entirely — it verbatim violated the upstream
Apache-2.0 §6 additional terms and was indistinguishable from a renamed repack from the outside.)

#### Official build signing certificate

Official builds on GitHub Releases are all signed with the same release certificate:

| Item | Value |
| --- | --- |
| Subject | `CN=Shizako, OU=Churan, O=Churan, L=Beijing, ST=Beijing, C=CN` |
| SHA-256 | `515BAF0C727F2AFBABA8A22379A05F8F2CC98682E5BEB24FB166565ACC9F9C8A` |

Verify with `apksigner verify --print-certs shizako-*.apk` or the in-app "Settings → About" fingerprint.
A mismatch means the APK was re-signed — do not install or authorise it. F-Droid builds are re-signed by
F-Droid and differ by design.

---

## <img src="docs/assets/icons/readme/palette.svg" width="20" height="20" alt="" /> The mascot

<div align="center">
<img src="manager/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="Shizako logo" />
</div>

Shizako-chan: white hair, cat ears, a crescent hairpin — a "catgirl system assistant hugging a terminal".
The project icon, in-app copy and promo materials are all built around her.

> Official blessing: feel free to use her as a reaction image (ˊᗜˋ*), just don't use her for evil.

---

## <img src="docs/assets/icons/readme/key-round.svg" width="20" height="20" alt="" /> For developers

### Option 1: Connect directly (recommended)

The official `dev.rikka.shizuku:api` already talks to both managers — **you don't have to change anything**.
Full walkthrough in [docs/API.md](docs/API.md): dependency setup, permission requests, binder lifecycle,
AIDL user-service examples.

### Option 2: Source integration

Vendor the `api/` directory into your project:

```gradle
// settings.gradle
include ':aidl', ':shared', ':api', ':provider'
project(':aidl').projectDir = file('api/aidl')
project(':shared').projectDir = file('api/shared')
project(':api').projectDir = file('api/api')
project(':provider').projectDir = file('api/provider')

// app/build.gradle
implementation project(':api')
implementation project(':provider')
```

The code reads exactly like the official API: `Shizuku.bindUserService(...)`, `Shizuku.requestPermission(...)`
work as-is.

### Storage proxy (for trusted third parties)

The server exposes an `IStorageProxy` interface (list / open / tar pack / safe extract / copy / delete /
mkdir / exists). A third-party app needs **both**:

1. a normal Shizuku grant in Shizako;
2. its per-app switch turned on separately in the page opened from the overflow (⋮) menu -> "Storage proxy"
   on the App management page (per-app switches, no global master switch).

Every call writes an audit line (caller uid, operation, path digest, result, duration). Local paths must stay
under an allowlist of 8 allowed root directories (`/data/data`, `/sdcard`, etc.) with canonical path resolution
and symlink re-checks; `..`, control chars and shell metacharacters are rejected. Copy/delete also refuse
copying a directory into its own subdirectory, and write-mode opens refuse `content://` URIs.

---

## <img src="docs/assets/icons/readme/cpu.svg" width="20" height="20" alt="" /> Build it yourself

```bash
git clone https://github.com/cr1437/Shizako.git
cd Shizako
./gradlew :manager:assembleRelease
```

| Dependency | Version |
|------|------|
| JDK | **21** (root `build.gradle` sets `VERSION_21`, `manager` uses `jvmTarget = "21"`; no toolchain is declared — it uses `JAVA_HOME`, and **17 won't compile**) |
| Android SDK | `compileSdk = 37` (`compileSdkMinor = 2`, platform `android-37.2`), targetSdk 36, minSdk 24; build-tools `37.0.0` |
| NDK | 29.0.14206865 |
| CMake | 3.31.0+ (`version = "3.31.0+"` in `manager/build.gradle`) |

- Aliyun Maven mirrors are preconfigured, no extra proxy needed (automatically switched to official repos for `-Pfdroid` builds)
- `./gradlew :manager:assembleRelease -Pfdroid` builds the F-Droid variant (versionName suffixed with `-f`, in-app update and recommended-app downloads disabled)
- Output lands in `manager/build/outputs/apk/release/`; release builds ship the Baseline Profile under `assets/dexopt/`
- Without `signing.properties` it falls back to the debug key (fine for personal use; **releases must use the project key** or users can't update over it)
- Deeper build / test notes in [docs/BUILD.md](docs/BUILD.md)

### Tasker / MacroDroid broadcasts (adb shell / root only)

The first 8 actions in the table below are handled by `TaskerReceiver`, protected by `INTERACT_ACROSS_USERS_FULL`: only adb shell (uid 2000) or root can send them, and ordinary third-party apps (including Tasker / MacroDroid not running as root/shell) are rejected by the system. Send them from an adb shell or root environment with `am broadcast -n com.churan.shizako/moe.shizuku.manager.receiver.TaskerReceiver`; `DOWNLOAD_UPDATE` accepts HTTPS URLs only. The last row, `EXEC_SHELL`, is handled by the separate `ExecShellReceiver` — **not** protected by `INTERACT_ACROSS_USERS_FULL` — and is guarded by token + package/signature checks (see the "Automation: EXEC_SHELL" section above).

| Action | Effect |
|--------|------|
| `com.churan.shizako.action.START` | Start the service with the last-used method |
| `com.churan.shizako.action.STOP` | Stop the service |
| `com.churan.shizako.action.START_ROOT` | Start with root |
| `com.churan.shizako.action.START_ADB` | Start with wireless debugging |
| `com.churan.shizako.action.ACTIVATE_DHIZUKU` | Activate Device Owner mode in one tap (requires the Dhizuku mode toggle enabled and the Shizuku main service running) |
| `com.churan.shizako.action.QUERY_STATUS` | Query status (ordered broadcast returns `running`, `dhizuku`) |
| `com.churan.shizako.action.DOWNLOAD_UPDATE` | Download the HTTPS APK pointed to by the `url` extra with the built-in downloader (disabled in F-Droid builds) |
| `com.churan.shizako.action.NOTIFY_INSTALL` | Show a tappable notification to install the latest APK in Download |
| `com.churan.shizako.action.EXEC_SHELL` | Privileged command execution (handled by `ExecShellReceiver`, not `TaskerReceiver`; token + bound-package signature, plus sender verification on Android 14+, see the automation section) |

---

## <img src="docs/assets/icons/readme/book-open.svg" width="20" height="20" alt="" /> Source layout

**11 Gradle modules** (as listed in `settings.gradle`): 5 at the repository root (`:manager`, `:server`, `:starter`, `:shell`, `:common`) plus 6 inside `api/` (`:aidl`, `:rish`, `:shared`, `:api`, `:provider`, `:server-shared`).

```
Shizako/
├── manager/          Android app itself (`:manager`, Kotlin) — UI, onboarding, Dhizuku, installer, automation
│   └── storage/      Storage-proxy client and third-party grants
├── server/           Privileged service process (`:server`, Java, runs as shell / root)
│   └── storage/      Privileged storage proxy implementation
├── starter/          Service starter (`:starter`, spawns the server process)
├── shell/            Builds rish_shizuku.dex (`:shell`, packaged into the APK)
├── common/           Shared utilities module (`:common`, BuildUtils / OsUtils)
├── api/              Vendored Shizuku-API (MIT) — 6 Gradle submodules:
│   ├── aidl/           AIDL interface definitions (`:aidl`)
│   ├── rish/           Native part of the rish CLI (`:rish`)
│   ├── shared/         Constants shared by client and server (`:shared`)
│   ├── api/            Client library (rikka.shizuku.Shizuku, `:api`)
│   ├── provider/       Client-side ShizukuProvider (`:provider`)
│   └── server-shared/  Shared server base classes (`:server-shared`)
├── tools/            Project scripts (e.g. `tools/md2html.py` generating the website)
└── docs/             Docs, website and artwork
```

> The 6 modules inside `api/` have their `projectDir` rewritten to `api/<name>` in `settings.gradle`,
> which is why there are no top-level folders named `aidl` or `api` matching `:aidl`/`:api` directly there.
> Hidden-API compile-time stubs come from the Maven dependency `dev.rikka.hidden:stub` (see the version
> catalog in `settings.gradle`), not a local module.

---

## <img src="docs/assets/icons/readme/message-circle.svg" width="20" height="20" alt="" /> FAQ

<details>
<summary><b>Q: Does it need root?</b></summary>

A: No. Wireless debugging / USB is enough; root also works and gives more options, but it's never required.

</details>

<details>
<summary><b>Q: What's the relationship with Shizuku?</b></summary>

A: It's Shizuku-API ecosystem compatible — apps built with the official SDK connect with zero changes.
Per upstream licensing it uses its own package and permission names and takes no upstream authority, so it
coexists with official Shizuku on the same device; on top of that it adds Dhizuku compatibility,
one-click injection, storage proxy and other features of its own.

</details>

<details>
<summary><b>Q: How does a third-party tool use the storage proxy?</b></summary>

A: Give it a normal Shizuku grant first, then turn on its switch separately in the "Storage proxy" page
opened from the overflow (⋮) menu on the App management page. With a Shizuku grant but without the switch,
the API refuses explicitly and records the audit line.

</details>

<details>
<summary><b>Q: Can it coexist with official Shizuku?</b></summary>

A: Yes. Shizako's provider only declares its own authority and never collides with official Shizuku.
Install both and grant each separately.

</details>

<details>
<summary><b>Q: Is it safe to authorise apps?</b></summary>

A: Every app needs your explicit nod for a pass; the whitelist is local and revocable any time. Dhizuku
privilege forwarding stays inside the Shizako process, and the storage proxy needs a separate grant plus
per-call audit.

</details>

<details>
<summary><b>Q: Which Android versions are supported?</b></summary>

A: Android 7.0+ runs; wireless-debugging activation requires Android 11+.

</details>

<details>
<summary><b>Q: Pairing is stuck at "Searching for pairing service" and the port field is unusable?</b></summary>

A: Automatic discovery relies on mDNS multicast. On GrapheneOS with VPN on, multicast never reaches the
app; some Huawei / HarmonyOS devices block it too — auto-discovery will fail there by design. The port
field in the pairing dialog is always visible and typeable: read the **pairing port** from
"Developer options → Wireless debugging → Pair device with pairing code" and enter it together with the
code. If adbd is already listening on a fixed port (say 5555), you can also skip pairing entirely with
"Manual connect port" on the activation page.

</details>

<details>
<summary><b>Q: Play Protect warns "This app might be harmful" during install — is it a virus?</b></summary>

A: No. Shizako is sideloaded and has abilities like "download and install", "spawn a privileged process via
app_process" and "Device Owner", so Play Protect's heuristics easily flag Shizuku-ecosystem tools — the
decision happens on Google's side and cannot be disabled from code. Check in this order: ① download only
from [Releases](https://github.com/cr1437/Shizako/releases) or
[F-Droid](https://f-droid.org/packages/com.churan.shizako/); for GitHub builds, verify the certificate SHA-256
`515baf0c…9f9c8a` with `apksigner verify --print-certs <apk>` (F-Droid builds are built and signed by F-Droid);
② if you have an Actions artifact (debug
key) or a package from an unknown source, switch to a properly signed build; ③ once verified, tap
"More details → Install anyway" in the Play Protect prompt, or turn off "Scan apps" in
"Settings → Google → Security → Play Protect" (this weakens device protection and isn't recommended long
term). The verdict belongs to Google; you can submit a false-positive appeal following the
[official guidance](https://developers.google.com/android/play-protect/warning-dev-guidance), but the
process is one-way with no promised outcome or timeline.

</details>

<details>
<summary><b>Q: Why does the package request so many "dangerous permissions"?</b></summary>

A: All are needed for features: `QUERY_ALL_PACKAGES` lists installed apps (grant list, app management,
downloads, etc.); `WRITE_SECURE_SETTINGS` enables one-tap wireless debugging and accessibility management;
DeviceAdmin is Dhizuku mode itself; `com.churan.shizako.permission.STORAGE_PROXY` is a capability-marker
permission declared for third-party apps to request (Shizako itself does not request it — the real gate is
Shizuku authorisation plus the per-app switch on the in-app "Storage proxy" page). The app never uses them
silently in the background, and the permission whitelist is local and revocable.

</details>

<details>
<summary><b>Q: Why is she so cute?</b></summary>

A: Because the author raised her as a daughter (affirmed).

</details>

---

## <img src="docs/assets/icons/readme/star.svg" width="20" height="20" alt="" /> Credits

- [RikkaApps/Shizuku](https://github.com/RikkaApps/Shizuku) and its contributors — Shizako's core comes from here
- [RikkaApps/Shizuku-API](https://github.com/RikkaApps/Shizuku-API) — the client communication library
- Everyone who starred Shizako-chan

## <img src="docs/assets/icons/readme/github.svg" width="20" height="20" alt="" /> Feedback

| Channel | Link |
|------|------|
| GitHub Issues | [Issues](https://github.com/cr1437/Shizako/issues) |
| QQ feedback | [891276089](https://qm.qq.com/cgi-bin/qm/qr?k=891276089) |
| QQ community | [1104445003](https://qm.qq.com/cgi-bin/qm/qr?k=1104445003) |

## <img src="docs/assets/icons/readme/shield-check.svg" width="20" height="20" alt="" /> License

This project inherits the upstream [Apache License 2.0](LICENSE); see also [NOTICE](NOTICE).

- Original project copyright: RikkaApps; Shizako modifications copyright: Churan
- No use of the upstream `Shizuku` name, the `moe.shizuku.privileged.api` package, the
  `moe.shizuku.manager.permission.*` permissions, the upstream provider authority or upstream icons
- The `api/` directory follows its own MIT License

### Name and artwork (brand)

Following the same form as the upstream Apache-2.0 §6 addendum, this project declares:

- **Forbidden** to use `Shizako` (including `Shizako+`, `Shizako Plus`, `Shizako Pro` or any confusingly
  similar variant) as the name of a third-party app, or as part of its package name, application id or
  permission names;
- **Forbidden** to use this project's mascot artwork or launcher icons
  (`manager/src/main/res/mipmap*/ic_launcher*.png` and all related assets) for anything other than
  displaying Shizako itself;
- **Forbidden** to distribute any non-official build under the application id `com.churan.shizako`.

In other words: the code is (and is welcome to be) forked — **change the name, icons and package name**.
That satisfies Apache-2.0 and lets users tell official builds apart at a glance, which is the most
effective anti-impersonation step of all.

---

<div align="center">

> <img src="docs/assets/icons/readme/star.svg" width="18" height="18" alt="" /> **Like Shizako-chan? Star before you go** — every star is cat food `(ฅ'ω'ฅ)`
>
> [Feed her a Star →](https://github.com/cr1437/Shizako)

</div>
