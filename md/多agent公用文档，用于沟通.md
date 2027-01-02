# Agent 开发过程经验

用途：记录开发和验证这个软件时遇到的非产品性难题，包括检索方法、代码定位方法、
本机工具链、测试手机和模拟器环境。它不是软件问题清单，也不是任务日志。

## 收录范围

只记录：

- 本机开发工具问题：Git、PowerShell、JDK、Gradle、adb、Python、构建脚本等。
- 本机环境限制：内存、路径、编码、网络、端口、终端和权限。
- 手机/模拟器测试环境问题：系统镜像、设备连接、UI 自动化、测试数据写入等。
- 高效检索、定位和验证方法：如何选关键词、先查什么、如何确认信息可信。
- 会反复阻塞开发或验证的工具链缺陷及其规避方式。
- 因缺少设备、镜像、工具而无法验证的长期环境缺口。

不记录：

- App 的 bug、安全漏洞、崩溃或业务逻辑问题。
- 修复软件问题过程中得到的代码级经验。
- 第三方 App 不兼容、API 行为、协议设计或功能实现细节。
- 每次完成了什么、改了哪些文件、测试流水或任务状态。

大多数任务结束后不需要修改本文件。只有第一次遇到某种环境阻碍，且后续 Agent 很可能
再次踩坑时才写入；已有条目优先合并，不按日期追加。

## 分区规则

- 按工具或环境分区，例如 PowerShell、Gradle、adb、模拟器。
- 同一工具的问题放在同一分区，不按任务再建一个同名分区。
- 一个问题只保留一个条目；新现象属于旧问题时补到旧条目。
- 文档不设体量上限；应删除已失效条目并合并重复内容，保持信息可复用。

## 检索与定位

### 代码搜索从精确标识符开始

- 触发：只知道功能名称，不知道代码位置。
- 方法：先选最不可能重复的标识符，而不是搜“授权”“安装”等宽泛中文词。
- 优先搜索：
  - 类名、方法名、常量名。
  - manifest action、permission、component。
  - AIDL transaction、错误码、日志 tag。
  - 资源 key、设置键、prefs 文件名。
  - 特殊错误字符串。
- 命令：
  ```powershell
  rg -n -C 3 "ExactSymbol" .
  rg --files | rg "TargetName|FeatureName"
  ```
- 搜索顺序：入口 -> 实现 -> 调用方 -> manifest/AIDL/资源 -> 测试。
- 不要先通读整个模块，也不要让 Agent 无目标浏览全部源码。

### 错误搜索先精确、再抽象

- 触发：遇到编译、系统 API 或第三方工具错误。
- 方法：先原样搜索错误关键句，再逐层抽象。
- 搜索顺序：
  1. 精确异常类型和方法名。
  2. 去掉本机路径、用户名、临时目录后的错误模板。
  3. 官方 Android/Java/Gradle 文档或 issue。
  4. 对应版本的 AOSP/上游源码和提交历史。
  5. 社区文章只用于补充线索，不能替代源码验证。
- 不要直接搜索“怎么修复 + 整个功能描述”，关键词过宽会得到无关结果。

### Android API 以本地 SDK 和官方源码为准

- 触发：不确定方法签名、API level、AIDL 行为或 hidden API。
- 方法：
  - 查本地 SDK 对应版本的 `android.jar`。
  - 用 `javap` 检查真实签名。
  - 对照 AOSP、Android Developers 和上游项目目标版本源码。
  - 先确认系统版本条件，再判断实现是否可用。
- 博客和问答只能帮助建立假设，最终以 SDK/源码/实测为准。

### 上游问题必须核对具体 tag 或 commit

- 触发：第三方项目“最新版”说法与当前 release 行为冲突。
- 方法：先找报告版本对应的 tag/commit，再查同一提交文件；不要用 main 分支结论代替旧版本。
- 优先检查仓库 issue、PR、release notes 和文件历史。
- 包名、协议或权限兼容结论必须能指向具体源码行或实测证据。

### 外部搜索前先查项目内已有证据

- 触发：准备用 Web 搜索一个项目已有实现的问题。
- 方法：先查架构、环境经验、测试代码和现有日志，再搜外部。
- 外部搜索只解决“项目知识不足”或“平台行为未知”，不能用它覆盖项目代码事实。
- 并行搜索时，各 Agent 使用互不重叠的关键词和文件范围，避免重复阅读同一区域。

## PowerShell / 编码

### Windows PowerShell 5.1 读取无 BOM 中文脚本不稳定

- 触发：由 `powershell.exe` 执行含中文、且没有 UTF-8 BOM 的 `.ps1`。
- 根因：Windows PowerShell 5.1 对无 BOM UTF-8 的解释与 PowerShell 7 不同，
  可能把中文内容解析错并产生假语法错误。
- 处理：工具脚本尽量只用 ASCII；必须含非 ASCII 时使用带 BOM 的 UTF-8，
  或用 `[char]` 码点构造中文；不要仅用 `Get-Content -Encoding utf8` 判断脚本能否解析。
- 验证：`tools/agent/Test-AgentContext.ps1` 改成 ASCII 后可稳定解析。
- 遗留：无。

### PowerShell 输出重定向可能混入不同编码

- 触发：先用 `Set-Content -Encoding utf8` 写日志头，再用 `Tee-Object` 追加外部进程输出。
- 根因：Windows PowerShell 5.1 的流文件编码与显式 UTF-8 写入不一致。
- 处理：统一用 `[IO.File]::AppendAllText(..., UTF8Encoding)` 写日志；
  读取时也显式指定 UTF-8。
- 验证：`Invoke-AgentGate.ps1` 的 JSON 能正确提取 `BUILD SUCCESSFUL`。
- 遗留：无。

### PowerShell 7 启动子进程报环境变量重复键

- 触发：在 PowerShell 7（`pwsh`）中调用 `Start-Process`，报
  `已添加项。字典中的关键字:"HTTP_PROXY"所添加的关键字:"http_proxy"` 或
  `Get-ChildItem Env:` 报 `已添加了具有相同键的项`。
- 根因：宿主进程环境块同时带有大小写不同但键名相同的变量（如 `HTTP_PROXY` 与
  `http_proxy`）。.NET 新版在构建不区分大小写环境字典时直接抛异常，而 Windows
  PowerShell 5.1 不会抛。
- 处理：仅在当前子进程内执行 `Remove-Item Env:HTTP_PROXY, Env:http_proxy, ...`
  （或按需删掉重复的小写键）再调用 `Start-Process`。不要修改系统或用户级持久环境变量。
- 验证：2026-12-27 清理当前进程内重复代理键后，`Start-Process` 启动 emulator 成功。
- 遗留：父进程（如 DSH / 宿主终端）若再次传入重复键，每个新 `pwsh` 调用仍需清理。

## Git

### 当前 DSH PowerShell 会话可能找不到 git

- 触发：直接运行 `git status` 或 `git rev-parse`。
- 根因：当前执行环境的 `PATH` 中可能没有 Git 可执行文件。
- 处理：先检测 `git --version`；不可用时不要伪造状态，改为检查文件和目录。
  需要 Git 操作时向用户报告环境缺失，或使用已配置的 Git 绝对路径。
- 验证：本机 Codex 会话曾出现 `git 不是可识别的命令`。
- 遗留：是否在其他终端可用取决于该终端的 PATH。

## JDK / Gradle

### 构建和模拟器同时运行会压垮宿主

- 触发：8 GB Windows 宿主运行 Android 模拟器；新建 API 31 AVD 在 Gradle 结束后
  启动也可能触发整机重启。
- 根因：Emulator 37.3.10 在该硬件组合上存在超出普通内存压力的稳定性问题；
  API 37.2 和 API 31 都出现过宿主突然掉电式重启。
- 处理：构建与设备测试必须串行。Event 6008 后不要自动重试；只有用户明确要求时，
  才优先重试已知可启动的旧 AVD，不新建 AVD，重复异常立即停止。
- 验证：2026-12-04 两次异常重启发生在 API 37.2；2026-12-05 在 Module 构建完成后、
  Gradle 已结束的情况下，新建 API 31 AVD 又导致宿主在 0:22:23 意外关机，0:28:25 重启。
  用户明确要求后，旧 `shizako33` AVD 可启动并完成 `bindUserService` 验证。
- 遗留：这是硬件/上游模拟器共同限制。

### Gradle 必须使用准备的构建环境

- 触发：使用系统 Java、默认 Gradle home 或 `gradlew.bat`。
- 根因：项目需要 JDK 21、Gradle 9.3.1（由 wrapper 指定）和已缓存的依赖；默认环境
  可能拉取错误版本。
- 处理：使用 `tools/agent/Invoke-AgentGate.ps1`。脚本优先沿用环境变量
  `JAVA_HOME`、`GRADLE_USER_HOME`、`ANDROID_SDK_ROOT`（其次 `ANDROID_HOME`），仅在
  环境变量未设置或路径不存在时回退到 `E:\build-env\sdk\jdk\jdk-21.0.2`、
  `E:\build-env\gradle-home`、`E:\build-env\sdk`。
- 验证：Fast 档位已实际跑通；2026-12-27 `-Profile Full` 与
  `:manager:assembleRelease -Pfdroid -Pkotlin.incremental=false` 均通过。
- 遗留：① `-Pfdroid` 会按设计关闭阿里云 Maven 镜像，若 Google / Maven Central 元数据未缓存
  且直连超时，只对当次构建进程设置 `JAVA_TOOL_OPTIONS=-Dhttp.proxyHost=127.0.0.1
  -Dhttp.proxyPort=7890 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=7890` 后重跑即可，
  不要改全局代理。② 通过外层 `powershell -File ... -Tasks a,b` 传 `-Tasks` 数组会被
  PowerShell 5.1 拼成单个带逗号的任务名；改用 `-Command "& '...ps1' -Tasks @('a','b')"`
  或当前会话直接数组调用。③ Gradle 9 已移除 `Project.exec`，构建脚本里执行外部命令
  用 `project.services.get(org.gradle.process.ExecOperations).exec {}`（写 `project.exec`
  会报 `Could not find method exec() ... on project`）。

### PowerShell 5 会把 javac 提示误判为构建异常

- 触发：Full 构建重新编译 server release Java 时，`javac` 向 stderr 输出
  deprecated API 提示。
- 根因：Windows PowerShell 5 在 `ErrorActionPreference=Stop` 下把原生命令 stderr
  包装成 `NativeCommandError`，即使 Gradle 尚未失败也会终止输出管道。
 - 处理：`Invoke-AgentGate.ps1` 通过隐藏的 .NET 子进程运行 Gradle，异步消费 stdout 和
   stderr，再只按真实进程退出码判定。脚本本身必须保持 ASCII，否则 Windows PowerShell
   5.1 在无 BOM 脚本中遇到中文注释时可能解析失败。
 - 验证：2026-12-05 的 `Full` 完整通过并正常完成 release/R8，
   `BUILD SUCCESSFUL in 4m 14s`。

### AIDL 在中文用户名路径下会触发 UTF-8 编译错误

- 触发：修改任何 `.aidl` 后编译。
- 根因：`aidl.exe` 把包含中文临时目录的命令行按系统 ANSI/GBK 写入生成文件注释，
  javac 随后按 UTF-8 读取并报不可映射字符。
- 处理：保留 `api/aidl/build.gradle` 中清理 `* Using:` 头注释的 `JavaCompile.doFirst`。
- 验证：该修复位于构建脚本中，当前 AIDL 可正常编译。
- 遗留：不要用临时改 `TEMP` 的方式替代，Gradle daemon 复用时会失效。

### AGP 9.1 生成的 prefab 批处理为 LF 换行导致 Windows CMake 失败

- 触发：Windows 本机使用 AGP 9.1.1 / Gradle 9.3.1 重新配置 CMake（如
  `:rish:configureCMakeRelWithDebInfo[arm64-v8a]`）时报 `[CXX1429]`，prefab 输出里出现
  `'-enable-native-access' 不是内部或外部命令`、`'om.google.prefab.cli.AppKt' 不是...`
  （`--` 少一个 `-`、`com` 少首字母 `c`）以及 `指定的路径不可用`。
- 根因：AGP 9.1.1 生成的 `prefab_command.bat` 是纯 LF 换行（CR=0），Windows `cmd.exe`
  对纯 LF 批处理的 `^` 续行解析会吞掉下一行首字符。Debug 之所以可能“正常”，是因为
  `build/intermediates/cxx/Debug` 下残留了旧 Gradle 8.14 的 CRLF 批处理被直接复用；
  clean 或首次配置新变体就会暴露。AGP 9.1 还会给 prefab java 命令加入
  `--enable-native-access ALL-UNNAMED`。
- 处理：把报错的 `build/intermediates/cxx/**/logs/*/prefab_command.bat` 内容从 LF
  转为 CRLF（只改构建产物，不改仓库源码）后重跑同一 Gradle 任务即可复用通过；不要先
  删除 `.cxx` 再跑（会重新生成 LF 文件）。长期方案是升级修复该换行问题的 AGP 版本或
  回退 AGP。Linux CI / F-Droid 构建不受此 Windows cmd 问题影响。
  注意 `:rish` 的工程目录是 `api/rish`，其批处理在 `api/rish/build/intermediates/cxx/...`
  而不只在 `manager/build`；部分旧文件是混合换行（CRLF 与裸 LF 并存），转换时先把
  `\r\n` 统一成 `\n` 再统一成 `\r\n`，避免二次叠加成 `\r\r\n`。
- 验证：2026-12-27 对失败的 RelWithDebInfo `prefab_command.bat` 仅做 LF→CRLF 转换后
  单独执行，退出码为 0 并成功生成 staged prefab 文件；同日统一规范化 `manager/build`
  与 `api/rish/build` 下全部 `prefab_command.bat` 后，`Full` 与 `-Pfdroid` release 构建
  均完整通过。
- 遗留：本机当前 AGP 9.1.1 未改，因此本机 release 构建在转换前会卡在该任务。

### dl.google.com DNS 被墙时 Gradle 构建失败（2026-12-31）

- 触发：依赖升级（如 miuix 0.9.5-rc08）后首次构建，`Could not GET 'https://dl.google.com/...'`、
  `Repository Google is disabled due to earlier error`、`不知道这样的主机`。
- 根因：本机 DNS 解析不了 dl.google.com；Maven Central 直连可用，但 google() 仓库
  连接错误会拖垮整个依赖解析。`GRADLE_OPTS` 里的 `-Dhttps.proxyHost` 不会传进构建
  daemon，加了也不生效。
- 处理：在 `E:/build-env/gradle-home/gradle.properties`（用户级，不进仓库）写
  `systemProp.https.proxyHost=127.0.0.1`、`systemProp.https.proxyPort=7890`（http 同理，
  nonProxyHosts=localhost|127.0.0.1），走本机代理后 dl.google.com 可达（404 会被正常
  跳过），构件从 Maven Central 拉取。该文件已落盘，后续构建无需再配。
- 验证：2026-12-31 加配置后 Module 档完整通过（含 miuix 0.9.5-rc08 首次下载）。

### prefab 中文临时路径复现同类乱码，ASCII TEMP 可规避（2026-12-31）

- 触发：`:rish:configureCMakeDebug[arm64-v8a]` 报 `[CXX1429]`，症状与上面 LF 条目相同
  （`'-enable-native-access' 不是内部或外部命令`、`om.google.prefab...`）。
- 本轮实测：不转 CRLF，改为把 `TMP/TEMP` 指到纯 ASCII 目录
  （`export TMP=E:\\build-env\\tmp TEMP=E:\\build-env\\tmp`，目录先建好）后重跑同一
  任务即通过——`java.io.tmpdir` 里的 `agp-prefab-staging*` 路径不再含中文用户名，bat
  内路径可正确解析。与 LF 转换两种修复可叠加；若 ASCII TEMP 无效再按 LF 条目处理。
- 验证：2026-12-31 Module 档在 ASCII TEMP + 代理下全量通过（rish/manager 四 ABI
  CMake 全部成功）。

## ADB

### adb 调用可能挂住工具进程

- 触发：adb server 继承标准输入输出，或命令结束后未关闭 server。
- 根因：继承了交互管道，调用方无法判断命令已经结束。
- 处理：重定向 stdin/stdout/stderr；命令结束关闭 adb server；脚本中避免长连接等待。
- 验证：旧流程曾导致工具调用长时间无返回；2026-12-27 PowerShell `& adb wait-for-device`
  同样因继承句柄超过 240s 不返回。可靠写法是 `ProcessStartInfo` 设
  `RedirectStandardInput=$true` 并在 `Start()` 后立即 `StandardInput.Close()`，用
  `ReadToEndAsync()` 读两路输出、带毫秒超时的 `WaitForExit(ms)`，超时 `Kill($true)`。
- 遗留：无。

### `pkill -f` 可能把 adb 自己杀掉

- 触发：`adb shell pkill -f <关键字>`，而本机 adb 命令行也包含该关键字。
- 根因：进程匹配同时命中 adb 自身。
- 处理：使用明确 pid、`killall <进程名>`，或先 dump 进程列表再按 pid 终止。
- 验证：本机发生过误杀。
- 遗留：无。

### `run-as ... cat > file` 可能写出空文件

- 触发：通过管道向 `run-as` 的标准输入写 shared prefs 或测试文件。
- 根因：API 24 模拟器和 adb/run-as 管道对 EOF、权限和重定向处理不稳定。
- 处理：优先 `adb root` 后直接写；不行则先写临时文件再 `cp`，最后修正属主和 SELinux label。
- 验证：API 24 测试中曾出现 0 字节文件。
- 遗留：不同镜像行为可能不同。
- 补充：Shizako 的 `ShizukuSettings.getPreferences()` 使用
  `createDeviceProtectedStorageContext()`，偏好实际在 DE 存储
  `/data/user_de/0/com.churan.shizako/shared_prefs/settings.xml`；查
  `/data/data/com.churan.shizako/shared_prefs/` 为空并不代表配置未落盘。改该文件须在
  `am force-stop` 后操作，并 `chown` 回原属主、`chmod 660` 和 `restorecon`。

### `adb unroot` 后会带走已启动的特权子进程

- 触发：adb root 下启动 Shizako server，然后切回普通 adb。
- 根因：adbd 重启会终止其 shell 子进程。
- 处理：每次 `adb unroot` 后重启 server，再继续设备测试。
- 验证：不重启时会出现大量假 `NO_SERVICE`。
- 遗留：无。

### API 37 真 App 域读不到 `/proc/net/tcp6`，不能用 `run-as` 代替

- 触发：在 API 37.2 AVD 验证无线调试端口发现，用 `run-as com.churan.shizako cat /proc/net/tcp6`
  能看到端口，但真实 App 进程（`u:r:untrusted_app_34:...`）读同一文件被 SELinux 拒绝；
  `LocalAdbPortScanner` 日志会显示 `/proc/net/tcp{,6} is not readable`。
- 根因：`run-as` 进入的是 `runas_app` 域，权限比实际 App 的 `untrusted_app_34` 宽；另外
  `run-as ... app_process` / `dalvikvm` 在本机 AVD 上直接 `Aborted`，不能拿来做 App 基准。
- 处理：验证依赖对应能力的兜底时，以真实 App 的 logcat / UI 证据为准；不要因为 run-as 可读
  就假设 App 能读。API 37 的 App 域可能必须走不依赖 `/proc/net` 的端口发现路径。
- 验证：本机 `su 0 runcon ... cat` 也因 exec 权限无法模拟；只有真实 App 的日志能确认。
- 遗留：不同 ROM 的 SELinux 策略可能不同，仍需真机复核。

### 模拟无线调试发现失败/经典端口兜底

- 触发：在 API 37 AVD 验证 mDNS 失败的兜底，但模拟器默认 mDNS 正常、5555 也可连。
- 处理：用 `su 0 iptables` / `ip6tables` 临时插入 `OUTPUT -p udp --dport 5353 -j DROP`
  阻断 mDNS、`OUTPUT -p tcp --dport 5555 -j REJECT` 阻断经典回退；测完删除规则。先把
  `settings.xml` 的 `last_adb_port` 改成 -1，避免旧端口让“已知端口”路径先命中。
- 验证：日志应先出现 `mDNS discovery ... timed out`，再出现 `LocalAdbPortScanner` 的候选探测/
  bind 扫描并启动成功。本机 API 37 实测 32 线程 bind 扫描可在约 1.7 秒命中随机端口；
  128 线程 TCP connect 扫描 3 秒只到 1783 个端口，不适合做兜底。
- 遗留：AVD 的 `dumpsys adb tls_port` 在 system_server 重启后可能显示 0，但端口仍监听；
  以重启无线调试后的实际状态为准。

## 模拟器

### 无头 AVD 验证双授权切换

- 前置：构建结束、Gradle 退出后优先复用已验证旧 AVD，核对 `sys.boot_completed`、
  `ro.build.version.sdk` 和真实用户状态。
- Device Owner：用 `dpm set-device-owner` 设置完整组件名，再用
  `dumpsys device_policy` 确认。
- 启动 server：从 `pm path` 推出同目录 `lib/x86_64/libshizuku.so`，执行
  `<so> --apk=<base.apk>`，用 `ps -A` 确认 `shizako_server`。
- 客户端流程：Hail 依次选择 `Shizuku - Hide` 和 `Dhizuku - Hide`；每次
  `input tap` 前先 dump UI，并确认 `DhizukuPermissionActivity`。
- 证据：保存 UI XML/PNG、logcat、`shared_prefs/dhizuku.xml` 和 Device Policy dump，
  结束执行 `adb emu kill`。
- 限制：stock AVD 无法复现 ROM 拒绝可选运行时授权的异常分支；Hail 在 Shizuku
  server 可用时可能回退到 Shizuku 后端，双授权重放需结合日志判断实际通道。

### Google APIs AVD 启动初期可能拒绝设置 Device Owner

- 触发：新建 AVD 首次启动后立即执行 `dpm set-device-owner`。
- 现象：`dumpsys account` 显示 `Accounts: 0`，系统仍报
  “already some accounts on the device”。
- 根因：Android 16 的 DPM 在账户兼容性缓存 `mHasIncompatibleAccounts` 尚未加载时
  按最保守结果处理，会把状态暂时视为“有账户”。
- 处理：等账户服务完成初始化后重试 `dpm set-device-owner`；也可先完成安装、
  首次启动和必要的系统界面交互。不要为绕过检查删除账户数据库。
- 验证：同一 Android 36 `google_apis` AVD 在缓存就绪后成功设置 Dhizuku
  Device Owner；API 31 `default` AVD 也可正常设置。
- 遗留：不同镜像完成初始化的耗时不同，不能把 `boot_completed=1` 当成账户缓存已就绪。

### API 24 工具集和现代镜像不同

- 触发：在 Android 7 镜像执行 `awk`、复杂管道或现代 toybox 命令。
- 根因：旧系统 toybox 命令子集不同。
- 处理：优先 `sed`、`cut`；测试脚本对 API 24 单独分支。
- 验证：API 24 曾没有 `awk`。
- 遗留：厂商 ROM 可能又有额外差异。

### 本机 AVD 名称和实际 API 可能不一致

- 触发：按 AVD 名称推断系统版本。
- 根因：多个 `shizako33/34/35/36` AVD 实际指向同一个 Android 31 镜像。
- 处理：运行后以 `getprop ro.build.version.sdk` 和 `getprop ro.build.version.sdk_full` 为准；
  API 37 起的 AVD 还应检查 `getconf PAGE_SIZE`。
- 验证：本机曾因此无法执行 API 34+ 验证。
- 遗留：新 AVD 应显式设置 `ANDROID_AVD_HOME=E:\build-env\android-avd`，避免创建到 C 盘用户目录。

### ShizakoNoGoogleAPI36 启动 offline 与残留 userdata APEX 卡死

- 触发：直接 `emulator -avd ShizakoNoGoogleAPI36`（或封装 `avd_start`，不带 `-gpu`）
  或运行 `Start-ShizakoAVD.ps1` 后，`adb devices` 长时间停留在 `offline`，qemu 进程
  活着且 5554/5555 已监听，宿主内存充足。
- 根因：① 该 AVD 的 `config.ini` 写有 `hw.gpu.enabled = no`，不带 `-gpu` 参数裸起时
  图形/adbd 初始化容易异常；② 持久 `userdata-qemu.img` 中残留的 APEX 解压状态损坏，
  `-show-kernel` 日志停在 `...decompressed.apex: No such file or directory`，guest
  内核在 apexd 阶段缓慢空转，adbd 一直不上线。
- 处理：先设 `ANDROID_AVD_HOME=E:\build-env\android-avd`，用
  `E:\build-env\android-avd\Start-ShizakoAVD.ps1 -AvdName ShizakoNoGoogleAPI36 -MemoryMb 4096 -Headless`
  启动（带 `-gpu swiftshader_indirect` 等无头参数）；若超过 2–3 分钟仍 `offline`，彻底
  关闭该实例后加 `-no-snapshot -wipe-data -no-boot-anim` 做一次冷启动（测试 AVD 的
  userdata 可丢弃，不动 system 镜像）。不要在用 `adb root` 后调用 `reboot`，重启后
  adbd 会降回 shell 用户，需要重新 `adb root`。
- 验证：2026-12-27 加 `-wipe-data -no-snapshot` 后 91 秒 `sys.boot_completed=1`（API 36，
  1080×2400，density 420），安装 debug APK 后 UI dump、screencap 和点击均正常。
- 补充验证（同日 release 回归）：绕过脚本直接 `Start-Process emulator.exe` 加
  `-WindowStyle Minimized -no-snapshot-save -no-boot-anim` 启动后持续 `offline`（进程
  环境 `ANDROID_AVD_HOME=E:\AndroidVM` 与用户持久值 `E:\build-env\android-avd` 不同）；
  显式用 `E:\build-env\android-avd\Start-ShizakoAVD.ps1 -AvdName ShizakoNoGoogleAPI36
  -MemoryMb 4096 -Headless` 启动后正常 ready，正式 release/R8 包可完成安装与全流程 UI 测试。
- 遗留：再次持久写入的 userdata 若又异常关机可能复发，测试结束用 `adb emu kill` 正常关机。

### 单个 AVD 的包管理器可能损坏

- 触发：APK 在 API 31 AVD 安装成功，`dumpsys package` 能列出 Activity，但同包所有
  Activity 启动都返回 `Error type 3`。
- 排除：卸载重装、重启 AVD、直接使用完整组件名均不能修复；不是 App 崩溃或清单缺失。
- 处理：关闭该 AVD，改用另一个真实 API 相同的已知可启动 AVD。2026-12-05
  `shizako31` 出现该问题，`shizako33` 虽实为 API 31，但安装与启动正常。
- 遗留：先核对实际 API 和包启动结果，再判断是否继续测试。

### sdkmanager 拉取新镜像可能卡死或拖垮宿主

- 触发：在已运行模拟器和 Gradle 的环境中下载大镜像。
- 处理：先关模拟器和 Gradle；用腾讯 AndroidSDK 镜像并按 XML SHA-1 校验；
  镜像相对 URL 失败时可启动本地静态 HTTP 镜像。
- SDK Manager 即使已连上本地代理，也可能建立 TLS 连接后长期生成 0 字节临时文件。
  此时不要重复等它：从对应 `sys-img*.xml` 读取 `complete/location`、`size`、`checksum`，
  用 `curl -x <proxy> -C -` 下载到 `.temp/PackageOperationNN/<archive>`，校验后重新运行
  SDK Manager，它会复用完整归档并完成安装。`src/android-36` 的 Google APIs x86_64
  归档可用这种方式稳定安装。
- 验证：本机尝试获取 API 34+ 镜像时曾卡住并导致宿主崩溃。
- 遗留：镜像压缩包通常 1.5–2.5 GB，下载期间应保持模拟器关闭。

### API 37.2 的 16 KB 页镜像可能触发 SurfaceFlinger 崩溃

- 触发：启动 `system-images;android-37.2;google_apis_ps16k;x86_64`。
- 根因：当前 emulator 的 gfxstream 广播 `ReadColorBufferDMA`，但镜像的
  `mapper.ranchu` 会因颜色缓冲读回断言 `hasReadColorBufferDma` 失败。
- 同一镜像还可能让 `android.hardware.uwb-service` 因缺少 `/dev/uwb0` 反复 SIGABRT，
  表现为 `package` Binder 间歇消失、安装报 `Can't find service: package`。这不是 APK
  或 manifest 错误；先等待 `service check package` 稳定，仍反复消失时改用已验证旧 AVD。
- 处理：使用 `-gpu swiftshader_indirect -feature -Vulkan -screen multi-touch`，
  并在系统启动后执行 `pm disable-user --user 0 com.android.systemui`；E 盘 AVD
  `ShizakoAPI37` 的启动入口是 `E:\build-env\android-avd\Launch-ShizakoAPI37.cmd`。
- 验证：关闭 SystemUI 并禁用 Vulkan 后，AVD 能进入 `RUNNING_UNLOCKED`，报告
  `sdk_full=37.2`、`PAGE_SIZE=16384`，debug APK 可安装并启动。
- 遗留：任务快照仍可能触发同一上游断言；镜像或 emulator 更新后需要重新验证。

### Android 16 默认隐藏 launchedFromUid，必须单独做 API 36 回归

- 触发：API 31 上 `Activity.getLaunchedFromUid()` 能返回调用方 UID；同样代码在 API 36、
  targetSdk 36 上，第三方 `startActivity`、`am start`，甚至带 `FLAG_ACTIVITY_NEW_TASK`
  的 `startActivityForResult` 都返回 `-1`（或拿不到 `getCallingPackage()`），
  依赖它鉴权的入口会把合法调用当作未知启动方拒绝。
- 根因：Android 16 的 `ACCESS_SHARED_IDENTITY` 兼容变更默认隐藏身份。调用方只有通过
  `ActivityOptions.setShareIdentityEnabled(true)` 显式共享，或与目标同 UID/平台签名，
  才能读到 `launchedFromUid`/`launchedFromPackage`。`getCallingPackage()` 也不是
  跨新任务启动时的可靠兜底。
- 处理：调用方鉴权按 `SDK_INT >= 36` 分流：有系统身份时严格比对；API 36 上身份不可得时，
  只能在“仅弹窗确认、不静默回传既有授权”的兼容路径与拒绝旧客户端之间取舍；不要用
  `extra uid` 当作已验证身份。测试必须同时在 API 31 与 API 36 覆盖合法、伪造、已授权分支。
- 验证：2026-12-19 在 API 36 release 上发现 `DhizukuPermissionActivity` 把合法客户端拒绝为
  `unknown launcher uid`；按上述分流后恢复旧客户端弹窗流程；另在 API 31 确认
  `launchedFromUid` 可见时仍严格拒绝 uid 不匹配。`dumpsys activity broadcasts` 可查到
  `TaskerReceiver` 的权限拒绝记录。
- 遗留：同类依赖 `launchedFromUid` 的 `InstallCaller` 仍需后续按同一规则处理；旧版
  Dhizuku 客户端在 Android 16 无法仅靠平台恢复强身份验证，需客户端升级共享身份或
  用户显式确认。

### 官方 Google APIs AVD 不能直接验证 App 的 root 启动

- 触发：在 stock Google APIs 模拟器选择 ROOT 启动，期望 libsu 通过 `su` 获得 root。
- 根因：镜像内的 `/system/xbin/su` 面向 adb shell，只接受 `su 0 ...`；
  App 进程受 `no_new_privs` 和 SELinux 限制，替换或 bind mount wrapper 后仍会被
  libsu 判定为非 root，最终回退到普通 `sh`。
- 处理：stock AVD 只验证锁屏前进程不崩溃、启动模式与分支日志；root server 必须使用
  已 root 的 AVD 或真机。不要为了测试 root 放宽 App 权限或伪装系统身份。
- 验证：BootReceiver 日志可确认 `mode=ROOT`、`binder=false`，随后
  `startRoot shell ... root=false`。
- 遗留：需要提供真正的 rooted AVD 才能闭环 root 开机自启。

### 无界面读取 Shizuku Binder 需要安装探针 APK，不能裸用 app_process

- 触发：在 adb shell 用 app_process 调 `ActivityThread.systemMain()` 后通过
  ContentResolver 读管理器 Provider 取 Binder，报
  `Given calling package android does not match caller's uid`；修好 package 与
  AttributionSource 后又报 `Unable to find app for caller ... IApplicationThread ...
  when getting content provider`。
- 根因：手工启动的 ActivityThread 未向 ActivityManager 注册应用线程，不能走正常
  Provider 获取流程；不是 `INTERACT_ACROSS_USERS_FULL` 授权问题。
- 处理：在 `build/` 下建一次性探针 APK（依赖 `:api`/`:provider`，保留
  `rikka.shizuku.ShizukuProvider` 和普通 Activity），安装并重启 `shizako_server`
  后由服务端正常推送 Binder；探针结果写 logcat。需要存储代理时先在管理器 UI 给
  探针包打开普通授权和“存储代理”开关。`getStorageProxy` 在 AIDL 声明为 `=107`，
  实际 Binder 事务码是 `FIRST_CALL_TRANSACTION + 107`，应调用生成的
  `IShizukuService.Stub` 接口而非手写 107。
- 验证：2026-12-19 API 31 `shizako33` 上用探针取得 Binder，完成未授权
  `getApplications`、StorageProxy 删除/恢复与 `DhizukuPermissionActivity` 伪造 UID 测试。
- 遗留：`build/` 临时探针默认不进仓库；构建临时模块时要临时提供 settings include，
  并在构建前关闭模拟器，构建完成后恢复设置。

### API 37.2 镜像无法截屏/录屏，UI 验证只能用 API 36（2026-12-31）

- 触发：在 `ShizakoNoGoogleAPI37`（API 37.2 x86_64）上做 UI 验证。
- 根因：guest 侧 `screencap` 直接 abort（`Assertion failed: !rcEnc->featureInfo()
  ->hasReadColorBufferDma`），`-gpu auto`/`swiftshader_indirect`、`-feature
  -ReadColorBufferDma` 均无效；`screenrecord` 也报 `Encoder failed (err=-38)`。
  模拟器 37.3.10 与该镜像组合的 goldfish/DMA 特性不匹配。
- 处理：UI 验证用 API 36 AVD（`ShizakoNoGoogleAPI36`，Android 16，满足 Android 13+
  主路径与 E1 需求）；API 37.2 只能跑构建/单测级验证。
- 验证：2026-12-31 API 36 上 screencap 正常，完成全部截图验证。

### shell 用户不能 kill 应用进程（2026-12-31）

- 触发：C1 类场景需要强杀管理器进程。
- 根因：API 36 AOSP 镜像上 `adb shell kill <app_pid>` 返回 `Operation not permitted`。
- 处理：用 `am force-stop <pkg>` 等效强杀；server 进程（`shizako_server`，shell uid）
  可直接 kill，重启由应用 watchdog/广播自动拉起。
- 验证：2026-12-31 force-stop 后重新发起授权流程，回调正常。

### 设备所有者转移给非 testOnly 应用后无法收回（2026-12-31）

- 触发：D5/D6 验证把 DO 转给 com.example.dotarget 后想切回 Shizako 继续测 Dhizuku。
- 根因：接收端非 testOnly 时 `dpm remove-active-admin` 报 non-test admin、卸载报
  `DELETE_FAILED_DEVICE_POLICY_MANAGER`、设置 UI 停用也被拒；重装 testOnly 版也救不回。
- 处理：DO 转移测试放最后做，或者接受 wipe-data 重置（`emulator -wipe-data`，注意
  之后要走一遍应用引导向导，免责声明必须滚到底才能勾选）。测试接收端 APK 在
  `E:/build-env/dotarget/`（未提交仓库）。

### API 37 AVD 上启动 MT 管理器会反复触发 system_server 重启（2027-01-02）

- 触发：`ShizakoNoGoogleAPI37` 上安装 MT 管理器 2.26.14 并 `am start`，随后
  `dumpsys window` 报 `Can't find service: window`，system_server 换新 pid，
  Shizako 的 boot 广播重新走一遍；同机启动官方 demo 无此现象。
- 影响：API 37 上 MT 的完整 UI 流程不可稳定复现；API 36 AVD 同一 APK 稳定。
- 处理：MT 相关验证固定在 API 36 AVD 做（API 36 同样走 ≥34 的 BAL 路径）；
  API 37 只用于「装完包后看进程/日志」级别的验证。

### 手工组装最小可安装测试 APK（2027-01-02）

- 场景：验证「某应用声明了某权限」的候选识别，不想为一个测试拉 Gradle 模块。
- 方法：`aapt2 link --manifest ... -I <android.jar> --min-sdk-version 24
  --target-sdk-version 34 -o base.apk` → 用 `javac`（可写空类）/ `d8 --output .`
  生成 `classes.dex` 用 zip 写进 base.apk → `zipalign` → `apksigner.bat sign
  --ks ~/.android/debug.keystore --ks-pass pass:android`。Android 15+ 会拒绝无 dex
  的 APK（`INSTALL_FAILED_INVALID_APK ... code is missing`），必须带一个空 dex。
- 注意：`android.jar` 在 `E:/build-env/sdk/platforms/android-37.2/android.jar`，
  不在 build-tools 目录。

## 手机 / 测试数据

### 真机 SAF 行为不能由模拟器完全替代

- 触发：验证持久化目录授权、DocumentsUI、权限回收和文件管理器差异。
- 根因：模拟器 DocumentsUI 与真机厂商文件管理器不同；persisted URI grant 也不易从 shell 撤销。
- 处理：模拟器做主流程，真机单独验证 SAF 权限失效和目录选择。
- 验证：SAF 授权被回收仅有代码路径验证，缺真机复现。
- 遗留：需要真机测试。

### 某些验证依赖外部设备或工具

- 触发：验证真实 Tasker、微信/QQ 分享、真实 bundletool APKS、真机 OBB/FUSE。
- 根因：本机没有对应设备、应用或工具，且模拟文件不能证明真实集成行为。
- 处理：在报告中明确标为未验证，不能用自造文件结果替代真机结论。
- 验证：现有记录使用 `am start`、手造 APKS 等替代方式。
- 遗留：仍缺真实环境验证。

## 使用规则

开工时先看当前任务是否涉及本文件中的工具或设备。无关时不要整篇阅读。
问题解决后如果方法已失效，应修正或删除条目，而不是继续堆叠历史。
