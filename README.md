<div align="center">

<img src="docs/assets/banner.jpg" alt="Shizako 酱的剪影横幅插画" width="820" />

# Shizako

## 让猫耳看板娘替你「借」系统权限 —— 不 Root、不刷机

*Your catgirl assistant for privileged Android APIs — no root, no drama.*

**简体中文** | [English](README_EN.md)

使用 [Shizuku API](https://github.com/RikkaApps/Shizuku-API) 的 Android 特权管理器，兼容 Shizuku-API 生态 · 作者 [初然](https://github.com/cr1437)

<a href="https://repo.tinix.ai/en/project/cr1437-shizako-90a80d85-d4fd-46cb-90cb-1d10067bab19#1"><img src="docs/shizako-tinix-badge-shizuku-api.svg" alt="TiniX Repo Trending：#1 Repository of the Week（#shizuku-api 话题周榜第一）" width="336" height="78" /></a> <a href="https://repo.tinix.ai/en/project/cr1437-shizako-90a80d85-d4fd-46cb-90cb-1d10067bab19#1"><img src="docs/shizako-tinix-badge-rootless.svg" alt="TiniX Repo Trending：#1 Repository of the Week（#rootless 话题周榜第一）" width="336" height="78" /></a><br /><br />
<a href="https://repo.tinix.ai/en/project/cr1437-shizako-90a80d85-d4fd-46cb-90cb-1d10067bab19#1"><img src="docs/shizako-tinix-badge-mascot.svg" alt="TiniX Repo Trending：#1 Repository of the Week（#mascot 话题周榜第一）" width="336" height="78" /></a>

<!-- 徽章说明：本页（简中）当前使用 shields.io 的中文标签徽章与 Power by dsh 徽章（蓝色 flat 样式）；
     README_EN.md 使用 docs/ 下的自托管 SVG 徽章（相对路径，不依赖外部图床）。
     自托管 SVG 中的 version / downloads / star 由 .github/workflows/badges.yml
     定时（以及每次发版后）自动重新生成。 -->
[![版本](https://img.shields.io/github/v/release/cr1437/Shizako?style=flat&label=版本&labelColor=555555&color=2563eb&logo=git&logoColor=white)](https://github.com/cr1437/Shizako/releases)
[![下载量](https://img.shields.io/github/downloads/cr1437/Shizako/total?style=flat&label=下载量&labelColor=555555&color=2563eb)](https://github.com/cr1437/Shizako/releases)
[![Star](https://img.shields.io/github/stars/cr1437/Shizako?style=flat&label=Star&labelColor=555555&color=2563eb&logo=github&logoColor=white)](https://github.com/cr1437/Shizako)
[![平台](https://img.shields.io/badge/平台-Android-2563eb?style=flat&labelColor=555555&logo=android&logoColor=white)](https://github.com/cr1437/Shizako/releases)
[![使用](https://img.shields.io/badge/基于-Shizuku--API-2563eb?style=flat&labelColor=555555&logo=github&logoColor=white)](https://github.com/RikkaApps/Shizuku-API)
[![许可](https://img.shields.io/github/license/cr1437/Shizako?style=flat&label=许可&labelColor=555555&color=2563eb&logo=apache&logoColor=white)](LICENSE)
[![Power by dsh](https://img.shields.io/static/v1?label=Power%20by&message=dsh&style=flat&labelColor=555555&color=2563eb&logo=deepseek&logoColor=white)](https://www.deepseek.com)

[<img src="docs/assets/icons/readme/book-open.svg" width="15" height="15" alt="" /> 官网](https://cr1437.github.io/Shizako/) · [<img src="docs/assets/icons/readme/download.svg" width="15" height="15" alt="" /> 下载最新版](https://github.com/cr1437/Shizako/releases) · [<img src="docs/assets/icons/readme/download.svg" width="15" height="15" alt="" /> F-Droid 下载](https://f-droid.org/packages/com.churan.shizako/) · [<img src="docs/assets/icons/readme/message-circle.svg" width="15" height="15" alt="" /> 反馈问题](https://github.com/cr1437/Shizako/issues) · <img src="docs/assets/icons/readme/star.svg" width="15" height="15" alt="" /> Star 支持她

</div>

---

> 「你好呀，我是 **Shizako 酱** `(ฅ'ω'ฅ)`
>
> 手机里明明躺着那么多『系统限定』的好东西 —— 静默安装、冻结应用、调权限、读系统设置 ——
> 平时却只有系统自己碰得到，是不是很气？Root 当然能拿到钥匙，但代价嘛……变砖警告、保修飞走、
> 银行 App 翻脸不认人，懂的都懂。
>
> 所以我走了另一条路：先替你跑一个特权小进程（无线调试 / USB / Root 随便哪种姿势唤醒我），
> 然后把这个特权**借给你信得过的应用**。注意是『借』不是『送』—— 每个应用都要你亲自点头
> 才发通行证，想收回随时收。」

---

## <img src="docs/assets/icons/readme/star.svg" width="20" height="20" alt="" /> 荣誉

- **TiniX Repo Trending 周榜**：2026-11-04 周榜中，`shizuku-api`、`rootless`、`mascot`、`catgirl` 四个主题均获 **#1 Repository of the week**，累计收录 10 项周榜成就。[查看荣誉页](https://repo.tinix.ai/en/project/cr1437-shizako-90a80d85-d4fd-46cb-90cb-1d10067bab19#1)

---

## <img src="docs/assets/icons/readme/zap.svg" width="20" height="20" alt="" /> 她能做到的事

| 特性 | 说明 |
|------|------|
| 免 Root 特权 | 通过 ADB / 无线调试获得近似 Root 的能力 —— 不拆机、不刷机、不心惊胆战 |
| 通行证制度 | 每个应用第一次连接都要你亲自授权，随时反悔、随时收回 |
| 官方生态直连 | 用官方 Shizuku-API 写的应用**一行代码不用改**就能连上她 |
| Dhizuku 模式 | 可选的设备所有者模式，供 Dhizuku-API 应用使用；特权常驻、免 Root 免无线调试，但不会启动 Shizuku 兼容主服务；支持把设备所有者「转移设备所有者」给目标应用 |
| 三种界面风格 | **Material 3（Expressive）、Liquid Glass、Miuix** 随时切换；支持自定义壁纸（玻璃管线风格）、预设主题色、系统动态取色（Android 12+）与纯黑夜间主题；Android 13 以下 Miuix 自动回退实色卡片与按钮 |
| 新手引导 | 首次启动分步向导（语言、界面风格、权限、激活方式与引导内叫醒激活）；免责声明需等 10 秒倒计时结束并勾选确认 |
| 主服务与特权模式 | Root / 无线调试 / 电脑 ADB 启动主服务；Dhizuku（设备所有者）单独为 Dhizuku-API 应用提供持久特权 |
| 特权存储代理 | 服务进程以 shell/root 身份提供受限文件接口，多层访问降级（direct / shell / run-as / content）+ 根目录白名单与符号链接复查 + 全量审计；第三方应用需单独授权 |
| 安装信任列表 + 批量队列 | 受信来源与系统调用方可特权直装；未受信来源的单个普通 APK 在系统安装器可用时交系统安装器，XAPK / APKS、批量或系统安装器不可用时进入手动队列 |
| EXEC_SHELL 自动化 | 令牌绑定包名与签名的广播入口；Android 14+ 额外核验系统广播发送方包名，结果回传给令牌绑定包（配置入口在进阶模式开放） |
| 批量授权 / 权限模板 | 多选批量授予撤销、影响确认、内置模板 + 自定义模板、SAF 导出导入 |
| 常用工具下载 | 黑阈、小黑屋、冰箱、岛（Island）、Scene、雹（Hail）可在应用内直接下载安装（仅 GitHub 版；权限仍需目标应用运行后自行申请） |
| 兼容桥 | 内置 provider 中转，Shizuku-API 客户端零改动直连；只用自己的 authority，**不占用上游任何标识** |
| Tasker 支持 | 广播一键启停服务、激活 Dhizuku、查状态、触发下载 |
| API 审计 | 完整记录哪个应用调用了哪个特权 API（含存储代理/安装/自动化的明细），设置里随时查 |
| 自动更新 | GitHub 版默认开启自动检查（回前台触发，带 60 秒防抖，可在设置关闭），发现更新**就地弹出可下载的对话框**；版本查询遇 GitHub 被墙时自动切换镜像源（F-Droid 版关闭应用内自更新） |
| 崩溃日志 | 崩溃自动写入应用外部私有目录，并导出副本到公共 `Download/Shizako-crash-*.txt` |

---

## <img src="docs/assets/icons/readme/package.svg" width="20" height="20" alt="" /> 安装器：信任列表 + 批量队列

- **特权直装**：信任列表中的应用、Shizako 自身与系统调用方（uid 1000 / `android`）走特权安装；判定顺序固定（先调用方、再策略、最后才动安装），信任列表在「设置 → 安装 → 信任的安装来源」维护。
- **外部应用请求**：不在信任列表里的应用不能走特权静默安装。单个普通 APK（含 `.apk.1`）在系统安装器可用（已授予「安装未知应用」权限）时交给系统安装器；XAPK / APKS、多文件批量或系统安装器不可用时打开 Shizako 手动队列，必须由你点「开始」。取不到调用方身份（含 `launchedFromUid` 不可见的场景）或包名/UID/签名与信任记录不符时直接拒绝。
- **批量队列**：一次投递多个安装包，顺序执行、单项失败不中断、可暂停/取消/重试；
  支持普通 APK、微信式 `.apk.1`、XAPK（含 split 与 OBB）、APKS（bundletool 产物）。
- **历史**：每次安装记录来源、格式、耗时、结果与失败原因，最多保留 200 条。

---

## <img src="docs/assets/icons/readme/terminal.svg" width="20" height="20" alt="" /> 自动化：EXEC_SHELL

- 广播 action：`com.churan.shizako.action.EXEC_SHELL`，由独立的 `ExecShellReceiver` 接收，需要显式组件 + 有效令牌，并校验令牌绑定的包名与当前证书签名；
- **发送方身份核验**：Android 14（API 34）+ 读取系统提供的广播发送方包名/UID，必须与令牌绑定包一致，取不到发送方信息直接拒绝；Android 7–13（API 24–33）系统不暴露广播发送方包名，只能做令牌与绑定包静态签名检查（旧系统上若令牌泄漏可能被冒名触发执行，但结果不会发给它）；
- 结果通过 `com.churan.shizako.action.EXEC_SHELL_RESULT` 定向发送给**令牌绑定的包名**（`setPackage`），不会发给其他监听者；
- 令牌在「设置 → 自动化」里生成与轮换（**该入口仅在进阶模式显示**，默认简单模式隐藏）；命令首词需在白名单内（如白名单 `am` 不会放行 `amx`），带超时限制（5–300 秒）。

---

## <img src="docs/assets/icons/readme/menu.svg" width="20" height="20" alt="" /> 批量授权与权限模板

- 应用管理页长按（或右上角菜单「选择」）进入多选，批量授予 / 撤销，带影响确认、进度与结果报告；
- 3 个内置模板（**只读 shell、安装器专用、模块管理**）+ 自定义模板，支持 SAF 导出 / 导入（冲突可选重命名 / 跳过 / 覆盖，内置模板不可被覆盖）；
- 每次批量操作写入审计日志（带批次 ID）并记录授权快照；在「权限模板」页底部的「批次历史」区块可回看并撤销本批次（缺快照的项会标记跳过，不误删授权）。

---

## <img src="docs/assets/icons/readme/smartphone.svg" width="20" height="20" alt="" /> 把她带回家

### 第一步：领养

[<img src="https://f-droid.org/badge/get-it-on.png"
    alt="Get it on F-Droid"
    height="80">](https://f-droid.org/packages/com.churan.shizako)

去 [Releases](https://github.com/cr1437/Shizako/releases) 下载最新版 APK，或从 [F-Droid](https://f-droid.org/packages/com.churan.shizako/) 安装。

当前 F-Droid 上架版本（`zako4.21-f`）仍由 F-Droid 构建并用 F-Droid 的密钥签名，版本可能滞后于 GitHub，且与 GitHub 版签名不同，两个渠道的安装包不能互相覆盖升级；请在同一个渠道内更新。项目正在向「可复现构建 + 开发者签名」迁移（迁移合并后，F-Droid 新版将改用下方开发者证书签名、与 GitHub 包一致；届时从 F-Droid 旧签名版换到新签名版需要卸载重装一次）。

### 第二步：选一种姿势唤醒她

| 激活方式 | 要求 | 适用人群 |
|----------|------|---------|
| 无线调试 | Android 11+，开无线调试后扫码 / 配对即可 | 懒得插线的你 |
| 电脑 ADB | 电脑跑一次应用内给出的 `adb` 命令，无版本限制 | 手边有电脑的你 |
| Root | 已有 Root 环境直接唤醒 | 有 Root 的极致玩家 |
| Dhizuku（设备所有者，可选） | 电脑执行一次 `adb shell dpm set-device-owner com.churan.shizako/moe.shizuku.manager.dhizuku.DhizukuAdminReceiver`（设备上不能有账户）。之后 Dhizuku-API 应用可免 Root、免无线调试借用 DO 特权；它不会启动普通 Shizuku-API 应用使用的主服务 | 需要 Dhizuku-API 特权的人 |

图文并茂的完整教程在[官网激活指南](https://cr1437.github.io/Shizako/act/)；流程与上游 Shizuku 一致，也可参考[上游配置指南](https://shizuku.rikka.app/zh-hans/guide/setup/)，把 Shizuku 换成 Shizako 即可。

**小米 / Redmi（MIUI）设置 Device Owner 提示：** 如果组件名与上面的命令一致，却报 `SecurityException: Calling identity is not authorized`，这是系统在授权检查阶段拒绝了 ADB shell，还没有检查到 Shizako 的管理员组件，不是 Shizako 的应用内开关能绕过的限制。可先按 [Tasker 的 MIUI 说明](https://tasker.joaoapps.com/userguide/en/help/ah_device_owner.html)在开发者选项开启「USB 调试（安全设置）」及「通过 USB 安装应用」（名称随 MIUI 版本变化）；若开启这些选项需要登录小米账号，按系统流程开启后退出账号，并清除设备上的所有账户，再重试原命令。其他报错（例如 `already some accounts on the device` 或 `Unknown admin`）对应不同原因，不能套用此处理。

### 第三步：发通行证

打开想授权的应用，Shizako 会弹出授权框 —— 点同意，权限到手；点拒绝，礼貌再见。每一张「通行证」都记在小本本上，随时可以在设置里收回。

---

## <img src="docs/assets/icons/readme/plug.svg" width="20" height="20" alt="" /> 生态兼容

### 使用 Shizuku API 的管理器

`api/` 目录装着 [Shizuku-API](https://github.com/RikkaApps/Shizuku-API) 的完整源码（MIT License）。通信协议、接口、调用方式与上游同一套 —— 具体改动见 [api/SHIZAKO-CHANGES.md](api/SHIZAKO-CHANGES.md)。

### 官方生态应用直连

Shizako 通过 Shizuku API 与特权服务通信。用官方 `dev.rikka.shizuku:api` 写的应用（MT 管理器、冰箱、SystemUI Tuner 等）**不用改代码、不用重编译**，装好就能连接：

| 什么应用 | 连官方 Shizuku | 连 Shizako |
|----------|:---:|:---:|
| 官方 `dev.rikka.shizuku:api` 写的 | <img src="docs/assets/icons/readme/shield-check.svg" width="16" height="16" alt="" /> | <img src="docs/assets/icons/readme/shield-check.svg" width="16" height="16" alt="" /> |
| 用本仓库 `api/` 写的 | <img src="docs/assets/icons/readme/shield-check.svg" width="16" height="16" alt="" /> | <img src="docs/assets/icons/readme/shield-check.svg" width="16" height="16" alt="" /> |

服务端只校验「是否请求了权限」，不校验「请求了哪个权限名」；首次连接照样弹授权框，你点头才算数。

### Dhizuku 兼容：她是自己的设备所有者

- 这只提供 Dhizuku-API 的 Device Owner 通道；普通 Shizuku 兼容主服务仍要通过 Root、无线调试或电脑 ADB 启动
- 被设为 Device Owner 后，Dhizuku-API 应用把 Shizako 当 Dhizuku 用，**不用改代码**
- 特权转发全部发生在 Shizako 进程内，系统看到调用者是 Shizako 自己 —— 没给第三方开系统 binder 后门
- 每个 Dhizuku-API 应用首次借用都会弹授权框，同意后记入本地白名单，可在「Dhizuku 授权的应用」页面收回
- 兼容层为独立编写（wire 协议对齐 Dhizuku-API），不依赖 GPL 许可的 Dhizuku-API 库，Shizako 保持 Apache-2.0
- 支持把设备所有者移交给其他应用：在「被调教的小可爱们 → Dhizuku 应用」页点击「转移设备所有者」（Android 9+，目标须为已安装且声明 `<support-transfer-ownership />` 的 Device Admin）；转出成功后 Dhizuku 模式自动关闭、本地白名单清空。Shizako 自身也声明了 `<support-transfer-ownership />`，可作为接收方从其他 Device Owner 接收所有权

### <img src="docs/assets/icons/readme/shield-check.svg" width="19" height="19" alt="" /> 与官方 Shizuku 共存，以及「怎么确认你装的是官方构建」

Shizako 用**自己的**包名（`com.churan.shizako`）和权限名，provider 只声明自己的 authority
`com.churan.shizako.shizuku`，不使用上游的 `moe.shizuku.privileged.api` 包名、`Shizuku` 应用名、
`moe.shizuku.manager.permission.*` 权限、上游 provider authority 或上游图标。
因此它**可以与官方 Shizuku 同时安装**，两者互不干扰 —— 哪个在跑，就用哪个。
（历史上 GitHub 版曾用一个占用上游包名的「兼容占位包」来讨好把老包名写死的客户端，该方案已彻底移除：
它逐字违反上游 Apache-2.0 §6 的附加条款，且从外部看与一份「重打包改名的仿冒品」无法区分。）

#### 官方构建的签名指纹

GitHub Releases 上的官方构建都使用同一个发布证书签名：

| 项 | 值 |
| --- | --- |
| 证书主体 | `CN=Shizako, OU=Churan, O=Churan, L=Beijing, ST=Beijing, C=CN` |
| 证书 SHA-256 | `515BAF0C727F2AFBABA8A22379A05F8F2CC98682E5BEB24FB166565ACC9F9C8A` |

校验方式（二选一）：

1. 电脑上对该 APK 执行 `apksigner verify --print-certs shizako-*.apk`，比对上面这一行。
2. 手机上的应用内「设置 → 关于」会显示**当前这份安装包自己的**签名指纹，与上表对照即可。
   如果指纹对不上，App 启动时也会弹警告并引导打开官方发布页核对（只警告、不阻断；F-Droid 版不弹）。

指纹对不上 = 这份 APK 被人重新打包并换过签名，**不要安装、不要授权**。
F-Droid 版由 F-Droid 用自己的密钥重新签名，指纹与上表不同，属正常；请以 F-Droid 页面标注为准。

---

## <img src="docs/assets/icons/readme/palette.svg" width="20" height="20" alt="" /> 看板娘一角

<div align="center">
<img src="manager/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="Shizako logo" />
</div>

Shizako 酱：白发猫耳、月牙发饰，人设是「抱着终端机的猫娘系统助手」。项目图标、应用内文案、宣传物料都围绕她展开。

> 官方认证：欢迎拿她当表情包用 (ˊᗜˋ*)，只要别拿去干坏事。

---

## <img src="docs/assets/icons/readme/key-round.svg" width="20" height="20" alt="" /> 给开发者

### 方案一：直接连（推荐）

官方 `dev.rikka.shizuku:api` 已能直连两个管理器，**啥都不用改**。完整用法见 [docs/API.md](docs/API.md)：依赖配置、权限申请、binder 生命周期、AIDL 用户服务全流程示例。

### 方案二：源码级引入

把 `api/` 目录搬进项目：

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

代码写法与官方 API 完全一致：`Shizuku.bindUserService(...)`、`Shizuku.requestPermission(...)` 照旧。

### 存储代理（给受信第三方）

服务端提供 `IStorageProxy` 接口（列目录 / 开文件 / tar 打包 / 安全解压 / 复制 / 删除 / 建目录 / 存在性）。
第三方应用要同时满足两个条件才能用：

1. 已在 Shizako 里拿到普通 Shizuku 授权；
2. 在应用管理页右上角菜单「存储代理」打开的页面里，**单独打开**该应用的授权开关（按应用开关，无全局总开关）。

每次调用都会写一行审计（调用方 uid、操作、目标路径摘要、结果、耗时）。本地路径先限制在允许的根目录白名单内（`/data/data`、`/sdcard` 等 8 个根），解析 canonical 路径并复查符号链接，拒绝 `..`、控制符与 shell 元字符；复制/删除还会拒绝把目录复制到自身子目录，写模式拒绝 `content://` URI。

---

## <img src="docs/assets/icons/readme/cpu.svg" width="20" height="20" alt="" /> 自己动手编译

```bash
git clone https://github.com/cr1437/Shizako.git
cd Shizako
./gradlew :manager:assembleRelease
```

| 依赖 | 版本 |
|------|------|
| JDK | **21**（根 `build.gradle` 是 `VERSION_21`、`manager` 是 `jvmTarget = "21"`；仓库未声明 toolchain，直接用 `JAVA_HOME`，**17 编译不过**） |
| Android SDK | `compileSdk = 37`（`compileSdkMinor = 2`，需 platform `android-37.2`），targetSdk 36，minSdk 24；build-tools `37.0.0` |
| NDK | 29.0.14206865 |
| CMake | 3.31.0+（`manager/build.gradle` 声明 `version = "3.31.0+"`） |

- 国内网络已配好阿里云 Maven 镜像，无需额外代理（`-Pfdroid` 构建时自动改用官方仓库）
- `./gradlew :manager:assembleRelease -Pfdroid` 可构建 F-Droid 变体（版本名带 `-f`、关闭应用内更新与推荐应用下载）
- 产物在 `manager/build/outputs/apk/release/`；release 会把 Baseline Profile 打进 `assets/dexopt/`
- 未提供 `signing.properties` 时会自动回退到 debug 签名（仅自用够；**发布版必须使用项目签名**，否则用户无法覆盖升级）
- 更细的构建/测试说明见 [docs/BUILD.md](docs/BUILD.md)

### Tasker / MacroDroid 广播指令（仅 adb shell / root）

下表前 8 个 action 由 `TaskerReceiver` 接收，受 `INTERACT_ACROSS_USERS_FULL` 保护：只有 adb shell（uid 2000）或 root 可以发送，普通第三方应用（包括未以 root/shell 运行的 Tasker / MacroDroid）会被系统拒绝。可在 adb shell 或 root 环境中用 `am broadcast -n com.churan.shizako/moe.shizuku.manager.receiver.TaskerReceiver` 发送；`DOWNLOAD_UPDATE` 只接受 HTTPS 地址。最后一行的 `EXEC_SHELL` 由独立的 `ExecShellReceiver` 处理，**不受 `INTERACT_ACROSS_USERS_FULL` 保护**，靠令牌与包名/签名门禁鉴权（见上方「自动化：EXEC_SHELL」一节）。

| Action | 作用 |
|--------|------|
| `com.churan.shizako.action.START` | 按上次启动方式启动服务 |
| `com.churan.shizako.action.STOP` | 停止服务 |
| `com.churan.shizako.action.START_ROOT` | Root 启动 |
| `com.churan.shizako.action.START_ADB` | 无线调试启动 |
| `com.churan.shizako.action.ACTIVATE_DHIZUKU` | 一键激活设备所有者模式（需已开启 Dhizuku 模式开关且 Shizuku 主服务运行中） |
| `com.churan.shizako.action.QUERY_STATUS` | 查询状态（有序广播返回 `running`、`dhizuku`） |
| `com.churan.shizako.action.DOWNLOAD_UPDATE` | 用内部下载器拉取 `url` extra 指向的 HTTPS APK（F-Droid 版禁用） |
| `com.churan.shizako.action.NOTIFY_INSTALL` | 发可点击通知：点一下安装 Download 里最新的 APK |
| `com.churan.shizako.action.EXEC_SHELL` | 特权命令执行（由 `ExecShellReceiver` 处理，非 `TaskerReceiver`；需令牌 + 绑定包签名，Android 14+ 另核验发送方，见「自动化」一节） |

---

## <img src="docs/assets/icons/readme/book-open.svg" width="20" height="20" alt="" /> 源码结构

共 **11 个 Gradle 模块**（以 `settings.gradle` 为准）：根目录下 5 个（`:manager`、`:server`、`:starter`、`:shell`、`:common`）加上 `api/` 目录下的 6 个（`:aidl`、`:rish`、`:shared`、`:api`、`:provider`、`:server-shared`）。

```
Shizako/
├── manager/          Android 应用本体（`:manager`，Kotlin）—— UI、引导、Dhizuku、安装器、自动化等
│   └── storage/      存储代理客户端与第三方授权
├── server/           特权服务进程（`:server`，Java，跑在 shell / root 里）
│   └── storage/      特权存储代理实现
├── starter/          服务启动器（`:starter`，启动 server 进程）
├── shell/            构建 rish_shizuku.dex（`:shell`，供 manager 打包进 APK）
├── common/           共享工具模块（`:common`，BuildUtils / OsUtils）
├── api/              内置的 Shizuku-API（MIT）—— 下含 6 个 Gradle 子模块：
│   ├── aidl/           AIDL 接口定义（`:aidl`）
│   ├── rish/           rish 命令行工具的 native 部分（`:rish`）
│   ├── shared/         客户端与服务端共用的常量（`:shared`）
│   ├── api/            客户端库（rikka.shizuku.Shizuku，`:api`）
│   ├── provider/       客户端侧 ShizukuProvider（`:provider`）
│   └── server-shared/  服务端共用基类（`:server-shared`）
├── tools/            项目脚本（官网由 `tools/md2html.py` 生成等）
└── docs/             文档、官网与宣传物料
```

> `api/` 内的 6 个模块在 `settings.gradle` 里被改写 projectDir 指向 `api/<name>`，
> 所以 `:aidl`、`:api` 等模块名在顶层目录里看不到同名文件夹。
> hidden API 编译期桩通过 Maven 依赖 `dev.rikka.hidden:stub` 引入（见 `settings.gradle` 版本目录），不再是本地模块。

---

## <img src="docs/assets/icons/readme/message-circle.svg" width="20" height="20" alt="" /> FAQ

<details>
<summary><b>Q：要 Root 吗？</b></summary>

A：不要。无线调试 / USB 就能激活；有 Root 也行，姿势更多，但绝非必需。

</details>

<details>
<summary><b>Q：跟 Shizuku 什么关系？</b></summary>

A：它兼容 Shizuku-API 生态 —— 用官方 SDK 写的应用零改动直连。按上游许可要求，本项目使用自己的包名与权限名、不占用上游任何 authority，因此可以和官方 Shizuku 装在同一台机器上；在此之上还加了 Dhizuku 兼容、一键注入、存储代理等自家功能。

</details>

<details>
<summary><b>Q：第三方工具怎么用存储代理？</b></summary>

A：先给它正常的 Shizuku 授权，再到应用管理页右上角菜单「存储代理」打开的页面里，单独打开该应用的开关；只有 Shizuku 授权、没有这个开关时，接口会明确拒绝并记审计。

</details>

<details>
<summary><b>Q：能不能和官方 Shizuku 一起装？</b></summary>

A：可以。Shizako 的 provider 只声明自己的 authority，不会和官方 Shizuku 撞。两个都装、各自授权即可。

</details>

<details>
<summary><b>Q：授权给应用安全吗？</b></summary>

A：每个应用都要你亲自点头才拿得到通行证，白名单本地记录、随时可收回；Dhizuku 特权转发也只在 Shizako 进程内完成；存储代理还要额外单独授权，且每次调用都写审计。

</details>

<details>
<summary><b>Q：支持哪些 Android 版本？</b></summary>

A：Android 7.0+ 都能跑；无线调试激活需要 Android 11+。

</details>

<details>
<summary><b>Q：配对时一直停在「正在搜索配对服务」，端口填不了？</b></summary>

A：自动发现配对端口靠 mDNS 组播。GrapheneOS 开启 VPN 时组播不会送进应用，华为 / 鸿蒙部分机型同样会拦截 —— 这类设备上自动发现必然失败。配对对话框的端口框**始终可见可手输**：从设备「开发者选项 → 无线调试 → 使用配对码配对设备」页面上读出**配对端口**填进去，配对码一起输入即可。如果设备上 adbd 已经监听在固定端口（比如 5555），也可以直接用激活页的「手动连接端口」，跳过配对。

</details>

<details>
<summary><b>Q：安装/更新时 Play Protect 提示「应用可能有害」，是病毒吗？</b></summary>

A：不是。Shizako 是侧载应用，又具备「下载安装」「用 app_process 起特权进程」「设备所有者」这类能力，Play Protect 的启发式模型很容易把 Shizuku 生态工具判成风险项 —— 判定发生在 Google 侧，开发者无法在代码里关掉它。建议按顺序自查：① 只从 [Releases](https://github.com/cr1437/Shizako/releases) 或 [F-Droid](https://f-droid.org/packages/com.churan.shizako/) 下载；GitHub 版用 `apksigner verify --print-certs <apk>` 核对证书 SHA-256 为 `515baf0c…9f9c8a`，F-Droid 版由 F-Droid 构建并签名；② 如果你装的是 Actions 产物（debug 签名）或来源不明的包，请换正式签名包；③ 确认无误后，可在 Play Protect 提示里点「更多详情 → 仍然保留」，或在「设置 → Google → 安全 → Play Protect」关闭「扫描应用」（这会降低整机防护，不建议长期关闭）。判定权在 Google，可以按[官方指引](https://developers.google.com/android/play-protect/warning-dev-guidance)提交误报申诉，但申诉是单向流程、不承诺结果与时限。

</details>

<details>
<summary><b>Q：为什么装包里有那么多「危险权限」？</b></summary>

A：都是功能必需：`QUERY_ALL_PACKAGES` 用来列出已安装应用（授权列表、应用管理、下载列表等）；`WRITE_SECURE_SETTINGS` 用来一键开无线调试、管理无障碍服务；DeviceAdmin 就是 Dhizuku 模式本身；`com.churan.shizako.permission.STORAGE_PROXY` 是声明给第三方申请的能力标记权限（Shizako 自身不申请它，真正鉴权看 Shizuku 授权 + 应用内「存储代理」页的单独开关）。应用不会在后台偷偷使用它们，权限白名单本地记录、随时可收回。

</details>

<details>
<summary><b>Q：为什么这么可爱？</b></summary>

A：因为作者把她当女儿养（确信）。

</details>

---

## <img src="docs/assets/icons/readme/star.svg" width="20" height="20" alt="" /> 感谢

- [RikkaApps/Shizuku](https://github.com/RikkaApps/Shizuku) 及其贡献者 —— Shizako 的核心能力来自这里
- [RikkaApps/Shizuku-API](https://github.com/RikkaApps/Shizuku-API) —— 客户端通信库
- 每一个给 Shizako 酱点 Star 的你

## <img src="docs/assets/icons/readme/github.svg" width="20" height="20" alt="" /> 反馈

| 方式 | 入口 |
|------|------|
| GitHub Issues | [Issues](https://github.com/cr1437/Shizako/issues) |
| QQ 反馈 | [891276089](https://qm.qq.com/cgi-bin/qm/qr?k=891276089) |
| QQ 吹水群 | [1104445003](https://qm.qq.com/cgi-bin/qm/qr?k=1104445003) |

## <img src="docs/assets/icons/readme/shield-check.svg" width="20" height="20" alt="" /> 许可

本项目继承上游 [Apache License 2.0](LICENSE)，另见 [NOTICE](NOTICE)。

- 原项目版权归 RikkaApps 所有；Shizako 的修改部分版权归 初然 所有
- 未使用上游 `Shizuku` 名称、`moe.shizuku.privileged.api` 包名、`moe.shizuku.manager.permission.*` 权限、上游 provider authority 及上游图标
- `api/` 目录遵循其自身的 MIT License

### 名称与物料（品牌）

沿用上游在 Apache-2.0 §6 下的附加条款形式，本项目同样声明：

- **禁止**以 `Shizako`（含 `Shizako+`、`Shizako Plus`、`Shizako Pro` 等任何易混淆变体）作为
  第三方应用的名称，或用作其包名 / application id / 权限名的组成部分；
- **禁止**使用本项目的看板娘立绘、应用图标（`manager/src/main/res/mipmap*/ic_launcher*.png`
  等全部物料）用于展示 Shizako 之外的任何东西；
- **禁止**以 `com.churan.shizako` 为 application id 分发任何非官方构建。

换句话说：代码可以（也欢迎）fork，**名字、图标、包名要换掉**。
这样既符合 Apache-2.0，也让用户一眼能分辨官方构建 —— 这正是防仿冒最有效的一环。

---

<div align="center">

> <img src="docs/assets/icons/readme/star.svg" width="18" height="18" alt="" /> **喜欢 Shizako 酱？点个 Star 再走吧** —— 每一颗星都是她的猫粮 `(ฅ'ω'ฅ)`
>
> [点这里投喂 Star →](https://github.com/cr1437/Shizako)

</div>
