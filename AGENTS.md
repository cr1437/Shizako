# Shizako 项目规则

本文件只定义当前工作规则，以距离目标文件更近者为准。

## 文档职责

文档存在的目的只有一个：用尽量少的上下文让后续 Agent 做出正确修改。

1. `md/shizako项目架构详细.md`
   - 只写稳定架构、关键路径、构建测试和安全不变量。
   - 不写任务流水、认领状态、提交号、完成进度、日常验证记录。
   - 每个任务完成时，如果新增了功能、接口、页面、数据格式或关键行为，就把**最终架构**
     增量补到已有对应分区；不是记录任务过程。
   - 单纯修复 bug 且没有改变架构时，不更新。
   - 按稳定功能域分区。新功能属于已有分区时只能补充该分区，不能按任务、日期或 Agent
     再建一个同名分区；例如所有 Device Owner 核心内容只放在 Dhizuku/Device Owner 分区。

2. `md/多agent公用文档，用于沟通.md`
   - 写开发过程中遇到的**非产品性难题**，重点是本机工具链、手机/模拟器环境，
     以及可复用的检索、定位和验证方法。
   - 典型例子：PowerShell 编码、Git 不在 PATH、Gradle/模拟器内存冲突、adb 挂死、
     SDK 镜像问题、设备测试数据写入限制、如何选择搜索关键词、如何核对上游版本。
   - App bug、业务逻辑、安全漏洞、API 行为、修 bug 过程、第三方兼容问题都不写这里。
   - 普通任务结束后通常不需要修改本文件；只有新的环境阻碍或确有复用价值的开发方法才写。
   - 按工具/环境分区；同一工具的问题合并到一个分区，不按任务另建分区。

3. 内部更新日志
   - `md/shizako更新日志.md` 是下一代版本的跨会话累积草稿，状态必须为 `STATUS: ACCUMULATING`。
   - 会话 A、B、C 完成版本相关变化后，都把最终用户可见结果写进同一份草稿的对应分区。
     不记录任务过程、测试流水、文件清单或回滚说明。
   - 文档、开发工具和测试基础设施默认不进入产品发布说明，除非用户明确要求。
   - 准备发版时，将草稿并入根 `更新日志.md` 的新版本段，用它生成 tag/Release 说明。
   - 推送和发布成功后，将 `md/shizako更新日志.md` 重置为空模板，开始下一代版本。
   - 根 `更新日志.md` 永久保存已经发布的版本历史，不能清空。

### Agent 写版本草稿（强制）

这是 Agent 的语义判断和编辑职责，不能交给脚本自动完成。脚本只能检查文件格式，
不能判断本次任务是否应该进入发布说明。

每个非平凡任务收尾时，Agent 必须亲自执行：

1. 打开 `md/shizako更新日志.md`，不要仅检查文件存在或只看脚本输出。
2. 判断本次任务是否产生下一代版本的用户可见变化。
3. 如果需要写入，按内容选择唯一分区：
   - 新功能
   - 修复
   - 性能与功耗
   - 兼容性与稳定性
   - 其他用户可见变化
4. 直接编辑该分区，写入一条最终的、面向用户的发布说明；不写文件清单、测试步骤、
   内部实现细节或任务过程。
5. 检查是否已有同义条目；有则修订，不重复追加。
6. 将相关构建、设备或虚拟机验证结果写入“发布前检查”的对应字段。
7. 再次读取文件，确认本次内容已经实际落盘。
8. 最终报告必须写明 `版本草稿：已写入 <分区>`，或者
   `版本草稿：无需写入（原因）`。

禁止把“脚本返回 PASS”当成“Agent 已写好版本说明”。文档门禁通过但本次发布内容未写入，
仍视为任务未完成并停在人工审查门。

4. `md/F版发布流程.md`（F-Droid 发布专用，本地专用文件，按需读取）
   - 「F版」（口语中也说「F盘」）是本项目对 F-Droid 版/渠道的简称；该文件是 F-Droid 发布的专用操作手册（SOP），
     包含参考 APK 本地构建签名、`binary` 与 `AllowedAPKSigningKeys` 机制、配方更新与 fdroiddata MR 流程。
   - **只有任务涉及 F-Droid（F版 / F盘）发布、参考 APK、`tools/fdroid/` 配方或 fdroiddata MR 时，
     才允许读取本文档；其他任务（普通开发、修 bug、纯 GitHub 发版等）一律不要读取**，
     避免无关上下文占用。
   - **本文件不入库**：用户要求它只留在本机（已写入 `.gitignore`）。禁止 `git add -f`、commit 或 push
     该文件；远端克隆没有该文件属于正常情况，不要为同步它而修改 `.gitignore` 或门禁。
   - 只有 F版 发布机制、参考包生成方式或配方流程发生稳定变化时才更新本文档（仅改本地文件）；普通任务不改它，
     也不把单次任务进度写进去。

5. 不新建平行文档
   - 写文档前先 `rg` 搜索已有内容，重合内容在原文件修订。
   - 不按 Agent、会话、任务或日期创建第二份架构、总结、交接或状态文档。
   - 除上述明确列出的受控文档（1–4）和用户单独批准的新增文档外，不新增 Markdown；
     新增文档必须同步更新 `tools/agent/` 下的文档检查白名单。
   - Markdown 是 Agent 上下文，不追求视觉美化、emoji 或营销表达。
   - 新增或修改 Markdown 后运行 `tools/agent/Test-AgentContext.ps1`（或等价 `agent-context.sh`）；
     仓库内 `md/` 只允许第 1–3 项三份受控文档，外加可选的本地专用文件 `F版发布流程.md`（不入库）。
   - 文档不设体量上限；仍应删除重复、合并同类信息，避免用无关内容稀释上下文。
   - 各文档的职责、读取与更新规则只在本节维护；`ARCHITECTURE.md` 等入口文件只放链接，不重复写说明。
   - 其他资料型文档（如 `docs/BUILD.md`、`tools/fdroid/README.md`、`api/README.md`）不逐份写进本节；
     任务涉及对应子目录或领域时按需查阅对应 README，不预先通读。

## 开工流程

1. 先读架构速览，建立模块和边界认知。
2. 只有遇到失败、环境异常或高风险区域时，再搜索经验文档中的相关条目。
3. 只有任务要做 F（F-Droid / F版，口语也说 F盘）相关发布、参考包、配方或 MR 时，才先读
   `md/F版发布流程.md` 再动手；不涉及 F 的任务一律不读它。
4. 用 `rg`/`rg --files` 定位本次要改的代码；不要无目的地通读整个仓库。
5. 检查工作区现有改动。若当前环境没有 Git，明确记录并改用文件检查；不要编造 `git status`。
6. 非平凡任务先写短任务合同：

```text
目标：
验收：
必须保持：
非目标：
允许修改：
异常场景：
验证：
证据：
```

## 实现原则

1. 采用最小垂直切片：调用方判定 -> 业务 -> 存储 -> UI -> 审计。
2. 先定义失败用例或复现方式，再修代码。
3. 纯逻辑优先与 Android/Binder 分离，尽可能用 JVM 单测覆盖。
4. 不在同一轮同时重构无关模块。
5. 同文件、同一权限链路、同一状态机只能有一个执行者。
6. 子 Agent 只在用户明确要求时使用，且只并行独立只读任务或完全独立的文件。
7. 本地文件修改使用补丁工具；工具检查尽量并行，有依赖的步骤串行。

## 网络与本地代理

- 网络请求优先直连。
- 依赖下载、GitHub、SDK 或其他网络操作超时或明显被阻断时，可以使用本机已有的
  local proxy / VPN，不需要反复等待失败。
- 当前本机可用代理：Clash for Windows，进程 `clash-win64`，
  HTTP proxy `http://127.0.0.1:7890`。
- 当前没有活动 VPN 网卡；Windows WinHTTP 为直连，系统代理开关可能关闭。
  命令行需要时在当前会话设置代理环境变量，不假设系统代理已启用。
- 命令行工具优先为当前命令或当前会话设置标准代理环境变量；不要擅自修改全局代理、
  系统 VPN 配置或持久化网络设置。
- 代理地址、账号和 token 不写入仓库、Markdown、日志或最终报告。
- 长时间下载前先做短连接检查；失败时记录直连/代理状态，避免无意义重试。

## 验证档位

统一入口：

```powershell
powershell -ExecutionPolicy Bypass -File tools/agent/Invoke-AgentGate.ps1 -Profile Fast
powershell -ExecutionPolicy Bypass -File tools/agent/Invoke-AgentGate.ps1 -Profile Compile
powershell -ExecutionPolicy Bypass -File tools/agent/Invoke-AgentGate.ps1 -Profile Module
powershell -ExecutionPolicy Bypass -File tools/agent/Invoke-AgentGate.ps1 -Profile Full
```

Linux / macOS / CI 使用等价脚本，档位、日志路径与输出字段一致：

```bash
bash tools/agent/agent-gate.sh --profile Fast
bash tools/agent/agent-gate.sh --profile Compile
bash tools/agent/agent-gate.sh --profile Module
bash tools/agent/agent-gate.sh --profile Full
```

选择规则：

- Fast：编辑过程中跑相关纯逻辑单测。
- Compile：需要确认 Android 编译或准备设备验证。
- Module：合并/交付前跑 debug 编译和全部 JVM 单测。
- Full：发布、R8、全链路高风险或用户明确要求时运行。

定向测试：

```powershell
powershell -ExecutionPolicy Bypass -File tools/agent/Invoke-AgentGate.ps1 `
  -Profile Fast -Tests "*TargetTest*"
```

定向测试（Linux / macOS / CI）：

```bash
bash tools/agent/agent-gate.sh --profile Fast --tests "*TargetTest*"
```

证据位于 `build/agent-gate/`。报告必须包含档位、退出码、耗时和日志/JSON 路径。

不要每轮 `clean`，不要默认跑 release。构建与模拟器不能同时运行。

## Android 虚拟机测试（强制）

- 涉及 UI、Binder、server、权限、安装、存储、自动化、Dhizuku、模块或其他 Android
  运行时行为的改动，必须在 **Android Virtual Device / AVD 模拟器**中安装 debug APK 验证。
- JVM 单测、debug 编译和静态检查不能代替虚拟机测试，报告中不能把它们写成“设备已验证”。
- 虚拟机的测试证据至少包含：目标 API、安装包、关键操作、预期/实际结果，
  以及 logcat、截图、UI dump、配置文件或审计日志中的至少一项。
- 默认在 Android 虚拟机中测试；真机测试只在用户明确要求或必须验证厂商/FUSE/SAF
  差异时追加。
- 构建和模拟器不要同时运行。先完成构建，再启动虚拟机；测试结束后关闭模拟器。
- 当前环境缺失所需 API 镜像、虚拟机无法启动或测试条件不成立时，必须停在人工审查门，
  明确写“未在虚拟机验证”，不能猜测通过。

## 收工规则

默认只报告结果，不改文档。

### 人工审查门（强制）

- 每个非平凡编码任务结束时状态必须是 `等待人工审查`，不能自行宣告最终完成。
  门禁摘要与终端输出里的对应状态是 `AGENT_STATE=AWAITING_HUMAN_REVIEW`。
- Agent 可以完成实现、静态检查、构建、单测和设备验证，但这些结果只代表“可进入人工审查”，
  不代表已经验收。
- 未经用户明确确认，不 commit、不 push、不 tag、不发 release、不上传产物。
- 最终报告必须附带“人工审查重点”：高风险文件、关键行为、验证证据、未验证边界和建议检查点。
- 若发现架构、安全边界、兼容性或验证证据存在疑问，必须暂停在人工审查门，不得继续自动扩展任务。
- 只有用户明确给出“通过/可以提交/可以推送/可以发版”等结论后，才能越过该审查门。

### 任务完成前的文档总检查（强制）

- 当用户宣布任务将要完成、要求收尾或准备提交时，必须对全部 Markdown 运行：
  `powershell -ExecutionPolicy Bypass -File tools/agent/Test-AgentContext.ps1`
  （Linux / macOS / CI 用等价脚本 `bash tools/agent/agent-context.sh`）。
- 该检查会继续调用 `tools/agent/Test-ProjectDocs.py`，扫描项目内全部 Markdown 的
  UTF-8、乱码、相对链接、重复标题、受控文档数量与结构、架构分区、经验文档分区，
  以及版本草稿的完整分区、顺序、`STATUS: ACCUMULATING` 和实际可写性。
- 任何错误都必须先修复并重跑；不得在文档检查失败时回复“任务完成”。
- 最终报告必须写明文档检查命令和 `PROJECT_DOCS=PASS`、`AGENT_CONTEXT=PASS` 结果。

只有满足以下条件才更新文档：

- 当前任务新增了功能、接口、页面、格式或关键行为：把最终结果补到架构文档已有分区。
- 当前任务产生版本相关的用户可见变化：在同一份版本草稿中追加一条发布说明素材。
- 首次遇到新的本机/手机/模拟器环境阻碍，且有长期规避价值：追加到经验文档对应分区。
- F版 发布机制、参考包生成方式或 fdroiddata 提交流程发生稳定变化：更新 `md/F版发布流程.md`。
- 用户明确要求发版且新版本已经准备推送：整理草稿到根 `更新日志.md`，发布成功后清空草稿。

最终报告只写：

```text
改动
行为变化
验证与证据
未验证
回滚点
人工审查重点
状态：等待人工审查
```

没有设备验证、真机验证或 release 验证时必须明确说明，不能用“完成”代替证据。

## 安全审查

涉及以下区域时，实现后再做一次只读审查：

- 导出 Activity / Service / Receiver / Provider。
- Binder 方法、调用方 UID、包名和签名。
- Dhizuku Device Owner 与委派 scopes。
- 存储路径、shell 参数、tar、APK/APKS 解析。
- 自动化令牌、广播发送方、前台服务。
- 安装队列、批次撤销、备份恢复等状态机。

至少检查：

- 未知调用方是否 fail closed。
- 每个 Binder 方法是否重新鉴权。
- canonical 前后是否都检查路径。
- 异常是否被吞。
- 取消、失败、进程重启后的状态是否明确。
- release/R8 是否可能裁掉反射或 manifest 组件。

## 红线

- 未经用户明确允许：不 commit、不 push、不 tag、不发 release、不上传产物。
- 不把 `shizako.jks`、`signing.properties`、`local.properties`、token 写入仓库或 Markdown。
- 不伪装上游包名、不注入 SystemUI、不改系统白名单。
- 不恢复已移除的小米超级岛适配。
- 不为了“能用”放宽 debuggable、调用方或存储权限检查。
- 回答使用中文；不确定时明确说不确定，并给验证方法。

## 项目事实

```text
applicationId  com.churan.shizako
namespace      moe.shizuku.manager
versionCode    450
versionName    zako4.50
minSdk         24
compileSdk     37
targetSdk      36
JDK            21
```

便携 Bash 运行环境（位于工作区外，避免清理项目时被删除）：

```text
C:\Users\初然\Tools\PortableBash\usr\bin\bash.exe
```

产品定位：使用 Shizuku API 的 Android 特权管理器，不把 Shizako 定位为替代 Shizuku 的衍生产品。

下一代发布产物目录：

```text
C:\Users\初然\Shizako-Releases\<version>\
```

发布产物至少包含最终 APK、mapping（若 release 生成）和 SHA-256 校验文件。
目录按版本号分层，不覆盖旧版本；Gradle 中间产物仍留在仓库 `build/` 和 `out/`。

新增文案同时更新英文、简中、繁中三套 values。
