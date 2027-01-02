# Shizako 架构速览

用途：让没有上下文的 Agent 快速理解项目结构、关键路径和安全边界。
本文件只维护稳定架构，不记录任务过程、提交、当前认领、验证流水或日常改动。
新增功能必须补进已有功能域，不能按任务或日期另起重复分区。
代码与本文冲突时以代码为准；本机/手机/模拟器环境问题放在多 Agent 环境经验文档。

## 1. 项目定位

Shizako 是使用 Shizuku API 的 Android 特权管理器，Apache-2.0。
它的产品定位是“依赖 Shizuku API 的管理器”，不以替代 Shizuku 的衍生产品为定位。

核心模型：

1. 管理器通过 Shizuku API/Binder 使用 shell（uid 2000）或 root（uid 0）特权。
   native starter 使用 `app_process` 启动本项目特权 server。
2. server 暴露 `IShizukuService` Binder。
3. 管理器负责激活、授权和管理。
4. 第三方 App 通过仓库内 Shizuku-API 兼容层获取 Binder。

作为管理器，Shizako 还提供：

- Dhizuku / Device Owner 模式。
- ADB 模块、模块目录和 WebUI。
- 批量授权和权限模板。
- EXEC_SHELL 自动化广播。
- APK / APK1 / XAPK / APKS 安装器和队列。
- `IStorageProxy` 特权存储代理。
- 工具箱、终端/rish、更新检查、看门狗和无障碍保活。

合规限制：

- 不使用官方包名 `moe.shizuku.privileged.api` 发布。
- 不把官方占位 APK 打进 assets。
- 不通过伪装包名解决第三方硬编码检查。

## 2. 关键身份

```text
applicationId       com.churan.shizako
namespace           moe.shizuku.manager
server 进程名       shizako_server
server 主类         rikka.shizuku.server.ShizukuService

Shizako API 权限     com.churan.shizako.permission.API_V23
上游兼容 API 权限   moe.shizuku.manager.permission.API_V23
管理器权限          com.churan.shizako.permission.MANAGER
存储代理能力        com.churan.shizako.permission.STORAGE_PROXY

管理器 Provider     com.churan.shizako.shizuku
客户端 Provider     <client.package>.shizuku
Dhizuku Provider    com.churan.shizako.dhizuku_server.provider
```

重要 action：

```text
com.churan.shizako.intent.action.REQUEST_PERMISSION
com.churan.shizako.action.REQUEST_DHIZUKU_PERMISSION
com.churan.shizako.action.EXEC_SHELL
com.churan.shizako.action.EXEC_SHELL_RESULT
```

## 3. 技术栈与版本

```text
Kotlin 2.4.21 + Java（jvmTarget 21）
AGP 9.1.1
Gradle 9.3.1（wrapper 指向 services.gradle.org 官方分发包）
JDK 21
compileSdk 37.2（compileSdk=37、compileSdkMinor=2、compileSdkExtension=0）
targetSdk 36
minSdk 24
NDK 29.0.14206865
Build Tools 37.0.0
```

`gradle.properties` 必须保留 `android.builtInKotlin=false` 与 `android.newDsl=false`，
用于在 AGP 9.1 下保留 `kotlin-android` 插件、旧版 Variant API 与 Rikka 插件栈
（`refine` 4.4.0、`autoresconfig` 1.2.2、`materialthemebuilder` 1.5.1）。`compileSdk`
与 `buildToolsVersion` 集中在根 `build.gradle` 的 `subprojects` 块中，各 Android
子模块共同继承。

当前发布基线：`versionCode=450`，`versionName=zako4.50`。

UI 同时使用 Android Views/ViewBinding 和 Jetpack Compose（Compose BOM `2025.10.01`、
Material3 `1.4.0`）。新页面通常复用 `fragment_sub_page.xml`、`ui/hint/*`、Material3
和现有玻璃/MD3/Miuix 风格组件。

## 4. Gradle 模块

```text
:manager
  主 APK，包含 UI、管理器逻辑，并最终打入 server/starter/shell 等模块。

:server
  IShizukuService 实现、客户端管理、权限配置、审计和特权服务。

:starter
  用户服务启动器和 ServiceStarter。

:shell
  构建 rish_shizuku.dex，并复制到 manager assets。

:common
  通用工具与常量（项目根目录 common/）。

:api（映射目录 api/api）
  Shizuku 客户端 SDK。

:aidl（映射目录 api/aidl）
  IShizukuService、IRemoteProcess、IStorageProxy 等 AIDL。

:provider（映射目录 api/provider）
  客户端 ShizukuProvider，接收 server 推送的 Binder。

:server-shared（映射目录 api/server-shared）
  server 与客户端共享的权限、配置和 Service 基类。

:rish（映射目录 api/rish）
  rish 脚本和 native。

:shared（映射目录 api/shared）
  共享基础类型与常量。
```

以上模块 project path 均为顶层路径（不存在 `:api:aidl`、`:api:provider` 这类嵌套
路径）；`settings.gradle` 把 `api/` 下的子目录直接 include 为顶层模块，其中
`api/` 根目录本身可被 `local.properties` 的 `api.useLocal` / `api.dir` 覆盖。

编译期 hidden API 占位不再来自本地 `:hidden-api-stub` 模块（该模块与目录已移除），
统一由 version catalog 的 `libs.hidden.stub`（`dev.rikka.hidden:stub:4.4.0`，
`compileOnly`）提供，兼容运行库为 `libs.hidden.compat`（`dev.rikka.hidden:compat:4.4.0`）。
`api/settings.gradle` 中的 `:demo`、`:demo-hidden-api-stub` 只属于 `api/` 独立示例
构建，不在根工程模块列表内。

`server` 和 `starter` 是 library，但 class 会进入 manager APK，再由
`app_process -Djava.class.path=<APK>` 以独立进程启动。

## 5. 进程与启动

主要进程：

```text
com.churan.shizako
  管理器 UI、授权页、Provider、Dhizuku 转发、更新、看门狗等。

shizako_server
  uid=shell、root，或受支持三星设备上的 system。运行 ShizukuService，
  持有特权 Binder。

com.churan.shizako:<suffix>
  第三方 user service。
```

启动链路：

```text
libshizuku.so --apk=<APK>
  -> 解析 APK 路径
  -> 校验调用身份为 root、system 或 shell
  -> 设置 cgroup / SELinux context
  -> 清理旧 server
  -> app_process --nice-name=shizako_server
     -Djava.class.path=<APK>
     rikka.shizuku.server.ShizukuService
```

激活入口包括：

- 电脑 adb。
- 无线调试配对。
- root/libsu。
- 受支持三星设备的 FOTA agent system UID 前台启动。
- 开机广播和快捷 Tile。
- `WatchdogService` / `KeepAliveDaemon`。

电脑 ADB 命令由 `Starter.adbCommand` 按当前「持久 TCP 模式」生成：开启时依次执行
`adb tcpip 5555`、`adb wait-for-device`，再运行 starter；关闭时保留单条
`adb shell`。这样拔线会重启 `adbd` 的 ROM 可在 5555 恢复连接。若系统在拔线时主动
关闭 USB 调试或停止 `adbd`，无 Root 的 shell 服务仍无法凭空保持。

开机启动与看门狗是两个独立开关。`BootCompleteReceiver` 始终注册；开机偏好只决定
是否启动一次 `BootStartService`，看门狗偏好只决定 `BOOT_COMPLETED` 后是否拉起
`WatchdogService`。`BootStartService` 可等待 Wi-Fi 或持久 ADB 端口，执行一次 root/ADB
尝试后移除前台通知并退出，不参与常驻轮询。

ADB 无 Wi‑Fi恢复依赖 `persist.adb.tcp.port=5555`。该属性通常只允许 root 或 system UID
写入；设置必须通过运行中的 server 执行，并在 `getprop` 回读一致后才保存开关状态。
Android 11+ 的开机 ADB 路径不能在接收器入口按 `WRITE_SECURE_SETTINGS` 一刀切拒绝，
因为已存在的持久端口和已开启的无线调试不需要该权限。

三星 FOTA system UID 启动必须同时满足：精确包名 `com.sdet.fotaagent`、uid 1000、
可导出的 `Main` Activity。启动命令通过 setPackage 定向广播；该路径依赖前台激活页，
不在后台开机或看门狗中伪造自动启动。native starter 对 uid 0/1000/2000 做显式白名单，
并为 system UID 迁移出 FOTA agent 的 cgroup。

自动配对由包范围受限的 `AdbPairingAccessibilityService` 完成。配置只允许已知 Settings
包，读取配对窗口中的六位码和可选端口，配对成功后立即关闭自身；配对码不写日志、不持久化。

Android 11+ 无线调试启动时，`ServiceStartHelper` 并行等待三路结果：NsdManager mDNS
（`_adb-tls-connect._tcp`，6 秒）、已知经典端口（系统属性 > 上次端口 > 5555）和
`LocalAdbPortScanner` 本机兜底，先拿到经过验证的端口者获胜；mDNS 成功时会立刻 cancel
本机扫描（扫描延后 300ms 启动，正常路径不会创建扫描线程）。本机兜底优先解析
`/proc/net/tcp{,6}` 的 LISTEN socket 元数据，只保留 shell / root / system UID 且可从回环
到达的候选；若真实 App 域读不到 `/proc/net`（API37 实测会被 SELinux 拒绝），则对 32768..65535
做 32 线程有界 bind 占用扫描，再对少量被占用端口做 ADB 验证（整体等待上限约 11.5 秒）。
两种来源都必须通过 `AdbHandshakeProbe` 的 ADB 握手头验证（只连 `127.0.0.1`，只发 CNXN
握手头，不读写密钥、不发签名、不触发授权弹窗），随后仍交给原有的 `AdbStarter` 做 TLS
握手、配对密钥与授权检查。mDNS 成功或 TCP 5555 已存活时不进入本机扫描，不增加正常路径延迟。

## 6. Binder 分发与授权

server 不等待客户端主动拉取，而是主动推送：

```text
ShizukuService.sendBinderToClient()
  -> 遍历声明 API_V23 的包
  -> 调 <pkg>.shizuku ContentProvider.call("sendBinder", ...)
  -> Shizuku.onBinderReceived()

ShizukuService.sendBinderToManager()
  -> 推送到 com.churan.shizako.shizuku
```

管理器被系统回收后再启动时可能暂时没有 Binder。server 在弹授权框前必须
再次 `sendBinderToManager()`，否则用户点“允许”也无法派发结果。

客户端权限状态有两层：

```text
ClientRecord.allowed
  server 内存状态，checkSelfPermission() 查询它。

shizuku.json flags
  持久化状态，server 重启后用于恢复。
```

授予流程必须同时更新：

1. `ClientRecord.allowed`。
2. 持久化 flags。
3. 客户端实际声明的 Android 运行时权限。

客户端可能声明 Shizako 权限名，也可能声明官方 Shizuku API 权限名；不能固定只 grant 一个名字。

撤销权限时除了撤销运行时权限，还要对该 uid 下所有声明了权限的包调用
`getUserServiceManager().removeUserServicesForPackage(pkg)`，覆盖尚未 attach 的包，
避免被撤权的应用继续持有已启动的用户服务。

server 的 `checkCallerPermission()`：

- 管理器 UID直接放行。
- 已 attach 的客户端读取 `ClientRecord.allowed`。
- 其他调用方检查 Android 运行时权限。
- 每次调用写审计。

授权弹窗与列表授权的两个关键行为：

- 弹窗（`showPermissionConfirmation`）在 API 34+ 走 PendingIntent +
  `MODE_BACKGROUND_ACTIVITY_START_ALLOWED`，避免后台启动 Activity 被 BAL 拦掉导致
  「客户端等 10 秒超时、用户根本没看到弹窗」。server 是 app_process，没有 ActivityThread：
  system context 由专用带 Looper 线程懒初始化一次（`ActivityThread.systemMain()`），
  且 PendingIntent 必须用 server 自己 uid 所属包的 context 创建（shell 身份即
  `com.android.shell`）——用 system context 的 "android" 包名会被 `getIntentSender`
  以包归属校验拒绝。任一步失败回退旧的 `startActivity`。
- 列表授权（`updateFlagsForUid` 的 allowed 分支）在写入 `record.allowed` 后立即
  force-stop 该客户端包：像 MT 管理器这类把「请求 Shell 权限失败」状态缓存在进程内
  的客户端，在管理器里补授权后不重启就一直用旧失败态并提示超时；force-stop 后下次
  启动即读新授权。弹窗内授权（`dispatchPermissionConfirmationResult`）不 force-stop
  ——等待结果的客户端收到回调会自己继续。
- 用户服务（`UserService.create`）不调用 `LoadedApk.makeApplication`，与上游
  Shizuku-API 2026-11 的回退一致：直接用 `createPackageContextAsUser` 得到的包 Context
  交给服务构造函数（没有 Context 构造函数时回退无参构造），并用该 Context 的
  ClassLoader 加载服务类。Android 17（SDK 37）的 `makeApplicationInner` 会对这个手工
  构建的 LoadedApk 上的空字段调用 `equals()` 抛 NPE，导致所有 UserService 启动失败，
  客户端即使已授权仍会报「请求 Shell 权限超时」。

应用列表枚举（`BINDER_TRANSACTION_getApplications`，事务 10001）在读取参数前调用
`enforceManagerPermission`，只允许管理器 UID 调用；未授权第三方即使持有 Binder 也会被拒绝。

## 7. 客户端 API

核心类：

- `rikka.shizuku.Shizuku`
- `ShizukuProvider`
- `IShizukuService`
- `IRemoteProcess`
- `IShizukuApplication`
- `IShizukuUserService`

Binder 获取方式：

- server 主动推送 `sendBinder`。
- 同 App 非 Provider 进程主动请求。
- server 唤醒客户端后推送。
- 老客户端兼容 action。

常用能力：

- ping/getUid/getVersion。
- request/check permission。
- `transactRemote`。
- `newProcess`。
- bind user service。

## 8. 管理器结构

`MainActivity` 是单 Activity + Navigation + 底部导航。`ShizukuApplication`
初始化设置、语言、主题、hidden API 和 native 库。

主要包：

```text
activation/       激活页和 ActivationRunner
adb/              无线调试配对
authorization/    grant/revoke 和授权弹窗
automation/       EXEC_SHELL
batch/            批量授权、模板、撤销
dhizuku/          Device Owner、白名单、scopes、转发
home/             首页状态和激活卡
installer/        安装策略、格式解析、队列、历史
management/       应用管理
model/            运行身份等纯数据模型
module/           ADB 模块和 WebUI
settings/         设置、日志、备份入口
setup/            首次引导、权限准备和更新欢迎页
starter/          Starter/ServiceStartHelper
storage/          IStorageProxy 客户端与第三方授权
update/           更新检查、JobScheduler、下载
utils/            状态、文件安全、图标、备份工具
watchdog/         保活
```

主要导航 destination：

```text
home_fragment
apps_fragment
logs_fragment
modules_fragment
comput_fragment
toolbox_fragment
settings_fragment
activation_fragment
adb_pairing_fragment
terminal_fragment
starter_fragment
apps_download_fragment
tool_page_fragment
```

简单/进阶模式由 `FeatureMode` 控制，默认简单模式。底栏显隐由 `NavTabs` 和
`NavUiState` 决定。

首页「一站式激活」卡的说明与按钮由 `ActivationHubState` 按「服务是否运行 × Dhizuku 是否
激活（`DhizukuSettings.isActive`）」四态映射：两者都激活显示「管理激活」，仅服务运行显示
「激活选项」，仅 Dhizuku 激活显示「启动服务」，都未激活显示「开始激活」；所有状态仍进入
`activation_fragment`，保留切换与撤销入口。首页 `HomeFragment.onResume` 会重新查询服务状态、
Dhizuku 状态和授权数，因此从激活页或设置返回后卡片及时重绑。

首页和底栏的授权应用数由 `AppsViewModel.grantedCount`（`Resource<AuthorizedAppsCount>`）驱动：
服务在线时以 binder 遍历 `AuthorizationManager.getPackages/granted` 实算，并在确认服务仍可用后
把数量写入 DE `settings.xml` 的 `authorized_apps_count`；服务离线或重启后读取该快照并显示
`last known`，区分「上次记录为 0」与「从未缓存」。`HomeFragment.onResume` 与 binder 死亡会触发
只数刷新；离线状态仅展示，不提供延迟生效的授权编辑。

首次引导由 `SetupActivity` 和 Compose 界面 `SetupScreen` 驱动，内容步骤顺序为
免责声明、语言、外观、权限准备、激活方式、实际激活。权限准备包含通知和电池优化
白名单：`SetupPermissionPolicy` 统一判定是否放行，`onResume` 与点击“下一步”时
都重新读取实际状态。未全部生效时只能留在本页或点击“跳过”；跳过只绕过该权限页，
不能绕过免责声明和后续激活。Android 13+ 的通知运行时授权与无线配对共用
`SetupActivity` 的权限 launcher，并通过请求来源区分授权后继续配对或继续申请
电池优化白名单。两项权限状态行都可直接点按，分别跳转到本应用通知设置和电池优化
系统页。`VendorBackgroundSettings` 维护小米系、ColorOS/realme/OnePlus、vivo/iQOO、
华为/荣耀、三星等 ROM 的后台/自启动候选入口；只有当前设备能实际解析到入口时才显示
“厂商后台限制”行。该行仅用于人工跳转确认，不参与自动放行判定，也不申请厂商私有
权限；跳转失败会回退到应用信息或系统设置。安装未知应用、无障碍和存储能力仍按对应
功能按需申请。

外观与个性化由 `ThemeHelper`、`UiStyle`、`BackgroundHelper`、`GlassMaterials`
和 `NavTabs` 分工负责。当前公开且生效的范围是：

- 三种界面风格：`md3`（Material 3）、`glass`（Liquid Glass，默认）、`miuix`
  （Miuix / HyperOS 观感），存于偏好键 `ui_style`（`ThemeHelper.KEY_UI_STYLE`）。
  入口为「调教设置 → 界面外观 → 界面风格」（`SettingsScreen` 的 `AppearancePage`）
  与首次引导 `SetupScreen` 的外观步骤。旧偏好值 `m3e` 归入 `md3`；`miuix` 现在是
  正式风格值，不再像旧版那样被映射到 `md3`。
- **MD3 使用官方 Material 3 Expressive 组件栈**（Compose Material3 1.5.0 stable +
  Material Views 1.14.0）：
  - `ShizakoTheme` 在 `md3` 下改用官方 `MaterialExpressiveTheme`（Expressive shapes、
    `MotionScheme.expressive()` 与官方排印），颜色仍由 XML 主题解析注入，保留主题色与动态取色；
  - 底栏 `ui/nav/Md3NavBar.kt` 使用官方 `ShortNavigationBar` + `ShortNavigationBarItem`
    （M3 Expressive 短导航栏，默认高 64dp，`ksu_nav_height_md3=64dp`），只传入主题色与徽标。
    **不要给 `ShortNavigationBar` 传 `fillMaxSize()` / `fillMaxWidth()`**：Material3 1.5.0 的
    `EqualWeightContentMeasurePolicy` 在紧宽度约束（`minWidth == maxWidth`）下用
    `constraints.constrain(Constraints.fixed(itemWidth))` 会把每个 item 撑成整条宽度、只显示第一项
    （上游 issue #41）。只固定高度、让内部 Layout 收到 `minWidth = 0` 才会按 `maxWidth` 均分；
  - `HintCard`、`HintPrimaryButton`、`HintSecondaryButton` 的 MD3 分支直接使用官方
    `Card`（`CardDefaults.shape/colors`）、`Button`、`OutlinedButton` 的默认 token，
    不再手写圆角 / 颜色 / 禁用态；
  - 单选分段控件改用官方 M3 Expressive `ButtonGroup` + `ToggleButton`（`ui/md3/Md3Components.kt`
    封装单选语义），替代旧 `SegmentedButton`；状态标签改用官方 `Surface` + `MaterialTheme.shapes.small`；
    批量安装进度使用官方 `LinearWavyProgressIndicator`。其余弹窗、输入框、`FilterChip`、
    `Switch`、`Checkbox` 等继续使用官方 Material3 组件，不接受自绘仿制样式。
- Miuix 官方玻璃组件与玻璃配色（`miuix-glass`）：`ui_style=miuix` 的底栏、卡片、按钮、
  开关与分段选择器全部使用官方 `miuix-glass` 控件或材质修饰符渲染（桥接收口在
  `ui/glass/MiuixGlassBridge.kt`），不再复用 Liquid Glass 的 Haze 胶囊/按钮或 M3 开关。
  风格语义显式拆开：`ThemeHelper.isGlassPipeline()` / `UiStyle.isGlassPipeline` 表示走
  玻璃材质管线（Liquid Glass 与 Miuix 均为 true，用于页面透明与 View 主题管线）；
  `ThemeHelper.isLiquidGlass()` / `UiStyle.isLiquidGlass` 只对纯 `glass` 为 true
  （悬浮胶囊底栏 + BlurView 磨砂底 + Haze）；`ThemeHelper.isUsingMiuix()` / `UiStyle.isMiuix`
  只对 `miuix` 为 true。新代码按语义选用，不要再用「是否为玻璃」含糊判断：
  - **底栏**：`ui/nav/MiuixNavBar.kt` 调用官方 `GlassNavigationBar`（悬浮玻璃胶囊，
    默认胶囊高 54dp，宿主 `ksu_nav_height_miuix` 76dp、左右外边距 `ksu_nav_miuix_margin`
    20dp、底部抬起 `ksu_nav_miuix_bottom_margin` 12dp + 手势条 inset，不挂 BlurView）。
    因底栏在独立 ComposeView（`nav_compose`）中，通过 `ViewTreeBackdrop`（实现官方
    `Backdrop` 接口，按 `positionInWindow` 与 `getLocationInWindow` 对齐偏移后把下方
    `blurTarget` View 树绘入采样缓冲）实时模糊下方内容；`ViewTreeBackdrop` 在画 `blurTarget`
    前**先铺不透明窗口底色与真实壁纸位图**（官方材质 `PlusDarker`/`SoftLight`/`Luminosity` 等
    作用在预乘模糊层上，若直接采样透明页背景与 8% alpha 玻璃卡会得到低 alpha + 预乘黑 RGB
    而发灰/发黑），保证采样像素 alpha=1 且与屏幕颜色一致；`nav_compose` 不在
    `blurTarget` 子树内，不会自采样。Liquid Glass 用 `LiquidGlassNavBar`，MD3 用
    `Md3NavBar`，`MainActivity.isGlassStyle` 使用 `UiStyle.isLiquidGlass`（只对纯 `glass`
    为 true）。底栏宿主尺寸、手势条避让与 `HintPage` 的底部留白统一由纯函数
    `ui/nav/NavMetrics.kt` 计算（`NavBarLayout.kt` 负责读资源 / 风格映射），
    `MainActivity.applyNavBarStyle()`、`setupNavInsets()`、`HintScaffold.navBottomSpace()`
    不再各自手算，并有 `NavMetricsTest` 锁定三种风格的尺寸关系。`MainActivity` 的
    `LaunchedEffect(glass, miuix, liveBlur)` 与 `adaptiveNav` 记忆键同时包含 `miuix`，
    确保三种风格任意运行时切换都会重新对齐宿主；`ensureAcrylicNav()` 仅在 Liquid Glass 下
    接线 BlurView，MD3 / Miuix 不挂监听。`MiuixNavBar` 按内容缓存未选中 / 选中两组
    `GlassNavigationItem`，切换选中时复用对象而不是整组重建。底栏文字标签由偏好键 `nav_show_label`
    （`NavTabs.showLabel()`，默认 true，`NavTabs` 版本号可观察、即时重组不重建 Activity）
    控制：`false` 时 `GlassNavigationItem.label=null` 走官方纯图标分支（最小高度 54dp 不变），
    `contentDescription` 始终传原标签保留无障碍朗读。
  - **卡片与按钮**：`HintCard` 和 `HintPrimaryButton` / `HintSecondaryButton` 在
    `UiStyle.isMiuix` 时使用官方 `Modifier.glassPanel`（`GlassShape(16.dp)` +
    `GlassMaterials.puredThinGlass(isDark)` 薄玻璃 + `GlassEdgeStrokes.forTheme(isDark)`
    边缘光 + 阴影；按钮 `shading = true` 保留折射，卡片 `shading = false` 防文字扭曲）。
    主按钮与开启态开关轨道使用 `MiuixGlassBridge.accentGlassMaterial`：以主题色玻璃层
    作为 `first` 叠在模糊背景与官方柔光层之间，实现主色玻璃着色。View/XML 按钮由
    `AppActivity` 在 `ThemeOverlay.Glass` 之后叠 `ThemeOverlay.Miuix.Buttons` 提供
    14dp 圆角样式，不与 24dp 玻璃胶囊混用。卡片 `errorTone` 的错误色叠层画在玻璃之上
    （`matchParentSize` + 16dp 裁切），否则 shader 路径不走 `fallback`、错误卡片会没有
    错误色；无 shader / 无 backdrop 的 `fallback` 底色用 `MiuixTheme.colorScheme.surfaceContainer`
    （白 / `#242424`），不退回 Liquid Glass 的 8% 黑罩。Miuix 主按钮禁用态改用中性薄玻璃 +
    玻璃 alpha 0.6 + 中性回退底，次按钮禁用态玻璃 alpha 0.55 + 压暗但仍满足对比度下限的文字色；
    两者都在 `clickable` 之前 `clip(RoundedCornerShape(16.dp))`，因为 Miuix 默认
    `MiuixIndication` 画的是整块矩形遮罩，不裁会盖出 16dp 圆角外。
  - **开关与分段选择器**：`ui/style/AppSwitch.kt` 在 Miuix 下用官方 `glassPanel` 画玻璃
    轨道（50×30dp 胶囊）配弹簧阴影圆点，开启态用主色玻璃材质、关闭态用
    `MiuixGlassBridge.neutralTrackMaterial()` 中性灰玻璃罩；滑块统一为带 0.8dp 细描边的浅色
    圆点（不随主色明暗翻成黑色），主色轨道先经 `Contrast.ensureBackgroundContrast`
    保证与白滑块至少 3:1；禁用或 `onCheckedChange == null`（只读）时按不可交互处理：
    `toggleable` 关闭、整控件透明度降到 0.42、轨道与圆点转中性灰，与 MD3 的 disabled 语义一致；
    无 shader 的回退底开启态用实心主色、关闭态用中性灰（浅色 34% 黑 / 深色 24% 白）；
    外层 `toggleable(Role.Switch)` 保持无障碍语义；MD3/Liquid Glass 保持 M3 `Switch`。
    `SettingSegmentedRow` 在 Miuix 下用官方 `GlassTabRow`（胶囊玻璃标签 +
    `primaryColors` 主题色选中），Liquid Glass 保留 `GlassOptionSlider`，
    MD3 用官方 Expressive `ButtonGroup` + `ToggleButton`（`Md3SingleChoiceButtonGroup`）。
    偏好值不在候选列表时（如损坏或旧版本的深浅色值）不再错误高亮第一项：
    `ShizukuSettings.getNightMode()` 把未知值归一为默认模式；`GlassOptionSlider` 支持
    `selectedIndex < 0` 的无选中态（不画滑块、不高亮文字）；Miuix 的 `GlassTabRow` 只在
    确认命中候选值时才使用（官方组件内部会把非法下标 coerce 成 0）。Miuix 的
    `GlassTabColors.restingContainerColor` 覆盖为调色板校验过的 `palette.cardSurface`
    （官方在无 backdrop 时用的是 resting 而不是传入的 containerColor），
    `selectedContentColor = palette.onAccent`、`contentColor = palette.onCard`。
  - **玻璃明暗与配色**：`GlassMaterials` 与 `GlassEdgeStrokes` 的 `isDark` 按官方约定由
    `MiuixTheme.colorScheme.background.luminance() < 0.5f` 判定；`ShizakoTheme` 的
    `MiuixTheme` 颜色从 XML 主题映射（含 `sliderBackground`），因此玻璃材质明暗跟随
    浅深色/纯黑夜间，主色玻璃层跟随用户主题色或系统动态取色。官方 `MiuixTheme(colors=...)`
    重载不提供 `ColorSchemeMode`（`MiuixTheme.isDynamicColor` 恒 false），所以
    `MiuixNavBar` 显式向 `GlassNavigationBar` 传 `indicatorColor` / `indicatorPressedColor`：
    按实际底栏明暗用主题色 12%/6%（按压 26%/16%），不再退回官方中性黑白。「实时磨砂」
    （BlurView）开关只在纯 Liquid Glass 显示。「底栏显示文字」开关只在 Miuix 显示
    （`AppearancePage`，简单/进阶模式均可见）。
  - **背景采样 `backdrop` 规范**：页面内玻璃控件共享 `MiuixGlassBridge.LocalBackdrop`
    （由 `MiuixGlassBridge.PageBackdropHost` 统一创建 `LayerBackdrop`、提供
    `LocalBackdrop` 并由 `WindowPageBackdropSource` 提供源码 Box；`HintPage` 已内置该宿主）。
    不在 `HintPage` 内的页面 / 对话框若使用 Miuix 玻璃控件，必须自行用
    `PageBackdropHost` 包一层，否则 `LocalBackdrop` 为 null 只能走纯色 fallback
    （`GlassTabRow` 此时会把轨道底色换成不透明卡片色以保证可见）。采样 Box 按 `.layerBackdrop` 在前、
    `drawBehind` 在后的官方顺序绘制**不透明底色 + 与窗口逐像素对齐的真实处理后壁纸位图**
    （`BackgroundHelper.loadWindowBitmap` / `cachedWindowBitmap`，经 `GlassBackdropGeometry`
    按窗口 centerCrop 与 Box 在窗口中的位置偏移计算目标矩形，后台 IO 监听 `imageVersion`
    自动重载），因此屏幕上显示的就是窗口背景（不再用 `surface` 渐变盖掉自定义壁纸）、离屏采样
    缓冲 alpha 恒为 1 且包含真实壁纸颜色，玻璃卡片/按钮/开关模糊后透出背景图。采样 Box 不含
    任何玻璃控件，不会自采样；低版本（无 RuntimeShader）`backdrop` 为 null，`glassPanel`
    走半透明 `fallback` 直接透出窗口背景。
- 文字可读性（对比度）统一约束：
  - `ui/theme/Contrast.kt`（纯 JVM 可测）提供 WCAG 相对亮度、对比度、半透明前景/背景合成
    （`compositeOver` / `flatten`）、`ensureReadable`（不足 4.5:1 时保持色相向白/黑调整，
    再退回黑白）与 `ensureBackgroundContrast`（前景色必须固定时把底色向黑/白混合至达标，
    供 Miuix 开关白色滑块使用）。`resolveHintPalette` 里所有文字/强调色都以**实际卡片有效底色**
    `cardSurface = flatten(glassFillTop, colorSurface)` 为基准做 ≥5:1 兜底，`onAccent`
    对 `accent` 同样兜底，因此按钮、标签、状态徽章、底部栏在动态取色/主题色/自定义背景
    变化时都不会出现撞色；`HintPalette.card` 在玻璃风格下也等于 `cardSurface`，
    Compose `AlertDialog` 等用 `palette.card` 做底时与 `onCard`/`variant` 天然成对。
  - **自定义背景明暗翻转**（`app/GlassTextAdaptation.kt`，纯逻辑可测）：只有玻璃管线 +
    自定义背景且「背景明暗与主题深浅相反」时才叠 Overlay——
    浅色主题 + 深色背景 → `ThemeOverlay.Glass.OnDarkBackground`（亮字、淡白卡片、深色
    surface 容器、`colorPrimary/colorError` 翻到 `*Container` 那对亮色 accent）；
    深色主题 + 浅色背景 → `ThemeOverlay.Glass.OnLightBackground`（暗字、淡黑卡片、浅色
    surface 容器、accent 同样翻转）。Overlay 同时覆盖 View 的 `colorOnSurface*` /
    `colorSurface*` / `colorPrimary` / `colorError` 与 Compose `ShizakoTheme` 解析出的
    `ColorScheme` / `MiuixTheme`，因此标题、卡片、按钮、输入框、弹窗一起保持一致；
    两层 Overlay 同时覆盖 `android:textColorPrimary` / `textColorSecondary` / `textColorTertiary` /
    `textColorAlertDialogListItem` / `textColorHint` —— AppCompat / 平台 `AlertDialog` 的正文与
    标题读的是 `?android:textColorPrimary`（基主题里是具体色值），不翻会出现「浅底白字」；
    `GlassWindow` 在翻转模式下改用与主题一致的不透明圆角表面，避免固定的浅/深玻璃底
    与翻转后的文字撞色；MD3 风格不使用自定义壁纸（`AppActivity.applyCustomBackground`
    直接回落 `android:windowBackground`），防止独立页面透明区域透出图片。
  - 状态栏 / 导航栏图标明暗、顶栏标题 `color/appbar_title`、Miuix 底栏选中/未选中色、
    Miuix `GlassTabRow` 选中/未选中文字色都按当前实际生效的底色选取或由调色板提供，
    不再写死纯白/纯黑；`AdaptiveTextHelper` 阈值取 0.46（黑/白对比度分界），
    副标题 alpha 0.86。非 HintPage 页面的玻璃控件仍按 `PageBackdropHost` 规范接入。
- Miuix 的 View/XML 主题（`AppActivity.onApplyUserThemeResource`）：在动态取色 /
  基础主题 / 用户色板之后、`ThemeOverlay.Glass` 之前应用 Miuix Overlay——非纯黑
  夜间应用 `ThemeOverlay.Miuix`（`colors.xml` 与 `values-night/colors.xml` 的
  `miuix_*` 中性色，以及指向 `ShapeAppearance.Ksu.Miuix.*` 的
  `shapeAppearanceMediumComponent` / `LargeComponent`，`cornerSize` 16dp）；纯黑
  夜间激活（`ThemeHelper.isBlackNightActive`，与基础 `ThemeOverlay.Black` 触发条件
  一致）时再紧接着叠 `ThemeOverlay.Miuix_Black`（`parent=""`，只把 background /
  surface 容器压成纯黑）。不能写成 `Miuix_Black` / `Miuix` 二选一，否则会丢掉 16dp
  `shapeAppearance*` 与 `miuix_*` 描边 / 文字色。随后叠加的 `ThemeOverlay.Glass`
  把卡片与对话框指向玻璃样式（本身不覆盖 `shapeAppearance*`），因此纯黑夜间下背景
  为纯黑而卡片仍保留玻璃材质；自定义背景明暗与主题相反时、在 `ThemeOverlay.Glass` 之后叠
  对应方向的 `ThemeOverlay.Glass.OnDarkBackground` / `OnLightBackground`；
  最后再叠 `ThemeOverlay.Miuix.Buttons` 覆盖 View 按钮为
  14dp 圆角矩形样式。Miuix 的弹窗窗口底使用 `window_background_glass_miuix`
  （16dp 圆角 + `@color/miuix_card_background`），不再套 Liquid Glass 的 28dp 玻璃底；
  `GlassWindow.applyFlippedSurface` 的圆角也按 Miuix 取 16dp。Miuix 其余卡片 / 按钮 /
  开关 / 分段控件的 16dp 圆角与 View 主题一致。
  圆角落点：View 卡片（`Widget.Ksu.Card` 未写死 `cardCornerRadius`）与 Compose
  `HintScaffold` 卡片（`palette.cardCorner`）均读取
  `shapeAppearanceMediumComponent`（Miuix 下含纯黑夜间均为 16dp）；Miuix Compose
  按钮为官方 16dp squircle 圆角，View 按钮为 14dp 圆角矩形；24dp 胶囊按钮只属于
  Liquid Glass。
- Miuix 的 Compose 主题包装：`ShizakoTheme` 在 `UiStyle.isMiuix` 时额外包一层
  `top.yukonga.miuix.kmp` 的 `MiuixTheme`，颜色由 `resolveMiuixColors` 从已解析的
  M3 `ColorScheme` 映射生成，因此主色跟随主题色 / Android 12+ 动态取色，浅深色与
  纯黑夜间也沿用同一配色来源。`HintScaffold.resolveHintPalette` 的缓存 key 使用
  真实 `UiStyle.current` 而非仅 `HintStyle`，避免 Miuix 与 Liquid Glass 共用
  `HintStyle.GLASS` 时串用圆角或配色缓存。
- 浅色、深色、跟随系统，以及可选的纯黑夜间主题。
- Android 12+ 系统动态取色；关闭后可选择内置色板。
- 自定义背景图片、裁切、模糊与明暗。
- 底部栏入口显示与顺序；API 日志入口也只由 `NavTabs` 管理。

界面风格与主题的切换语义：

- `UiStyle.current` 是可观察的 Compose 状态，`UiStyle.apply(value)` 立即更新它，
  但不改变已解析的 Activity XML 主题。
- 设置页（`SettingsFragment.setUiStyle`）写入偏好并调用 `UiStyle.apply` 后，经
  `switchWithTransition { recreateSoon() }` 重建 Activity，因为 `?ksuCardStyle`
  等 XML 主题属性只在 Activity 创建时解析（`computeUserThemeKey()` 包含
  `getUiStyle()`）。首次引导（`SetupActivity.applyUiStyle`）写偏好并调用
  `UiStyle.apply` 后同样 `recreate()`：否则引导后续步骤停留在旧 XML 主题（旧圆角 /
  旧中性色 / 旧 View 样式），与进入主界面后的 Miuix / Glass 外观不一致。
  `ShizakoTheme` 的 `colorScheme` 也以 `UiStyle.current` 作为 `remember` key。
  主题色、动态取色与明暗 / 纯黑夜间切换依赖 Activity 主题重解析或 AppCompat 夜间模式重建。
- Liquid Glass 的 Haze 固定使用 `1.7.0`（不升级到 `2.x` / `haze-glass`）；`miuix-glass`
  仅服务于 `ui_style=miuix` 风格。已停用的 Haze 材质选择和旧 Preference 设置页不属于架构组成。

Miuix 依赖与 `minSdk 24` 不变量：

- `manager/build.gradle` 直接声明 `miuix-ui`、`miuix-material`、`miuix-glass`
  （`0.9.5-rc08`，要求 Kotlin 2.4.21 与 compileSdk 37.2）。该版本把 `GlassShape` 的
  `smoothing` 参数改名为 `extension`（1 = 圆弧、1.1 = 默认超椭圆），现有代码已按新签名
  调整（`AppSwitch` 半圆胶囊显式取 `extension = 1f`）。`miuix-glass` 传递引入
  `miuix-blur`（其 AAR Manifest 声明 `minSdkVersion=33`）；玻璃模糊与折射依赖 Android 13+
  的 `RuntimeShader`，`isRuntimeShaderSupported()` 在 Android 上即 `SDK_INT >= 33`。
- 按官方 Glass Surfaces 文档（https://compose-miuix-ui.github.io/miuix/guide/glass），
  `minSdk 24` 应用在 Manifest 声明 `<uses-sdk tools:overrideLibrary="top.yukonga.miuix.kmp.blur" />`
  以完成清单合并。官方 `glassPanel` / `GlassNavigationBar` / `GlassTabRow` 内部已做
  `backdrop == null || !isRuntimeShaderSupported()` 的 fallback（回退为半透明填充或
  `MiuixTheme.colorScheme.surfaceContainer` 纯色填充）。
- **安全不变量**：在 `overrideLibrary` 存在且 `minSdk=24` 期间，应用自身封装层
  （`MiuixGlassBridge.rememberPageBackdrop` / `asPageBackdropSource`、`MainActivity` 的
  `ViewTreeBackdrop` 创建、页面与控件的非官方自定义 shader 入口）必须先检查
  `isRuntimeShaderSupported()`（API ≥ 33）才挂采样层或实例化采样源；API 24–32 设备一律
  传 `backdrop = null` 或 `null` 采样源，禁止在低于 Android 13 的设备进入 shader 录制或
  调用自定义采样 `draw`。Android 13 以下设备因此不触发模糊层（按官方预期回退）。

## 9. Dhizuku / Device Owner

激活命令的目标组件必须同时使用 applicationId 和真实类名：

```text
com.churan.shizako/moe.shizuku.manager.dhizuku.DhizukuAdminReceiver
```

DO 无法按普通管理员移除；正式包只能由 DO 自己调
`DevicePolicyManager.clearDeviceOwnerApp()`。退出前先在仍是 DO 时清理策略残留
（各应用委派 scopes、锁任务、禁相机/截屏/状态栏、锁屏禁用特性等），退出后再兜底移除
仍残留的 active admin。`res/xml/dhizuku_device_admin.xml` 必须与官方 Dhizuku 一样声明
完整的 `<uses-policies>`（相机、锁屏特性、全局代理、密码/锁屏等）与
`<support-transfer-ownership />`：非 coexistence 路径下系统会按声明位校验 Device Owner
API，缺声明会被 `SecurityException` 拒绝。

管理身份分四态：`NONE`、`DEVICE_ADMIN`、`PROFILE_OWNER`、`DEVICE_OWNER`，由
`DhizukuAdminState` 统一判定，优先级为 Device Owner > Profile Owner > 普通 Device Admin。
普通 Device Admin 只能由组件所属应用对当前用户调用 `removeActiveAdmin()` 撤销；
该调用明确是异步的，成功判定最多等待 15 秒，不能因短暂仍处于 active admin 就误报失败。
Profile Owner 必须先走 `clearProfileOwner(adminComponent)`，再清理残留的 active admin；
托管资料中的 owner 不允许自行清除时直接显示系统错误。Device Owner 只能走
`clearDeviceOwnerApp()`。激活页统一承载 Dhizuku 的普通 Device Admin、Profile Owner 与 Device Owner 三类撤销入口，
任何 Owner 状态都不得进入普通管理员撤销入口。

普通 Device Admin 不等于 Device Owner，也不能提供 Dhizuku 的 DO 能力。Dhizuku 模式是
独立于 Shizuku 兼容主服务的特权通道：它只让 Dhizuku-API 应用借用 Shizako 的 Device Owner
权限，不会启动或保活普通 Shizuku-API 应用所连接的 `shizako_server`。后者仍必须通过 Root、
无线调试或电脑 ADB 启动。

`DhizukuProvider` 是导出的 ContentProvider，手写 `onTransact` 转发 DO 能力：

- `remoteTransact` 必须复制转发头之后的数据，不能把原 Parcel 直接交给目标。
- `remoteProcess`、`setDelegatedScopes`、`remoteTransact` 共用调用方授权检查。
- 委派 scope 需要 API 26 守卫；软件模式关闭或不是 DO 时应返回不可用。

当 Shizako 自己持有 Device Owner（Android 9+）时，一站式激活页的 Dhizuku 卡片提供「转移设备所有者」：
候选目标只从已安装、exported 且受 `BIND_DEVICE_ADMIN` 保护、其 device_admin XML 声明了
`<support-transfer-ownership />` 的 Device Admin 应用里选取（排除本应用）；确认后调用系统
`DevicePolicyManager.transferOwnership(admin, target, bundle)`，并轮询
`isDeviceOwnerApp(target)` 确认结果。成功后关闭 Dhizuku 软开关并清空本地授权白名单；
失败按原因提示，状态不变。目标枚举与转移都在后台线程执行。
同一卡片还提供「归还给其他管理器」：候选在普通可转移目标中筛选声明了 Dhizuku 服务
Provider（`<pkg>.server.provider` / `<pkg>.dhizuku_server.provider`）的应用，供把
Device Owner 交还给其它已安装的 Dhizuku 兼容管理器（如官方 Dhizuku）。

如果设备已有其它兼容 Dhizuku 的 Device Owner，激活入口可通过 Dhizuku 协议接管：

- 只接受当前真实 DO、且 `<owner>.dhizuku_server.provider` 实际解析到同一包的服务；
  官方 `com.rosan.dhizuku` 使用固定 Provider / 授权 action 名称，兼容 fork 使用派生名称。
- 先向旧 owner 请求 Dhizuku 权限，再把系统 `IDevicePolicyManager` Binder 经
  `com.rosan.dhizuku.server` 远端事务信封交给旧 owner 执行
  `transferOwnership(oldAdmin, ShizakoAdmin, bundle)`。
- Android 9+ / API 28 才支持所有权迁移。Shizako 的
  `res/xml/dhizuku_device_admin.xml` 必须声明 `<support-transfer-ownership/>`。
- 旧 Dhizuku 的“允许所有权变更”开关、Provider、授权回调或目标声明任一不满足时，
  状态保持不变并明确失败；不能绕过旧 owner 的安全开关。
- 转移成功后等待系统真实状态变为 Shizako Device Owner，且重启后由系统继续持有；
  `DhizukuOwnershipTransfer` 负责协议与状态确认，`DhizukuTransferPolicy` 负责纯协议映射。

授权白名单保存在 CE prefs `dhizuku.xml` 的 `granted_uids`。`granted_uids` 的所有读改写
必须经同一把锁（授权弹窗、批量授权、列表清理会并发修改）。已卸载应用残留授权的清理
只在 `PackageManager` 明确返回无包时批量执行，不得在列表读取里隐式 revoke。
应用管理页（`AppsFragment`）把 Shizako 与 Dhizuku 支持的应用合并为**统一列表**：
Shizako 应用来自 `AuthorizationManager.getPackages()`；Dhizuku 候选列出**所有支持
Dhizuku 的应用**而不只是已授权白名单，识别依据是 manifest 请求了
`<某包名>.permission.API` 且该前缀核对为一个真实 Dhizuku 服务端（官方包、本应用或
`<prefix>.dhizuku_server.provider` 能解析到；dhizuku-api 客户端库会把自己的
`${dhizuku}.permission.API` 合并进宿主 manifest）；白名单里存在但静态未识别的 uid
也兜底补入。同一包（同 uid）同时支持两条通道时只保留一行并显示两枚通道徽章
（Shizako / Dhizuku，仅表示通道类型，授权状态由开关表达）。只属于单一通道的行用开关直接
切换该通道授权（Shizako 走 `AuthorizationManager`，Dhizuku 写白名单，Provider 侧仍有
`isDeviceOwnerActive()` 门禁）；同时支持两条通道的行只保留「管理」入口，在弹窗里展开
两个通道的开关（递进披露）。批量操作按选中应用所属通道分流，同时覆盖两条通道时先让
用户选择目标通道，模板套用则由 `BatchFlow` 同时处理两边。Shizako 服务离线但仍有
Dhizuku 应用时，列表保留 Dhizuku 应用并在顶部显示离线提示条（不整页遮住）；
`AppsFragment.onResume` 与列表清理必须无条件重新查询 Shizako 服务与 Dhizuku 白名单
（后台线程），不得用「数据新鲜」缓存跳过，否则刚撤销/重授的条目会继续显示旧状态。
Dhizuku 的激活、取消设备所有者 / 设备管理员 / 配置文件所有者、转移设备所有者统一在
一站式激活页（`ActivationFragment` / `ActivationScreen`）提供；工具箱的 Dhizuku 入口
也指向该页，应用列表页不再保留 Dhizuku 分页。`isPermissionGranted` 必须与特权事务共用
`isDeviceOwnerActive()` 门禁；所有权转移的权限回调只接受旧 owner 应用 uid；
`DhizukuProvider` 的远程进程 IO 用 AutoClose 流，并在客户端 binder 死亡时结束子进程。
用户解锁前，`DhizukuProvider` 的全部 Device Owner 能力必须 fail closed；
CE prefs 延迟到解锁后初始化，解锁后的同一进程可直接恢复读取，无需重启。
`DhizukuPermissionActivity` 用真实启动方 UID 校验 extras 中的 uid。Android 16 起系统默认
隐藏未共享身份的 `launchedFromUid`（调用方需使用 `ActivityOptions.setShareIdentityEnabled(true)`）；
旧版客户端既无 launched UID 也无 callingPackage 时只允许弹窗确认，不得静默回传既有授权或自动放行。

## 10. 批量授权与模板

批量操作覆盖 Shizuku 权限和 Dhizuku 委派。

必须保持：

- 授予 = 并集，不删除已有权限。
- 撤销 Dhizuku = 移白名单并清空该包 scopes。
- “撤销本批次”只还原本批新增；原本已有的权限不能误删。
- 已存在、无需操作的项目记 `SKIPPED`。
- server 中断时暂停队列，保留已处理结果。
- 模板可同时包含两类操作，因此可能产生多条批次记录。
- 模板导入是版本化 JSON，冲突支持重命名、跳过、覆盖。

批次记录含处理前快照。没有快照的旧记录不能猜测“原本没有权限”，否则可能误撤销。
缺少快照（或旧快照没有 scopes 字段）的撤销项按 `SKIPPED` 处理，不写白名单也不写 scopes。

Dhizuku scopes 写回保留“目录内已知”或“系统当前已有”的 scope；只有既不在目录、系统
当前也没有的字符串才丢弃，避免批量/模板写回顺手清掉系统新增或目录未收录的委派。

模板套用需按应用补 Dhizuku 白名单：已有全部 scopes 但没有本地白名单的应用也要纳入
执行（只看 `addScopes` 会漏掉）；Shizuku 段失败不阻断 Dhizuku 段，只有用户取消才整体停。

关键类：`BatchExecutor`、`BatchFlow`、`BatchStore`、`TemplateStore`、
`DhizukuScopes`。

## 11. EXEC_SHELL 自动化

请求：

```text
action: com.churan.shizako.action.EXEC_SHELL
component: com.churan.shizako/moe.shizuku.manager.automation.ExecShellReceiver
extras: request_id, command, token, optional timeout_ms
```

结果只发到令牌绑定的包，不回给广播发送方。

安全链：

1. 必须显式指定组件。
2. 令牌必须解密成功并常量时间比较。
3. 绑定包当前签名必须匹配。
4. API 34+ 校验真实发送方 UID/包名；取不到发送方身份时拒绝（fail closed）。
5. API 24–33 没有可靠的广播发送方身份，静态签名验证的强度取决于令牌保密。
6. 命令首词必须在白名单。
7. shell 元字符默认拒绝，用户可逐项放行。

旧版 `TaskerReceiver` 广播仍保留给特权自动化，但接收器受
`INTERACT_ACROSS_USERS_FULL` 保护：仅 adb shell（uid 2000）或 root 可发送，普通第三方
应用会被系统拒绝。`DOWNLOAD_UPDATE` 只接受带 host 的 HTTPS 地址，F-Droid 版禁用。

执行：

```text
ExecShellReceiver
  -> AutomationExecService（前台服务）
  -> 平台拒绝启动时 goAsync（约 50s 上限）
  -> AutomationRunner
  -> AutomationExecutor
  -> Shizuku newProcess / su -c
```

每个令牌并发上限为 5。输出截断到 64 KB，但必须继续消费管道，避免子进程因 pipe 满而阻塞。

令牌明文不落盘；AES-GCM 密钥在 AndroidKeystore。

## 12. 安装器

外部入口是 `ApkInstallActivity`。判定顺序不能改变：

```text
读取 launchedFromUid/Package
  -> 本应用 UI
  -> 系统 Resolver
  -> 信任列表“包名 + uid + 当前签名”三项匹配
  -> 未受信普通 APK 交给系统安装器
  -> 未受信 APKS / XAPK / 批量文件打开 Shizako 手动队列
  -> 未知调用方或任一不匹配则拒绝
```

必须在复制、解包或执行 pm 之前完成调用方判定，否则重新打开提权链。
未受信调用方不得进入 Shizako 特权静默安装；手动队列必须由用户点“开始”。
目标构建未声明 `REQUEST_INSTALL_PACKAGES`（F-Droid 变体）或用户尚未授权系统安装器时，
普通 APK 也必须进入 Shizako 手动队列，不能调用会抛 `SecurityException` 的
`canRequestPackageInstalls()` 判断或落到系统“未知来源”设置页。

支持：

- 普通 APK。
- `.apk1` / `.apk.1`。
- XAPK：`manifest.json`、splits、OBB。
- APKS：`toc.pb`，失败时退化为扫描 APK。

split 安装使用 shell/root 执行：

```text
pm install-create -r -t -S <size>
pm install-write ...
pm install-commit
```

取消或失败时 `pm install-abandon`。base 的 split 名必须是 `base.apk`。

OBB 文件名只接受不含 `..`、不以 `.` 开头的 `[A-Za-z0-9._-]+.obb`；规划阶段跳过非法
条目，执行层再次校验包名与 OBB 名，并对所有动态 shell 参数做 POSIX 单引号转义。

安装前校验：

- 恰好一个 base。
- manifest 包名等于 base 包名。
- 所有 split 签名一致。
- 足够磁盘空间。

签名读取不能只依赖 `getPackageArchiveInfo()`；单个 split 可能返回未知签名，
应解析 APK Signing Block。

批量队列顺序执行，单项失败继续。进程被杀后不自动续跑，只保留未完成列表。

## 13. IStorageProxy

接口挂在 `IShizukuService`：

```text
getStorageProxy() = transaction 107

IStorageProxy:
1  listDirectory
2  openFile
3  tarDirectory
4  restoreTarDirectory
5  copy
6  delete
7  mkdir
8  exists
9  info
10 lastLayer
```

每次方法调用都必须重新检查：

1. Shizuku 授权。
2. `FLAG_STORAGE_PROXY` 能力位。

管理器 UID 放行；普通 Shizuku 授权不会自动带存储代理能力。

路径安全检查顺序：

1. 绝对路径。
2. 拒绝 `..` 段、控制字符和 shell 元字符。
3. canonicalize。
4. canonical 路径必须位于白名单根。
5. 删除时额外保护白名单根、祖先、按任意用户编号的用户存储根（`/storage/emulated/<n>`、
   `/data/media/<n>`、`/data/user/<n>`、`/data/user_de/<n>`、`/mnt/user/<n>` 系列）以及
   `Android`、`Android/data`、`Android/obb`、`Android/media` 容器；具体应用子目录和普通文件仍可删除。

白名单根：

```text
/data/data
/data/user
/data/app
/data/local/tmp
/sdcard
/storage/emulated
/mnt/user
/data/media
```

允许 `~`，因为现代 `/data/app/~~hash==/.../base.apk` 包含它；shell 调用必须
按 `"$1"` 传参，不能做波浪号或 glob 展开。

访问降级：

```text
direct
  -> shell pipe
  -> run-as（仅 ADB/shell 且 debuggable）
  -> content://
```

写操作只走可靠直连层。`run-as` 不得绕过硬性 debuggable 检查。`content://` 只支持读，
写模式直接拒绝（不再返回只读流）。

复制（copy）拒绝目标等于源路径或位于源目录内（防止复制进自身子目录无限递归、以及
文件复制到自身被截断）；复制和删除都不跟随符号链接：复制跳过源里的链接并拒绝覆盖
链接目标，删除只删链接本身（`lstat` 判定），避免链接指向的白名单外内容被读写。

tar：

- ustar + gzip。
- 仅普通文件和目录。
- 拒绝绝对路径、`..`、反斜杠、控制字符、符号链接和设备文件。
- 校验 checksum。
- 长路径：ustar 的 prefix(155)+name(100) 拆不下时，写入端写 GNU longname（'L'）扩展
  条目；恢复端同时支持 GNU 'L' 与 pax（'x'）的 `path=` 记录，'K'/'g' 跳过。
- 条目数上限 20 万。
- 单文件超过 8 GiB 直接失败。
- 恢复 mtime；权限 best-effort。
- 替换恢复先把旧顶层条目移入 staging 回滚区再换入新条目；失败逆序回滚，回滚不完整时
  保留 staging，不删除旧备份。

`restoreTarDirectory(path, tar)` 的 `path` 是归档条目的父目录（与 `tarDirectory` 的
`<目录名>/` 前缀对应）：先解到同文件系统的 staging，成功后替换 `path` 下的顶层条目；
失败只清 staging，旧数据保持不变。每个顶层替换目标（如 `Android/data/<pkg>`）都会
做受保护根 / Android 容器校验（`TarExtractor.extractReplacing`），受保护目标会拒绝并
回滚。管理器不再提供应用数据备份/恢复页面，当前入口只管理第三方应用的存储代理
能力位与运行状态。

## 14. 模块、更新、保活和终端

ADB 模块：

- 目录：`files/adb_modules/<id>`。
- 执行时设置 `MODDIR`。
- WebUI JS Bridge 的命令 cwd 必须受模块目录约束。
- 非 root 读不到 App 私有模块目录；exec 可回退 `/data/local/tmp`，但路径逃逸仍须拒绝。

更新：

- `UpdateChecker` 查 GitHub release 和镜像。
- JobScheduler 周期检查，旧的 RTC_WAKEUP 只保留兼容/开机兜底。
- 安装通过系统安装器。

保活：

- `WatchdogService` + `KeepAliveDaemon`。
- shell 心跳；新鲜心跳存在时不重启。
- 无障碍服务按前台、息屏、省电状态改变心跳间隔。
- `BootStartService` 是独立的一次性开机启动，不是保活服务；完成后必须 stopSelf。

启动恢复与配对：

- `AdbPortPersistence` 负责 `persist.adb.tcp.port` 的写入、回读和用户开关。
- `FotaAgent` 负责三星 system UID 路径的可用性校验与前台触发。
- `AdbPairingRunner` 是通知配对和自动配对共用的配对事务；密钥只在成功后提交。
- 自动配对的无障碍配置必须继续限制 packageNames，不能在运行时扩大为全屏读取。
- `ServiceStartHelper.startAdb` 在「无线调试显示已开启但端口发现失败」且持有
  WRITE_SECURE_SETTINGS 时，会把 `adb_wifi_enabled` 关→开强制刷新一次（约 1.2s 关闭
  + 2s 等待注册）再重试端口发现 —— 覆盖重启后系统已报 enabled 而 adbd TLS 监听
  尚未建立/已失效、Wi-Fi 变化后监听僵死等场景；正常路径不多付这段等待。

终端：

- `rish` 脚本和 `rish_shizuku.dex` 必须同目录。
- server 通过 `newProcess` 提供 shell 身份。

## 15. 数据与日志路径

```text
server 授权配置
  /data/user_de/0/com.android.shell/shizuku.json

管理器 DE 设置
  /data/user_de/0/com.churan.shizako/shared_prefs/settings.xml
    authorized_apps_count（最近一次在线实算的已授权应用数；离线时首页标注 last known）

管理器 CE prefs
  /data/data/com.churan.shizako/shared_prefs/
    dhizuku.xml
    batch_store.xml
    permission_templates.xml
    batch_audit.xml
    automation.xml
    trusted_installers.xml
    install_history.xml
    install_queue.xml

API 审计
  /data/local/tmp/shizako-api.log
  /data/local/tmp/shizako-api.log.off
  /data/local/tmp/shizako-api.log.old

API 日志轮转大小
  512 KiB
```

改 shared prefs 前必须 force-stop App，避免进程内缓存回写覆盖。直接改文件时注意属主和 SELinux label。

## 16. 必须保持的安全不变量

- 所有导出的高权限入口 fail closed。
- 外部 Activity 必须先确认真实启动方，未知即拒绝；Dhizuku 授权弹窗在 Android 16 身份不可得时
  只允许弹窗确认，不得静默回传已授权状态。
- 每个 Binder 方法重新校验调用方，不能只校验获取代理。
- 应用列表枚举只允许管理器 UID，普通 Shizuku 授权不附带该能力。
- 存储代理权限位与普通 Shizuku 授权分离。
- 路径 canonical 前后都必须检查。
- 存储恢复不得覆盖受保护根/容器，替换失败必须保留或恢复旧数据。
- tar、APK、XAPK、APKS 只接受预期的普通条目。
- shell 命令参数使用固定参数形式，不拼接未验证字符串。
- 旧版 `TaskerReceiver` 广播受 `INTERACT_ACROSS_USERS_FULL` 保护，仅 adb shell/root 可用；
  更新下载只接受 HTTPS。
- 自动化广播必须显式组件、令牌、签名，并尽可能校验发送方。
- FOTA 命令广播必须 setPackage，并在发送前校验目标包精确 uid 1000。
- starter 发现其他 UID 的旧 server 无法终止时，只有 system UID 路径可继续；
  shell/root 必须退出，不能留下两个 server 竞争同一 Binder。
- 持久 ADB 端口只能在写入并回读成功后显示为开启。
- 无线调试端口本机兜底的 ADB 探测只连 `127.0.0.1`、只发握手头；bind 占用扫描和探测都只在
  本机 ephemeral 范围内且有界；不得读取密钥、发签名或放宽配对/授权检查。
- 自动配对服务只读取声明的 Settings 包，不得记录或保存配对码。
- 服务端改动必须重启 server 后验证。
- 不放宽系统检查来“让功能可用”。

## 17. 已知高风险项

以下属于软件架构风险，不是开发环境经验。改相关模块前必须重新查证代码和测试。
状态只允许「已修复-已验证 / 已修复-待验证 / 待验证 / 待真机确认」；修复或完成设备
验证后必须同步更新本表，并写明对应的自动化测试或验证手段。

| # | 风险 | 状态 | 验证 |
|---|------|------|------|
| 1 | `DhizukuProvider.isCallerAuthorized()` 已通过 `DhizukuAuthorizationPolicy` 只认 `dhizukuGranted`，不得退回混入普通 Shizuku 授权 | 已修复-已验证 | `DhizukuAuthorizationPolicyTest` |
| 2 | `DhizukuScopes.writeInternal()` 过滤系统上未知委派 scope，批量写回会丢数据 | 已修复-已验证 | `DhizukuScopesTest`（保留“系统已有但目录未收录”的 scope） |
| 3 | 模板套用漏掉“已有全部 scopes，但没有 Dhizuku 白名单”的应用 | 已修复-待验证 | `AppDiff.needsDhizukuWhitelist` 纳入预览与执行；待 UI 回归 |
| 4 | 批量快照缺失时按“原本无权限”处理，误撤销非本批新增授权 | 已修复-待验证 | 缺快照项记 `SKIPPED`；待设备流程回归 |
| 5 | API 34+ 自动化的发送方校验和真机 Tasker/MacroDroid 调用缺少完整验证 | 待验证 | 只有 JVM 策略单测，需真机回归 |
| 6 | Android 13+ 存储代理降级和真实 content URI 缺少完整设备验证 | 待验证 | 写模式已拒绝；`run-as` / content 读链路待真机验证 |
| 7 | release/R8 包没有完成与 debug 等价的设备回归 | 待验证 | debug 构建与单测已通过，发版前补 release 设备回归 |
| 8 | Android 16 默认隐藏未共享身份的 `launchedFromUid`；依赖它的调用方鉴权需兼容处理 | 待真机确认 | `DhizukuPermissionActivity` 已有旧客户端弹窗路径（`DhizukuPermissionPolicyTest`）；`InstallCaller` 收到无效 UID 时当前直接拒绝，需真机确认后决定是否补降级路径 |

## 18. 构建

Windows 下不要依赖 `gradlew.bat`。准备：

```text
JAVA_HOME=E:\build-env\sdk\jdk\jdk-21.0.2
GRADLE_USER_HOME=E:\build-env\gradle-home
ANDROID_SDK_ROOT=E:\build-env\sdk
ANDROID_HOME=E:\build-env\sdk
```

推荐统一入口：

```powershell
powershell -ExecutionPolicy Bypass -File tools/agent/Invoke-AgentGate.ps1 -Profile Fast
powershell -ExecutionPolicy Bypass -File tools/agent/Invoke-AgentGate.ps1 -Profile Compile
powershell -ExecutionPolicy Bypass -File tools/agent/Invoke-AgentGate.ps1 -Profile Module
powershell -ExecutionPolicy Bypass -File tools/agent/Invoke-AgentGate.ps1 -Profile Full
```

Linux / macOS / CI 使用等价脚本：`bash tools/agent/agent-gate.sh --profile <档位>`；
`bash tools/agent/agent-context.sh` 等价于 `Test-AgentContext.ps1`。`.github/workflows/checks.yml`
在 push / PR 时运行文档门禁与 `Module` 档位（debug 构建 + 全部 JVM 单测）。

档位：

- Fast：定向或全部 JVM 单测。
- Compile：manager debug 编译。
- Module：debug 编译 + 全部单测。
- Full：debug + 全部单测 + release。

`manager/build.gradle` 的 `collapseReleaseResourceNames` 在 Gradle 9 下必须通过
`project.services.get(org.gradle.process.ExecOperations).exec {}` 调用 `aapt2 optimize`
（`Project.exec` 已在 Gradle 9 移除），并显式保持
`optimizeReleaseResources` → `collapseReleaseResourceNames` → `packageRelease` 顺序，
不能只依赖 `finalizedBy` 保证打包拿到折叠资源名后的 `.ap_`。
发版时若同步修改 `AGENTS.md` 的 `versionCode` 基线，必须同时更新
`tools/agent/Test-AgentContext.ps1` 中的 `versionCode` 标记字符串，否则文档门禁会失败。

F-Droid 变体使用 `-Pfdroid`，产物版本名自动追加 `-f`，并启用
`src/fdroid/java` 与减项 manifest；普通发行版启用 `src/github/java`。
AI 服务商预设和推荐应用下载地址只能放在各自源码集，F-Droid 包内不得出现
专有 AI 端点或第三方 APK 镜像地址。自更新、推荐应用下载、AI 入口和非官方
更新反代仍统一由 `FdroidBuild` fail closed。

F-Droid 发布完成以官方索引为准，而不是以本地 `-f` APK 或已打开 MR 为准：
仓库 recipe 更新后，必须基于 `fdroid/fdroiddata` 最新 `master` 提交更新 MR；
MR 合并并完成 F-Droid 构建后，`https://f-droid.org/api/v1/packages/com.churan.shizako`
返回目标 `versionCode` 和对应 `-f` 版本名，才能标记发布完成。

从 zako4.51 起 F-Droid 采用上游签名可复现发布：recipe 配置 `Builds.binary`
（`releases/download/%v/shizako-fdroid-release.apk`）与 `AllowedAPKSigningKeys`
（项目 release 证书指纹）。F-Droid 用源码重建并与该参考包做签名复制比对，通过后
直接分发开发者签名的 APK，不再用 F-Droid key 重签，因此 GitHub 版与 F-Droid 版
同签名、可互相覆盖升级。参考包只在本地按 recipe prebuild 等价流程 + Build Tools 34
`apksigner`（仅 v2/v3）以项目 release key 生成（keystore 与口令不写入 GitHub Actions
secrets，CI 不参与参考包签名）：`tools/fdroid/build-reference-apk.sh <git-ref>` 生成，
加 `--upload` 时按配方 `binary` URL 自动定位已存在的 Release 并上传资产（不创建
tag/Release；远端同名资产内容不同默认拒绝覆盖，需 `CLOBBER=1`；token 取自 `GH_TOKEN`
等环境变量）。脚本直接读取配方 `AllowedAPKSigningKeys` 校验签名证书指纹。F-Droid（F版）
发布的具体步骤、脚本参数、配方模板与 MR 流程以 `md/F版发布流程.md` 为准（仅 F版 任务读取）。
GitHub Release 必须同时承载普通版 APK 与参考包 `shizako-fdroid-release.apk`，
两个发布通道分别验收。

每次正式发布必须同时创建并推送版本 tag 和 GitHub Release；只推送源码不算发布。

日志和 JSON 摘要位于 `build/agent-gate/`。

不要同时运行模拟器和 Gradle 构建。本机内存压力曾导致宿主崩溃。

签名配置位于 gitignore 的 `signing.properties` 和 `shizako.jks`，不得提交或外传。

## 19. 测试

当前纯 JVM 测试组：

```text
AutomationPolicyTest
InstallPolicyTest
InstallQueueModelTest
ArchivePlanTest
StorageErrorTest
StoragePathsTest
TarExtractorTest
TaskerAutomationPolicyTest
DhizukuAuthorizationPolicyTest
DhizukuBootPolicyTest
DhizukuAdminStateTest
DhizukuTransferPolicyTest
DhizukuPermissionPolicyTest
SetupPermissionPolicyTest
VendorBackgroundSettingsTest
StartupAdbPolicyTest
ServerIdentityTest
BootLaunchPolicyTest
FotaAgentTest
PcAdbCommandTest
LocalAdbPortScannerTest
ActivationHubStateTest
```

验证优先级：

1. 纯逻辑单测。
2. debug 编译。
3. Android 虚拟机/AVD 最小闭环。
4. release/R8。

JVM 单测和编译不等于 Android 运行时验证。涉及 UI、Binder、server、权限、安装、
存储、自动化、Dhizuku 或模块的改动，必须安装 debug APK 到 Android 虚拟机并留下
实际运行证据。真机只用于补充厂商差异或用户明确要求的场景。

常用设备命令：

```text
pidof shizako_server
cat /data/user_de/0/com.android.shell/shizuku.json
tail -20 /data/local/tmp/shizako-api.log
uiautomator dump
logcat -d -s AndroidRuntime:E
```

模拟器环境曾包含 API 24、26、31。不同 API 的 hidden API、PackageManager
方法签名、FUSE 和权限行为可能不同。

## 20. 代码定位

```text
激活/启动       ActivationRunner, ServiceStartHelper, Starter, starter.cpp
server 权限     ShizukuService, ClientRecord, ConfigManager
授权 UI         AuthorizationManager, RequestPermissionActivity
Dhizuku         DhizukuProvider, DhizukuSettings, DhizukuAdminState, DhizukuScopes
批量/模板       batch/*
自动化          automation/*
安装            installer/*
存储代理        server/storage/*, manager/storage/*
模块            AdbModuleManager, ModuleJsBridge, ModuleWebViewActivity
更新            UpdateChecker, AutoUpdateScheduler, UpdateCheckJobService
保活            WatchdogService, KeepAliveDaemon
本机 ADB 兜底   LocalAdbPortScanner, ProcNetTcp, AdbHandshakeProbe
首页状态计数    ActivationHubState, AuthorizedAppsSnapshot, AuthorizedAppsCount
```

## 21. 代码约定

- 中文注释说明“为什么”和平台限制，不复述语句表面行为。
- minSdk 24；API 26+/30+ 调用加版本守卫。
- 新增文案同步英文、简中、繁中。
- 用户可见失败必须有日志和明确结果，禁止空 catch。
- 新页面优先复用现有子页面壳、Hint 组件和双主题。
- server 和 manager 是两个进程；跨进程改动必须重启服务验证。
- 不提交签名、token、local.properties 或桌面交接材料。
