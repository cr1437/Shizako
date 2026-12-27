# 下一版本更新草稿

STATUS: ACCUMULATING

用途：跨多个会话积累下一代版本要发布的更新内容。

规则：

- 每个会话完成一个版本相关功能、修复或体验变化后，只把最终的用户可见结果写进对应分区。
- 不写内部任务过程、文件清单、单元测试、当前认领、回滚方式和未验证流水。
- 同一条变化只写一次；后续完善时修订已有句子，不按会话重复追加。
- 文档、开发工具和测试基础设施变化默认不属于产品发布说明，除非用户明确要求。
- 多个会话持续维护本文件，不要提前推送该版本。
- 准备发版时，将本文件的内容整理成新的根 `更新日志.md` 版本段，并用于 tag/GitHub Release 说明。
- 正式发布必须同时创建并推送版本 tag 和 GitHub Release，不能只完成其中一项。
- 新版本成功推送和发布后，把本文件重置为这份空白模板，再开始下一代版本。

当前目标版本：zako4.50

## 新功能

<!-- 这里只写该版本新增并准备对外说明的能力。 -->

- 新增 Miuix（HyperOS 观感）玻璃界面风格：可在「调教设置 → 界面外观 → 界面风格」或首次引导的外观步骤中选择。采用官方 Miuix 玻璃组件与玻璃材质（GlassNavigationBar 悬浮玻璃底栏、GlassTabRow 玻璃分段选择器以及玻璃材质卡片、按钮、开关），支持背景模糊与折射、主题色玻璃着色，跟随主题色、系统动态取色、浅深色与纯黑夜间模式；Android 13 及以上呈现完整玻璃模糊与折射效果，更低版本系统自动回退为半透明或纯色材质以保证流畅运行。

## 修复

<!-- 这里只写会进入发行说明的用户可见修复。 -->

- 修复首次引导中途退出后进度丢失的问题：已到达的步骤与免责声明同意状态会实时保存；从最近任务划掉应用或强行停止后重新打开时，会继续停留在上次所在的引导步骤，不再退回欢迎页。

## 性能与功耗

<!-- 这里只写该版本关于启动、渲染、耗电、后台唤醒等变化。 -->

## 兼容性与稳定性

<!-- 这里只写会影响设备、系统版本或第三方生态的变化。 -->

## 其他用户可见变化

<!-- 不属于以上分区的最终用户体验变化。 -->

## 发布前检查

- 目标版本号：zako4.50（versionCode 450）
- 构建与设备验证是否完成：Full 门禁 PASS（`EXIT=0`，64.2s，debug + 156 项 JVM 单测 0 失败 + release/R8；日志 `build/agent-gate/20261227-162142-full.log`）；F-Droid `-Pfdroid` release/R8 构建 PASS（`EXIT=0`，494.4s；日志 `build/agent-gate/20261227-162519-custom.log`）。期间处理了两个本机构建阻塞：`collapseReleaseResourceNames` 改用 Gradle 9 `ExecOperations` 并显式固定打包顺序（修复 `Project.exec` 已移除导致的失败），以及把 `manager/build` 与 `api/rish/build` 下的 `prefab_command.bat` 统一转为 CRLF 解决 AGP 9.1.1 LF 批处理问题（仅改构建产物）。GitHub 版与 `-f` 版正式签名 APK 均通过 `aapt2 dump badging`（`versionCode=450`，版本名分别为 `zako4.50` / `zako4.50-f`，`minSdk=24`）、`apksigner verify` 证书 SHA-256 核验（`515baf0c727f2afbaba8a22379a05f8f2cc98682e5beb24fb166565acc9f9c8a`，与 zako4.21 一致，可覆盖升级）与 SHA-256 校验；`-f` 包已确认移除 `REQUEST_INSTALL_PACKAGES` 且 DEX 不含专有 AI / APK 镜像端点（GitHub 包对照存在）；未包含 `shizako-stub.apk`。Android 16（API 36）AVD（`ShizakoNoGoogleAPI36`）已安装正式 release/R8 APK 实测：从 `pm clear` 全新启动到欢迎页，进入第 1 步免责声明未勾选时「下一步」为禁用，强停重开后恢复到第 1 步且保持禁用；勾选同意后落盘 `setup_progress_disclaimer_agreed=true`，强停重开立即恢复勾选且「下一步」立即可用；第 2 步语言页强停后正确恢复（`setup_progress_step=2`）；外观步骤选择 Miuix 后落盘 `ui_style=miuix` 且 Miuix 单选选中；进入主界面后 Miuix 悬浮玻璃底栏 `GlassNavigationBar` 实时采样模糊滚动内容（胶囊底部玻璃区均色由 (101,101,101) 随背景由 (226.8,227.0,227.4) 变为 (247,247,247) 而变为 (232.1,232.1,232.1)，左侧玻璃边缘标准差由 28.8 降至 6.7），切换「调教设置」Tab 与选中态正常，`界面外观` 摘要显示 Miuix，系统深色模式下玻璃均色由 (245.7,245.9,246.3) 变为 (28.3,28.3,28.3)；`logcat -d -b crash` 与 `AndroidRuntime:E` 均为空。截图、UI dump 与设置快照证据位于 `build/release-verify/`。未验证边界：API 24–32 设备上的玻璃非模糊回退路径仅按官方 `isRuntimeShaderSupported()` 机制与代码守卫确认（本机仅装有 API 36 与 API 37.2 镜像，未在低版本 AVD 实测）；未做真机验证。
- 根 `更新日志.md` 是否已新增同名版本段：是（zako4.50）
- tag / Release 是否已准备：是（构建与校验完成，待创建 tag/Release）
- 发布成功后是否已清空本文件：否（发布成功后重置）
