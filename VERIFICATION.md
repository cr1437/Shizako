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
| A2 | MD3：查看底栏、设置页分段控件、批量安装进度 | 底栏为官方 `ShortNavigationBar`（64dp，图标+标签）；分段为官方 `ButtonGroup + ToggleButton`；进度条为波浪动效；窄屏下分段控件可横向溢出折叠 | [ ] |
| A3 | Miuix：底栏显示文字标签开关（设置 → 外观） | 关闭后仅图标、无障碍朗读仍读标签；底栏选中指示器随主题色着色 | [ ] |
| A4 | Miuix：点击/长按拖动底栏切换 Tab | 指示器弹簧跟手、无闪动/错位；当前 Tab 再次点击不重复导航 | [ ] |
| A5 | Miuix：在设置页按玻璃按钮、禁用按钮 | 按下反馈被裁成 16dp 圆角（不出现方块遮罩）；禁用按钮明显更淡/中性玻璃，且文字仍可读 | [ ] |
| A6 | Miuix：打开带错误色/警告色的卡片（如 ADB 无线配对教程、实验室高级功能提示、无障碍管理提示） | Android 13+ 上错误卡片有淡红错误底色，与普通卡片可区分 | [ ] |
| A7 | Miuix：弹窗（如首页关于/停止服务、应用管理里的确认框） | 圆角 16dp、底色为 Miuix 中性卡片色（浅白/深 `#242424`），不再是 28dp 紫调玻璃底 | [ ] |
| A8 | Miuix：外观页分段选择器；进入外观页与滚动时 | 三项分段胶囊正常渲染；无 backdrop 设备上未选中胶囊为与卡片协调的实色而非纯白 | [ ] |
| A9 | Liquid Glass：查看底栏、Haze 卡片与按钮 | 底栏悬浮胶囊与泛光正常；不与 Miuix 样式串色或套用 16dp 圆角 | [ ] |
| A10 | 主界面进入二级页（激活/终端/模板等）再返回 | 底栏隐藏/恢复动画正常，三风格下宿主尺寸与边距对齐（无裁切、无多留白） | [ ] |
| A11 | Android 12 及以下设备：Miuix 样式 | 卡片回退为 Miuix 实色（白/`#242424`）而非灰块；主按钮为实心强调色、次按钮为实色中性面；开关开启态实心主色、关闭态中性灰轨道；底栏可见度可接受 | [ ] |

### B. 文字可读性

| 序号 | 步骤 | 预期 | 状态 |
|---|---|---|---|
| B1 | 设置 → 背景：选一张夜景/深色图；分别使用浅色主题与深色主题 | 文字、卡片、弹窗、底栏、状态栏图标随实际背景明暗翻转，无「黑字压深底 / 白字压浅底」 | [ ] |
| B2 | 同上，换用明亮的浅色背景图，深浅主题各试一次 | 同上，反差方向正确 | [ ] |
| B3 | 设置 → 外观：切换多个主题色与系统动态取色 | 主按钮、标签、状态徽章、底栏选中/未选中项、分段控件文字均清晰可读 | [ ] |
| B4 | 浅色主题下查看首页标题栏、状态/信息卡片 | 标题不再白字压浅底；状态卡、信息卡文字可读 | [ ] |
| B5 | 浅色主题 + 纯黑夜间、深色主题分别查看弹窗 | 弹窗底色与文字对比正常，无文字沉底 | [ ] |

### C. 安全 / 稳定性修复

| 序号 | 步骤 | 预期 | 状态 |
|---|---|---|---|
| C1 | 授权弹窗弹出期间强杀管理器进程并重连 | 授权结果能回传，不会卡住或回调丢失 | [ ] |
| C2 | 存储代理：源目录内含指向外部的符号链接，执行复制/删除 | 链接不被跟随，外部目标不受影响 | [ ] |
| C3 | 存储代理：把目录复制到自身子目录；对 `content://` 以写模式打开 | 明确报错拒绝；不出现无限递归；不返回只读流 | [ ] |
| C4 | 备份含超长路径（>255 字节）的目录后恢复 | 文件完整还原到正确路径 | [ ] |
| C5 | 批量授权后删除/损坏该批次快照，再执行「撤销本批次」 | 该项标记 `SKIPPED` 并提示原因；已有授权不被误删 | [ ] |
| C6 | 应用已有全部 Dhizuku 委派但没有本地白名单，套用包含这些 scope 的模板 | 本地白名单被补上 | [ ] |
| C7 | 在系统设置撤销某客户端权限后重启 Shizako 服务 | 权限保持被撤销，不再被自动补回 | [ ] |
| C8 | 自动化白名单配置 `am` / `pm`，分别发送 `amx ...` / `pmx ...` | 被拒绝（`not_whitelisted`） | [ ] |
| C9 | 仅开启存储代理能力、无普通授权位的应用 | 出现在授权列表，可正常关闭/移除 | [ ] |

### D. Dhizuku

| 序号 | 步骤 | 预期 | 状态 |
|---|---|---|---|
| D1 | 授权弹窗、批量授权、列表清理同时操作 | 白名单不丢记录、不出现「已授权但查不到」 | [ ] |
| D2 | 关闭 Dhizuku 模式后，旧客户端调用 `isPermissionGranted` | 返回 false（与后续特权调用被拒绝一致） | [ ] |
| D3 | 已卸载应用的清理（授权后卸载，重进 Dhizuku 页） | 自动清理对应 uid，且只写一次；查询异常时不误删 | [ ] |
| D4 | 客户端断开远程进程连接 | 子进程结束、无 fd 泄漏/崩溃 | [ ] |
| D5 | 设备所有者页点击「转移设备所有者」 | 列出声明 `<support-transfer-ownership />` 的目标 App；确认后转移成功、Dhizuku 自动关闭、白名单清空；`dumpsys device_policy` 中 DO 变为目标包名 | [ ] |
| D6 | 使用 `/workspace/test-fixtures/dotarget/dotarget.apk`（`com.example.dotarget`）作为接收端 | 出现在候选列表；若 ROM 要求目标已是 active admin，记录具体报错 | [ ] |

### E. 安装入口与 release 包

| 序号 | 步骤 | 预期 | 状态 |
|---|---|---|---|
| E1 | Android 16 设备：从文件管理器「用其他应用打开」APK 安装 | 记录 `launchedFromUid` 是否可见；若被拒绝，作为后续兼容路径决策依据（当前实现会拒绝） | [ ] |
| E2 | 用 release/R8 包（`manager/build/outputs/apk/release/`）跑冒烟：启动、授权、存储代理、模块、设置 | 无混淆导致的反射/Binder 失败（需先解决签名，或临时使用 debug 签名的 release 包） | [ ] |
| E3 | 带账号/工作资料的设备上激活 Dhizuku | 与系统限制一致地失败并给出可理解提示（设备所有者要求无账号等） | [ ] |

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
