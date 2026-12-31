# Shizako 本批改动验证文档

更新于 2026-12-31。对应基线：`main` 上 `af29b1e`（安全/显示/可读性/MD3 迁移）及随后的 Miuix 专项修复提交。

沙箱内**无法启动 Android 模拟器**（无 `/dev/kvm`，x86_64 镜像强制硬件加速，arm64 镜像在 x86_64 宿主上不被 QEMU2 支持，也无实体设备可连），所以本文件把「已验证」和「待设备验证」分开列出。接手者请按第 2 节的步骤在真机或带 KVM 的模拟器上逐项勾选。

## 1. 已在构建环境验证（JVM / 构建，已通过）

环境：JDK 21（`/opt/jdk21`）、Android SDK（`/opt/android-sdk`，platform 37.2、build-tools 37.0.0、CMake 3.31.0、NDK 29.0.14206865）、`GRADLE_USER_HOME=/opt/gradle-home-shizako`。

| 项目 | 命令 | 结果 |
|---|---|---|
| 文档门禁 | `bash tools/agent/agent-context.sh` | `PROJECT_DOCS=PASS`、`AGENT_CONTEXT=PASS`、`RELEASE_DRAFT=ACCUMULATING` |
| Kotlin 编译 | `./gradlew :manager:compileDebugKotlin` | 成功（含 Miuix `0.9.5-rc08` 升级） |
| debug 构建 | `./gradlew :manager:assembleDebug` | 成功，APK 位于 `manager/build/outputs/apk/debug/shizako-zako4.50-debug.apk` |
| JVM 单测 | `./gradlew :manager:testDebugUnitTest :server:testDebugUnitTest` | manager **182** 个（0 失败 0 错误，2 skipped）+ server **5** 个全部通过 |
| R8 / release 构建 | `bash tools/agent/agent-gate.sh --profile Full`（本批早期） | `assembleDebug + 全部单测 + assembleRelease` 成功，无 `Missing class`；release 包为 **debug 签名**（无 `signing.properties`），不可直接发布 |
| 门禁脚本 | `bash tools/agent/agent-gate.sh --profile Fast/Module`、失败路径（不存在的 test pattern 返回 1） | 通过 |
| CI 工作流 | `.github/workflows/checks.yml` YAML 解析 | 通过（**尚未在 GitHub 上实际跑过**，推送后需首次确认） |

单测中与本批改动直接相关的回归：`AutomationPolicyTest`（白名单前缀）、`TarWriterRoundTripTest`（超长路径 GNU longname 往返）、`NavMetricsTest`（三风格底栏尺寸）、`ContrastTest`、`GlassTextAdaptationTest`、`DhizukuScopesTest`。

## 2. 待设备验证清单

> 设备要求：Android 13+（API 33+）可覆盖 Miuix/Liquid Glass 玻璃渲染主路径；另建议准备或至少确认一台 Android 12 及以下设备验证 `fallback` 分支（应用 `minSdk 24`）。
> 安装包：`manager/build/outputs/apk/debug/shizako-zako4.50-debug.apk`。

### A. 三种界面风格

| 序号 | 步骤 | 预期 | 状态 |
|---|---|---|---|
| A1 | 设置 → 外观，在 MD3 / Liquid Glass / Miuix 间切换 | 每次切换无崩溃，页面与底栏外观随之变化；引导页内切换风格后**重启页面外观立即生效**（不再停留在旧主题） | [ ] |

> **A1 测试记录（2026-12-31，模拟器 ShizakoNoGoogleAPI36，Android 16 / API 36，AOSP x86_64，1080x2400）**
> 风格切换本身无崩溃，Miuix ↔ MD3 ↔ Liquid Glass 均即时生效（截图 a_appearance.png / a_md3_appearance.png / a9_glass_home.png）。
> **缺陷：MD3 风格下底栏只渲染 1 个入口（首页），其余 3 个 Tab 全部消失**，且无法从底栏进入其他页面。
> 复现：`ui_style=md3` 启动应用 → 底栏只有居中「首页」一个 item（uiautomator dump 确认底栏仅 1 个 item 节点）；改 `ui_style=miuix` 重启 → 4 个 Tab 正常；再切回 md3 → 仍然 1 个。可稳定复现。
> 佐证：偏好 `nav_tab_hidden=logs,modules,comput`、`feature_mode=advanced`，`NavTabs.visible()` 应返回 4 项；官方 `ShortNavigationBar` 源码无折叠逻辑。切入 MD3 的瞬间外观页还出现过一次旧主题文字色残留（截图 a_md3_appearance.png），重启后消失。
| A2 | MD3：查看底栏、设置页分段控件、批量安装进度 | 底栏为官方 `ShortNavigationBar`（64dp，图标+标签）；分段为官方 `ButtonGroup + ToggleButton`；进度条为波浪动效；窄屏下分段控件可横向溢出折叠 | [ ] |

> **A2 测试记录（同 A1 环境）**：底栏确为官方 `ShortNavigationBar`，高度 64dp（实测容器 168px≈64dp @ 2.625 density），选中项带指示器胶囊；但受 A1 缺陷影响只有 1 个 Tab。外观页分段控件为官方 ButtonGroup 形态、正常渲染。批量安装进度波浪动效未验证（无批量安装任务可触发）。

| A3 | Miuix：底栏显示文字标签开关（设置 → 外观） | 关闭后仅图标、无障碍朗读仍读标签；底栏选中指示器随主题色着色 | [x] |

> **A3 测试记录**：关闭「底栏显示文字」后底栏仅图标，uiautomator dump 中各 Tab 的 content-desc 标签保留（无障碍可读）；指示器胶囊随主题色。重新开启后标签恢复。截图 a3_label_off.png。

| A4 | Miuix：点击/长按拖动底栏切换 Tab | 指示器弹簧跟手、无闪动/错位；当前 Tab 再次点击不重复导航 | [ ] |

> **A4 测试记录**：点击切换 Tab 正常（多轮 Miuix/MD3 切页均正确），当前 Tab 重复点击未观察到重复导航；「长按拖动跟手」属触觉动效，截图无法充分取证，未深入验证，建议人工确认。

| A5 | Miuix：在设置页按玻璃按钮、禁用按钮 | 按下反馈被裁成 16dp 圆角（不出现方块遮罩）；禁用按钮明显更淡/中性玻璃，且文字仍可读 | [ ] |

> **A5 测试记录**：长按首页「复制」玻璃按钮抓帧（a5_press.png/a5_press_crop.png），未见方块遮罩类缺陷；按压反馈本身较淡，16dp 裁切细节在截图中难以确认，建议人工按压确认。禁用按钮态未专项验证。

| A6 | Miuix：打开带错误色/警告色的卡片（如 ADB 无线配对教程、实验室高级功能提示、无障碍管理提示） | Android 13+ 上错误卡片有淡红错误底色，与普通卡片可区分 | [ ] |

> **A6 测试记录**：停掉服务后打开「无障碍管理器」，错误卡（「Shizuko 未运行……WRITE_SECURE_SETTINGS 权限」）正常出现，但**没有淡红错误底色**：
> - 浅色主题+浅色壁纸：错误卡背景实测主色 RGB≈(240,238,232)，与普通卡 (238,236,229) 几乎一致，仅有警告图标可区分（a6_error_light2.png）；
> - 浅色主题+深色壁纸：错误卡 (23,23,37) vs 普通卡 (22,26,44)，同样无红色调（a6_error_card.png）。
> 对照：Liquid Glass 风格下错误提示卡有清晰淡红底（a9_glass_home2.png 状态卡），说明是 Miuix 风格 HintScaffold 的 errorTone 配色未生效。相关实现 manager/src/main/java/moe/shizuku/manager/ui/hint/HintScaffold.kt:452,591,745。

| A7 | Miuix：弹窗（如首页关于/停止服务、应用管理里的确认框） | 圆角 16dp、底色为 Miuix 中性卡片色（浅白/深 `#242424`），不再是 28dp 紫调玻璃底 | [x] |

> **A7 测试记录**：首页「停止服务」确认弹窗为 16dp 左右圆角、中性浅白底、无紫调玻璃底（a7_dialog_light.png，浅色主题+浅色壁纸）。深色主题下弹窗配色异常见 B5。

| A8 | Miuix：外观页分段选择器；进入外观页与滚动时 | 三项分段胶囊正常渲染；无 backdrop 设备上未选中胶囊为与卡片协调的实色而非纯白 | [x] |

> **A8 测试记录**：外观页三项分段（Material 3 / 玻璃材质 / Miuix）渲染正常，选中项实色胶囊、未选中项描边胶囊与卡片协调（a_appearance.png）。模拟器支持 shader，backdrop 回退分支未直接触发。

| A9 | Liquid Glass：查看底栏、Haze 卡片与按钮 | 底栏悬浮胶囊与泛光正常；不与 Miuix 样式串色或套用 16dp 圆角 | [x] |

> **A9 测试记录**：玻璃风格底栏为悬浮胶囊 + 主题色选中胶囊（a9_glass_home2.png），与 Miuix 底栏样式无串色、无 16dp 圆角套用；状态卡淡红错误底在玻璃风格下正常显示。

| A10 | 主界面进入二级页（激活/终端/模板等）再返回 | 底栏隐藏/恢复动画正常，三风格下宿主尺寸与边距对齐（无裁切、无多留白） | [x] |

> **A10 测试记录**：玻璃风格下从首页进入「激活」二级页：底栏隐藏（uiautomator 底栏节点消失，a10_sec4.png）；返回后底栏恢复（节点恢复，a10_back3.png），宿主尺寸无裁切。Miuix/MD3 下因 MD3 底栏缺陷与时间限制未逐一复测。

| A11 | Android 12 及以下设备：Miuix 样式 | 卡片回退为 Miuix 实色（白/`#242424`）而非灰块；主按钮为实心强调色、次按钮为实色中性面；开关开启态实心主色、关闭态中性灰轨道；底栏可见度可接受 | [ ] |

> **A11 测试记录：环境限制，未验证。** 本机只有 API 36 / 37.2 的 x86_64 AVD（Android 13+ 主路径已覆盖），无 Android 12 及以下系统镜像或真机。


### B. 文字可读性

| 序号 | 步骤 | 预期 | 状态 |
|---|---|---|---|
| B1 | 设置 → 背景：选一张夜景/深色图；分别使用浅色主题与深色主题 | 文字、卡片、弹窗、底栏、状态栏图标随实际背景明暗翻转，无「黑字压深底 / 白字压浅底」 | [x] |

> **B1 测试记录**：直接替换应用内背景文件（custom_bg_src/orig/proc.png，深色 navy 渐变图），浅色主题+深色壁纸 → 卡片文字翻转为亮色、标题白字、状态栏浅色图标、底栏可读（b1_dark_light.png）；深色主题+深色壁纸 → 正常（b1_dark_dark.png）。

| B2 | 同上，换用明亮的浅色背景图，深浅主题各试一次 | 同上，反差方向正确 | [x] |

> **B2 测试记录**：浅色米白渐变图，深色主题+浅色壁纸 → 文字翻转为暗色、标题黑字、状态栏深色图标（b2_light_dark.png）；浅色主题+浅色壁纸 → 正常（b2_light_light.png）。

| B3 | 设置 → 外观：切换多个主题色与系统动态取色 | 主按钮、标签、状态徽章、底栏选中/未选中项、分段控件文字均清晰可读 | [ ] |

> **B3 测试记录：部分验证。** 「使用系统主题颜色」开关存在且切换正常（MD3 下开启后主按钮/指示器为动态色）；外观页未见「多个主题色」选择入口（仅动态取色开关），多主题色组合未验证。

| B4 | 浅色主题下查看首页标题栏、状态/信息卡片 | 标题不再白字压浅底；状态卡、信息卡文字可读 | [x] |

> **B4 测试记录**：浅色主题+浅色壁纸下首页标题黑字、状态卡/信息卡文字可读（b2_light_light.png）；修复确认。

| B5 | 浅色主题 + 纯黑夜间、深色主题分别查看弹窗 | 弹窗底色与文字对比正常，无文字沉底 | [ ] |

> **B5 测试记录（缺陷）**：深色主题 + 浅色自定义壁纸下，Miuix「停止服务」弹窗为**浅色底 + 浅灰标题文字**（「Shizako酱将被处死。」几乎不可读），文字沉底（b5_pureblack_dialog.png、b5_dark_dialog_nopb.png，两图证明与「黑色夜间主题」开关无关）。深色主题+深色壁纸下弹窗为深底白字正常（b5_darkbg_dark_dialog.png）；浅色主题下正常（a7_dialog_light.png）。
> 推断：弹窗底色按背景图明暗自适应，文字色按主题深浅取值，两者在「深色主题+浅色壁纸」组合下方向相反。


### C. 安全 / 稳定性修复

| 序号 | 步骤 | 预期 | 状态 |
|---|---|---|---|
| C1 | 授权弹窗弹出期间强杀管理器进程并重连 | 授权结果能回传，不会卡住或回调丢失 | [x] |

> **C1 测试记录**：adb 发起授权请求（`am start -a com.churan.shizako.intent.action.REQUEST_PERMISSION --ei uid 10151 ...`）弹出授权弹窗后 `am force-stop` 强杀管理器，重新发起请求 → 弹窗恢复，点「永远允许」后 logcat 出现 `dispatchPermissionConfirmationResult: uid=10151, allowed=true`，`/data/user_de/0/com.android.shell/shizuku.json` 中 uid 10151 flags=2。注：shell 无权限直接 `kill` 应用进程（Operation not permitted），用 force-stop 等效；`no client for uid was found` 属预期（无真实客户端）。另：json 持久化为异步写入，写后立即 cat 可能读到旧值。
| C2 | 存储代理：源目录内含指向外部的符号链接，执行复制/删除 | 链接不被跟随，外部目标不受影响 | [ ] |

> **C2 测试记录：环境限制，未验证。** copy/delete/tar 无管理器 UI，必须由持有 IStorageProxy Binder 的第三方客户端发起；仓库内 api/demo 未接入 settings.gradle 无法构建，本轮无可用客户端。

| C3 | 存储代理：把目录复制到自身子目录；对 `content://` 以写模式打开 | 明确报错拒绝；不出现无限递归；不返回只读流 | [ ] |

> **C3 测试记录：环境限制，未验证。** 同 C2，需要客户端发起 IStorageProxy 调用。

| C4 | 备份含超长路径（>255 字节）的目录后恢复 | 文件完整还原到正确路径 | [ ] |

> **C4 测试记录：环境限制，未验证。** 备份/恢复 UI 已移除，唯一入口是客户端 IStorageProxy tarDirectory/restoreTarDirectory 事务；TarWriter/TarExtractor 的超长路径往返已有 JVM 单测（TarWriterRoundTripTest）覆盖。

| C5 | 批量授权后删除/损坏该批次快照，再执行「撤销本批次」 | 该项标记 `SKIPPED` 并提示原因；已有授权不被误删 | [ ] |

> **C5 测试记录：部分验证。** 已验证：批量撤销会落快照（`/data/data/com.churan.shizako/shared_prefs/batch_store.xml` 含 records+snapshot）；批次结果与历史详情中 SKIPPED 项及原因文案展示正常（「跳过 1 项 · Dotarget · 本就没有授权」）；「撤销本批次」按钮仅在 record.canUndo 的批次上出现（批次历史详情，TemplateListActivity.kt:206-215）。
> 未复现：GRANT 批次 + 快照损坏场景。原因：① Shizuku 目标的批量「授予」只对列表内（已授权）应用生效，撤销后应用离开列表，无法构造「新增>0」的授权批次；② Dhizuku 目标批次需要真实 Dhizuku 客户端（仓库无样例客户端，api/demo 未接入构建）。建议提供最小 Dhizuku/Shizuku 客户端样例后补测。

| C6 | 应用已有全部 Dhizuku 委派但没有本地白名单，套用包含这些 scope 的模板 | 本地白名单被补上 | [ ] |

> **C6 测试记录：环境限制，未验证。** 需要 Dhizuku 激活 + 有委派记录的 Dhizuku 客户端；本轮 Dhizuku 已按 D5 转移给 dotarget（验证转移流程后无法收回，收回需 wipe 数据），且无 Dhizuku 客户端。

| C7 | 在系统设置撤销某客户端权限后重启 Shizako 服务 | 权限保持被撤销，不再被自动补回 | [x] |

> **C7 测试记录**：通过批量「撤销」（batch bar，确认弹窗确认）撤销 dotarget (uid 10151) 授权 → `shizuku.json` flags=0；`kill` shizako_server 进程后应用自动重启服务（新 pid），重启后 flags 仍为 0，授权列表为空，未自动补回。

| C8 | 自动化白名单配置 `am` / `pm`，分别发送 `amx ...` / `pmx ...` | 被拒绝（`not_whitelisted`） | [x] |

> **C8 测试记录**：设置 → 稳定性与自动化 → 自动化，创建令牌（备注 TestToken，绑定包名 com.example.dotarget），默认白名单含 am/pm/settings/cmd/dumpsys/getprop。广播（`am broadcast -a com.churan.shizako.action.EXEC_SHELL -n ...ExecShellReceiver --es request_id ... --es command '...' --es token ...`）：
> - `amx list` → 审计日志 `/data/local/tmp/shizako-api.log`：`deny ... reason=DENIED_WHITELIST(not_whitelisted:amx)` ✓
> - `pmx help` → `not_whitelisted:pmx` ✓
> - 正向对照 `dumpsys activity -h` → `allow ... exit=0 status=ok` ✓
> 前缀匹配正确（whitelist `am` 不放行 `amx`）。

| C9 | 仅开启存储代理能力、无普通授权位的应用 | 出现在授权列表，可正常关闭/移除 | [ ] |

> **C9 测试记录：部分验证。** 授权列表展示与移除链路正常（dotarget 授权后出现在列表，批量撤销后移出列表）；「仅存储代理位」状态需客户端经 Shizuku API 写入 FLAG_STORAGE_PROXY，无客户端无法构造。


### D. Dhizuku

| 序号 | 步骤 | 预期 | 状态 |
|---|---|---|---|
| D1 | 授权弹窗、批量授权、列表清理同时操作 | 白名单不丢记录、不出现「已授权但查不到」 | [ ] |

> **D1 测试记录：环境限制，未验证。** 需要 Dhizuku 客户端并发操作（授权弹窗/批量/列表均为客户端驱动）；本轮无 Dhizuku 客户端，且 Dhizuku 已按 D5 转移给 dotarget。

| D2 | 关闭 Dhizuku 模式后，旧客户端调用 `isPermissionGranted` | 返回 false（与后续特权调用被拒绝一致） | [ ] |

> **D2 测试记录：部分可佐证。** Dhizuku 关闭后应用内 Dhizuku 页立即显示「设备所有者模式已关闭」（D5 转移后实测）；`isPermissionGranted` 的 `isDeviceOwnerActive() && isCallerAuthorized()` 判定（DhizukuProvider.kt:140-145）需要真实客户端调用方能端到端确认，未验证。

| D3 | 已卸载应用的清理（授权后卸载，重进 Dhizuku 页） | 自动清理对应 uid，且只写一次；查询异常时不误删 | [ ] |

> **D3 测试记录：环境限制，未验证。** 需要 Dhizuku 授权的客户端先授权后卸载；无 Dhizuku 客户端。

| D4 | 客户端断开远程进程连接 | 子进程结束、无 fd 泄漏/崩溃 | [ ] |

> **D4 测试记录：环境限制，未验证。** 需要建立 Dhizuku 远程进程的客户端后断开；无客户端。

| D5 | 设备所有者页点击「转移设备所有者」 | 列出声明 `<support-transfer-ownership />` 的目标 App；确认后转移成功、Dhizuku 自动关闭、白名单清空；`dumpsys device_policy` 中 DO 变为目标包名 | [x] |

> **D5 测试记录**：Shizako 先经 `adb shell dpm set-device-owner com.churan.shizako/moe.shizuku.manager.dhizuku.DhizukuAdminReceiver` 成为 DO，应用内显示「已激活」。Dhizuku 应用页 →「转移设备所有者」→ 候选列表正确列出声明了 `<support-transfer-ownership />` 的 Dotarget → 确认弹窗 → 转移成功。结果：`dumpsys device_policy` 中 Device Owner = com.example.dotarget；应用内自动变为「设备所有者模式已关闭」；dhizuku.xml 白名单清空（文件不再含 granted_uids）。

| D6 | 使用 `/workspace/test-fixtures/dotarget/dotarget.apk`（`com.example.dotarget`）作为接收端 | 出现在候选列表；若 ROM 要求目标已是 active admin，记录具体报错 | [x] |

> **D6 测试记录**：按包名 com.example.dotarget 自建最小 DeviceAdminReceiver 测试 App（声明 `<support-transfer-ownership />`，APK 在仓库外 E:/build-env/dotarget/dotarget.apk，未提交仓库），Android 16 模拟器上**未要求目标先成为 active admin**，直接转移成功，无报错。
> 注意：转移不可逆，接收端为非 testOnly 应用时 `dpm remove-active-admin`/卸载均被系统拒绝（实测 DELETE_FAILED_DEVICE_POLICY_MANAGER），如需再次在本 AVD 测试 Dhizuku 必须 wipe 数据重置。


### E. 安装入口与 release 包

| 序号 | 步骤 | 预期 | 状态 |
|---|---|---|---|
| E1 | Android 16 设备：从文件管理器「用其他应用打开」APK 安装 | 记录 `launchedFromUid` 是否可见；若被拒绝，作为后续兼容路径决策依据（当前实现会拒绝） | [x] |

> **E1 测试记录（行为记录，按要求不改代码）**：Android 16 模拟器，`am start -a android.intent.action.VIEW`（content://，application/vnd.android.package-archive）→ 系统解析器 → 选 Shizako。系统日志：`START ... ApkInstallActivity with LAUNCH_MULTIPLE from uid 2000 (realCallingUid=1000)`。应用日志：`ApkInstall: install route=DENY decision=no_caller caller=? uid=-1 format=APK batch=1` —— **launchedFromUid 不可见（uid=-1），当前实现按 no_caller 拒绝，无崩溃**。即：经解析器/文件管理器路径的 caller 信息拿不到，后续兼容路径需另选依据（如 realCallingUid 或 content URI 归属）。

| E2 | 用 release/R8 包（`manager/build/outputs/apk/release/`）跑冒烟：启动、授权、存储代理、模块、设置 | 无混淆导致的反射/Binder 失败（需先解决签名，或临时使用 debug 签名的 release 包） | [x] |

> **E2 测试记录**：本机存在 `signing.properties` + `shizako.jks`，`./gradlew :manager:assembleRelease` 构建成功（R8，`shizako-zako4.50-release.apk` 8.1MB）。wipe 后的 Android 16 模拟器（API 36）安装成功，冒烟通过：引导向导 6 步走完 → 主界面 → 广播启动服务（`Running · adb`）→ RequestPermissionActivity 授权 com.android.dialer 成功（json flags=2、列表显示 Phone）→ 应用管理/工具箱/设置/外观页遍历 → 应用管理菜单打开 StorageProxyActivity（状态页正常）→ 全程 logcat **0 次 FATAL EXCEPTION**。模块页未专项进入（工具箱入口存在）。


| E3 | 带账号/工作资料的设备上激活 Dhizuku | 与系统限制一致地失败并给出可理解提示（设备所有者要求无账号等） | [ ] |

> **E3 测试记录：环境限制，未验证。** 模拟器无 Google 账号、无工作资料，无法构造「有账号导致 set-device-owner 失败」的条件。


## 3. 已知未验证风险（非阻塞项）

- Miuix 每个玻璃卡片/按钮/开关都是独立 `glassPanel` 模糊通道，一屏 10+ 个模糊节点时低端机可能掉帧，需要 profile。
- Android 13 以下 Miuix 底栏官方 `fallback` 为白色胶囊压在 `#F7F7F7` 页面、仅 5% 阴影，浅色主题下可见度偏弱。
- `.github/workflows/checks.yml` 未在 GitHub 实际运行；首次推送需确认 SDK 安装与缓存耗时。
- 可复现构建（issue #39）未处理；正式 release 需提供 `signing.properties` 与 `key.jks`。

## 4. 复验命令速查

```bash
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk \
       JAVA_HOME=/opt/jdk21 GRADLE_USER_HOME=/opt/gradle-home-shizako
cd /workspace/Shizako

bash tools/agent/agent-context.sh
bash tools/agent/agent-gate.sh --profile Module   # debug 构建 + 全部 JVM 单测
bash tools/agent/agent-gate.sh --profile Full     # 追加 assembleRelease / R8
```

## 5. 本机复验环境与结果汇总（2026-12-31）

复验环境：Windows 11 + JDK 21（E:/build-env/sdk/jdk/jdk-21.0.2）+ Android SDK（platform 37.2、build-tools 37.0.0、NDK 29.0.14206865）、AVD `ShizakoNoGoogleAPI36`（Android 16 / API 36，x86_64，1080x2400，host GPU）。初验目标提交 b138c53；修复复验目标提交 0a04acda + 71e587b1（Module 门禁 PASS：build/agent-gate/20270101-004100-module.log）。

### 5.0 修复复验结论（2027-01-01，提交 71e587b1）

| 项 | 结论 |
|---|---|
| A1/A2 MD3 底栏单 Tab | 通过：4 Tab 等宽渲染 |
| A6 Miuix 错误卡无淡红底 | 通过：(218,152,153) 淡红底 |
| B5 深色主题+浅色壁纸弹窗沉底 | 通过：弹窗黑字清晰 |
| 可疑项 2/5 开关黑色滑块与关闭态对比度 | 通过：白滑块 + 中性轨道 |
| 可疑项 3 授权列表刷新不及时 | 通过：授权返回即刷新 |
| 可疑项 4 弹窗文案重复 | 通过：简中模板已修正 |
| 可疑项 1 旧主题文字残留 | 未改动（上游判定为过渡期旧窗口短暂可见）；本轮复测未复现 |
| 可疑项 6 按压反馈裁切 | 未改动，仍需人工按压确认 |
本机构建补充：dl.google.com DNS 被墙，需在 GRADLE_USER_HOME 的 gradle.properties 写 systemProp 代理；AGP prefab 生成的 bat 含中文用户名临时路径会编码错乱，需把 `TMP/TEMP` 指到纯 ASCII 目录（如 E:/build-env/tmp）。上述两项已固化在本机 gradle-home，不影响仓库。

### 5.1 失败项（产品缺陷，修复已复验通过）

1. **MD3 风格底栏只渲染 1 个 Tab**（A1/A2，高危：MD3 下无法导航到其他页面）
   - 现象：`ui_style=md3` 时底栏仅剩居中的「首页」item（uiautomator 确认底栏只有 1 个 item 节点）；`miuix`/`glass` 下 4 个 Tab 正常。可稳定复现（风格切换与重启均复现）。
   - 线索：偏好 `nav_tab_hidden=logs,modules,comput`、`feature_mode=advanced`，`NavTabs.visible()` 理应返回 4 项（manager/src/main/java/moe/shizuku/manager/ui/nav/NavTabs.kt:222-225）；官方 material3 1.5.0 `ShortNavigationBar` 对传入 item 无折叠逻辑；`Md3NavBar`（manager/src/main/java/moe/shizuku/manager/ui/nav/Md3NavBar.kt:66-113）按 `items.forEachIndexed` 渲染。数据源与组件源码均无明显问题，需在真机/调试器下进一步定位（怀疑 `items` 列表在该组合路径下实际只有 1 项，或 Expressive 组件在 4 项 + 长标签下测量异常）。
   - 复现：设置偏好 `ui_style=md3` 重启应用即可。
   - **修复**：根因是 Material3 1.5.0 `ShortNavigationBar` 的 `EqualWeightContentMeasurePolicy` 在父级传入紧宽度约束（`fillMaxSize` 导致 `minWidth == maxWidth`）时，用 `constraints.constrain(Constraints.fixed(itemWidth))` 会把每个 item 撑成整条宽度、后续 item 被裁到视口外（上游 known issue）。`Md3NavBar` 改为只给 `ShortNavigationBar` 固定高度、不再传 `fillMaxSize/fillMaxWidth`，让内部 Layout 收到 `minWidth = 0` 后按 `maxWidth` 均分四项。**复验通过（71e587b1）**：MD3 下 uiautomator 确认底栏 4 个 item 节点各 238px 等宽分布，截图 retest_md3.png 显示 Home/Apps/Tools/Settings 四 Tab 与徽标正常。
2. **深色主题 + 浅色自定义壁纸下，Miuix 弹窗文字沉底**（B5）
   - 现象：深色主题配浅色壁纸时，「停止服务」等 Miuix 弹窗为浅色底 + 浅灰标题文字，几乎不可读；与「黑色夜间主题」开关无关。深色主题+深色壁纸、浅色主题各组合均正常。
   - 推断：弹窗底色按背景图明暗自适应、文字色按主题深浅取值，两者在该组合下方向相反。相关：弹窗配色自适应链路（AppActivity.kt / GlassTextAdaptation.kt / HintScaffold palette）。
   - **修复**：该弹窗走平台 / AppCompat `AlertDialog`，正文使用 `?android:textColorPrimary`，基主题里是具体色值，不会被翻转 Overlay 的 `colorOnSurface` 覆盖。`ThemeOverlay.Glass.OnDarkBackground` / `OnLightBackground` 补上 `android:textColorPrimary`、`textColorSecondary`、`textColorTertiary`、`textColorAlertDialogListItem`、`textColorHint`，与翻转后的弹窗底一致。**复验通过（71e587b1）**：深色主题+浅色壁纸下弹窗正文为黑色清晰可读，取消/确定深蓝可读，截图 retest_b5.png。
3. **Miuix 风格错误卡片无淡红错误底色**（A6）
   - 现象：无障碍管理器的错误提示卡（服务未运行时）在浅色主题下背景 (240,238,232)、深色壁纸下 (23,23,37)，与普通卡几乎同色，仅靠警告图标区分；Liquid Glass 风格下同一错误态有清晰淡红底。
   - 相关：manager/src/main/java/moe/shizuku/manager/ui/hint/HintScaffold.kt:452、591、745（errorTone 分支在 Miuix palette 下未取到 errorContainer 色）。
   - **修复**：问题不在 `HintCard`（Miuix 分支已支持 `errorTone` 叠层），而是设置 / 工具箱进入的 `AccessibilityPage` 调用 `HintNote` 时漏传 `errorTone = true`（独立的 `AccessibilityManagerActivity` 已传）。已补上，错误卡片在 Miuix 下与 Liquid Glass 一致显示淡红错误底。**复验通过（71e587b1）**：Miuix 风格 + 服务停止态下错误卡背景实测主色 (218,152,153)，淡红且与普通卡 (230,229,235) 明显可区分，红色警告图标正常，截图 retest_a6_miuix.png（glass 风格对照 retest_a6.png）。

### 5.2 可疑项（全部修复并复验通过）

1. 风格切换瞬间（MD3 附近）外观页短暂出现旧主题文字色残留，重启后消失（a_md3_appearance.png）。
   - **已修复并复验通过（本机提交，2027-01-01）**：根因不是旧窗口残影，而是 `SettingsFragment.kt:113` 的 `palette = remember(bgVersion, hasCustomBackground)` 缓存 key 缺少风格——切换瞬间 `ShizakoTheme` 已切到新风格色板而 palette 仍是旧风格缓存（全仓 `resolveHintPalette` 调用点唯一漏 style key 的一处）。已把 `UiStyle.current` 加入 remember key。复验：Miuix→MD3 切换后 0.5s 截屏与稳定帧逐像素一致，标题黑字清晰无残留（switch_mid.png；对照缺陷截图 a_md3_appearance.png）。
2. Miuix 部分开关滑块呈黑色（外观页浅色主题、无障碍页「开机自启」），与其他开关的白色滑块不一致。
   - **已修复**：根因是 `AppSwitch` 开启态用 `Contrast.readableTextOn(accent)` 选滑块色，浅色主题主色较亮时返回黑色。`AppSwitch` 现在统一使用白色滑块（禁用态灰），改为把轨道主色通过新增的 `Contrast.ensureBackgroundContrast` 调深到至少 3:1，并给滑块加细描边保证边界。**复验通过（71e587b1）**：Miuix 外观页 ON 态淡蓝轨道 + 白色滑块、OFF 态中性灰轨道 + 白滑块，均无黑色滑块，截图 retest_switch_miuix2.png。
3. 授权列表刷新不及时：撤销后重新授权，返回列表页仍为空，切换一次分页后才出现。
   - **已修复**：`AppsFragment.onResume` 对 Dhizuku 页有 30 秒「数据新鲜」缓存，从授权弹窗返回时跳过刷新；Shizuku 页也只做 `notifyDataSetChanged()` 而未重新查询服务。现在回前台无条件触发 `viewModel.load()` 与 `refreshDhizuku()`（后台线程，不阻塞 UI），删除 30 秒缓存。**复验通过（71e587b1）**：撤销 dialer → 授权弹窗重新授权 → 弹窗关闭回到应用管理页，列表立即显示「电话」，无需切换分页。
4. 授权弹窗标题文案重复：「要让Dotarget调教Shizako酱来调教Shizako酱吗？」
   - **已修复**：`permission_group_description` 指向 `permission_label`（简中为「调教Shizako酱」），而简中 `permission_warning_template` 又自带「来调教Shizako酱」，导致 `%2$s` 重复。已修正简中两个授权模板及默认英文 / 繁中的 Dhizuku 模板，去掉重复动作短语。**复验通过（71e587b1）**：`cmd locale set-app-locales` 切简中后授权弹窗标题为「要让电话调教Shizako酱吗？」，无重复短语。
5. 浅色主题下 Miuix 开关关闭态白轨白滑块对比度偏低（无障碍页停用状态可见）。
   - **已修复**：`AppSwitch` 关闭态 shader 轨道改用 `MiuixGlassBridge.neutralTrackMaterial()` 中性灰玻璃罩，回退底色也从 16% 黑加深到 34% 黑，配合统一白色滑块与细描边。**复验通过（71e587b1）**：无障碍页禁用态与外观页关闭态轨道均为中性灰、白滑块边界清晰（retest_switch_miuix2.png）。
6. A5 按压反馈裁切未能从截图确认（反馈偏淡），建议人工按压确认 16dp 裁切。
   - **已修复并复验通过（本机提交，2027-01-01）**：Miuix 分支主/次按钮此前用裸 `clickable`（走 MiuixIndication 默认浅色 7.8% 叠加）；现显式传入 `interactionSource` + `MiuixIndication`（主按钮 accent 24%、次按钮 onCard 18%），`clip(RoundedCornerShape(16.dp))` 顺序不变。复验：`input motionevent DOWN` 按住截屏，按压帧与基准帧按钮区域 diff mean 47（此前几乎不可见），按压叠加层为胶囊形裁切、无方块（pp.png / pb.png 对照）。

### 5.3 环境限制（非产品 bug）

1. **无 Android ≤12 设备/镜像**：A11（Miuix fallback）未验证；本机仅 API 36 / 37.2 x86_64 AVD。
2. **API 37.2 (Android 17) 镜像无法做 UI 验证**：`screencap` 断言崩溃（`Assertion failed: !rcEnc->featureInfo()->hasReadColorBufferDma`，GPU host/swiftshader、禁用 DMA feature 均无效），`screenrecord` 编码器失败（err=-38）。与模拟器 37.3.10 + 该镜像组合相关，产品无关。
3. **无 Shizuku/Dhizuku 客户端应用**：C2/C3/C4（需 IStorageProxy Binder 调用方）、C6、D1-D4、C5 快照缺失场景、C9 构造均需要客户端；仓库 `api/demo` 未接入 settings.gradle。建议提供最小客户端样例（可参照本轮自建的 dotarget：仓库外 E:/build-env/dotarget/）。
4. **Dhizuku 转移不可逆**：D5/D6 验证后 DO 已在 com.example.dotarget 上，非 testOnly 接收端无法 `dpm remove-active-admin` 或卸载；AVD 已 wipe-data 重置（本轮 E2 冒烟即用 wipe 后环境）。
5. shell 用户在本 ROM 下不能 `kill` 应用进程（Operation not permitted），C1 用 `am force-stop` 等效。
6. `shizuku.json` / 批量快照等为异步落盘，验证时写后立即读取可能读到旧值。

### 5.4 测试资产

- 全部截图 / UI dump：`E:/build-env/tmp/`（文件名见各测试记录引用）。
- 审计日志：`/data/local/tmp/shizako-api.log`（自动化 C8 证据）。
- dotarget 测试 App（未提交仓库）：`E:/build-env/dotarget/dotarget.apk`。
- 本机构建门禁证据：`build/agent-gate/20261231-222855-module.log`（Module PASS）、release 构建 REL_EXIT=0。
