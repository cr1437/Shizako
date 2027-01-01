# 上架 F-Droid：准备清单与拦路虎

> **Agent 执行 F版（F-Droid）发布操作时，以 `md/F版发布流程.md` 为正式操作手册（SOP）**；
> 本 README 保留技术背景、历史记录与手动排错细节。下方出现的历史 MR 编号（如早期 `!50819`）
> 是提交历史，当前进行中的 MR 与发布状态以 `md/F版发布流程.md` 和 GitLab API 实时查询为准。
>
> 这份文档记录把 Shizako 提交到 F-Droid 需要做的事。recipe 见 `com.churan.shizako.yml`，
> 实施方案与进度见 `变体方案.md`（第六节有逐项勾选）。
>
> ## 提交状态（2026-10-01 首次提交 → 2026-10-02 按模板重提）
>
> **Merge Request：<https://gitlab.com/fdroid/fdroiddata/-/merge_requests/50819>**
> （`!50819`，标题 **`New app: Shizako`**，源分支 `cr1459/fdroiddata:com.churan.shizako` → `master`）
>
> 首次提交被维护者 linsui **程序性关闭**：`Closing because Merge Request template is not followed.`
> 已按「App inclusion」模板逐条对照修正并重新打开：
>
> | 问题 | 修正 |
> |---|---|
> | 标题格式 | `add com.churan.shizako (Shizako)` → **`New app: Shizako`** |
> | `commit` 用了 tag | 改为完整哈希 `77beb7ed…`（模板明确要求不许用 tag/分支） |
> | 上游缺 Fastlane 元数据 | 新增 `fastlane/metadata/android/{en-US,zh-CN}/`：标题、短/长描述、changelog 313、512 图标、特色图、真机截图 |
> | 没用模板 | 描述改为模板全文 + 逐条勾选（4 项如实留空并写明原因：RFP 无、可复现构建待指导、abi split 不需要、CI 需他们触发） |
>
> 提交前做过「模拟 F-Droid 构建机」的验证：**全新克隆 + 冷依赖缓存 + 只用官方源
> （无阿里云镜像）**，跑 recipe 里那条 `:manager:assembleRelease -Pfdroid`
> → `BUILD SUCCESSFUL in 12m 54s`，产出 `shizako-zako3.13-f-release.apk`（8.22 MB）。
> 上游 MR 普遍不带流水线（同期 AppShelf / Perfica / Cryo / OsmAnd 等 10 条均无），
> fork 侧 failed 是环境噪声。
> 现在等 review；第 4 节列了可能被追问的点。

> ## 现状（截至 2026-12-27，zako4.50）
>
> - 应用侧与仓库内 recipe 已更新到 **zako4.50 / versionCode 450**，pin 的提交为
>   `37089a665cac90474b98e328ca470530d954ddef`（即远端 tag `zako4.50` 当前所指提交；
>   zako4.50 已按要求替换更新，新增底栏文字开关并修复底栏透色与自定义壁纸透出）。
> - 本机已完成 `-Pfdroid -Pkotlin.incremental=false` release/R8 构建，
>   `shizako-zako4.50-f-release.apk` 的包名、版本、签名证书指纹、SHA-256、
>   `REQUEST_INSTALL_PACKAGES` 移除及专有 AI / APK 镜像端点排除均已核验通过（替换版已重跑核验）。
> - GitHub 通道已完成：tag `zako4.50` 与 GitHub Release `zako4.50` 已替换更新，
>   正式签名普通版 APK、mapping 与 `SHA256SUMS-GitHub.txt` 已替换上传并回下载核对 SHA-256 与签名证书。
> - **fdroiddata 新 MR 本次会话尚未提交**（上一版 MR 为
>   [!64179](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/64179)）：后续需在官方
>   `fdroid/fdroiddata` 最新 `master` 上新建分支更新 metadata 并提新 MR。本版构建栈升级为
>   AGP 9.1.1 / Gradle 9.3.1 / compileSdk 37.2（需构建机具备 JDK 21 及
>   `platforms;android-37.2`），需在 MR / F-Droid 构建流水线实测确认。
> - GitHub Release 成功不代表 F-Droid 已发布；只有官方索引返回
>   `versionCode=450` 与对应 `-f` 版本名，才能标记 F-Droid 已更新。
>
> ## 现状（截至 2027-01-01，zako4.51：上游签名可复现发布）
>
> - 当前进行中的版本更新 MR：<https://gitlab.com/fdroid/fdroiddata/-/merge_requests/65278>
>   （`!65278`）。4.51 的 recipe 同时配置了
>   `Builds.binary: https://github.com/cr1437/Shizako/releases/download/%v/shizako-fdroid-release.apk`
>   与 `AllowedAPKSigningKeys: 515baf0c727f2afbaba8a22379a05f8f2cc98682e5beb24fb166565acc9f9c8a`
>   （项目 release 证书指纹）。
> - **发布模式**：F-Droid 用 recipe 从源码重建，与 GitHub Release 上的参考包做签名复制
>   比对；通过后**直接分发开发者签名的 APK**，不再用 F-Droid 自己的 key 重签。
>   因此 4.51 起 GitHub 版与 F-Droid 版同签名、同包名，可互相覆盖升级；旧版（≤421，
>   F-Droid key 签名）需要卸载重装一次。
> - 4.51 的 `shizako-fdroid-release.apk` 已按 recipe 的 prebuild 步骤 + Build Tools 34
>   `apksigner`（仅 v2/v3）用项目 release key 签好并上传到 GitHub Release；本地按 recipe
>   重建的未签名包与参考包字节一致。
> - 源码侧已在 main 删除多余的 `compileSdkExtension`（避免 AGP 查找不存在的
>   `platforms;android-37.2-ext0`），**下一版起 recipe 不再需要这条 sed**；4.51 的旧 tag
>   源码仍含该行，所以 4.51 配方里这条 sed 必须保留。
> - **参考包只在本地生成和签名，keystore 与口令不写入 GitHub Actions secrets**，
>   `.github/workflows/app.yml` 不参与参考包构建/签名。F-Droid 只核对 Release 上的
>   参考包字节，不关心它在哪里签名。
> - 每个版本的参考包由本地脚本一条命令完成「干净导出源码 → 按 recipe prebuild
>   处理 → `:manager:assembleRelease -Pfdroid` → Build Tools 34 apksigner 同 key
>   仅 v2/v3 签名 → 按配方 `AllowedAPKSigningKeys` 校对指纹」，输出
>   `out/fdroid/shizako-fdroid-release.apk`；加 `--upload` 再按配方 `binary` URL
>   自动定位 Release 并上传资产（见第 5 节第 4 步）。
>
> ## 历史状态（截至 2026-10-16，zako3.15）
>
> - reviewer **linsui 亲手试用后报了两个问题**：配对配不上；配对失败之后仍显示「已配对」。
>   两者都是本项目自己的 bug，已在 **zako3.15** 修掉，回复见 MR 的
>   [note 4023333516](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/50819#note_4023333516)。
> - recipe 原本 pin 在 `1f1c4f33`（versionCode 313）—— 比 3.13 的三个修复还早，
>   照它构建出来的 F-Droid 包正好带着 reviewer 碰到的那批 bug。pin 已前移到
>   `f1a8e59`（versionCode 仍是 **315**），并补写了 `MaintainerNotes`。
> - **该变体已不再声明 `REQUEST_INSTALL_PACKAGES`**（此前留着，但这个变体里没有
>   任何使用方）。做法是只做减项的 manifest 覆盖层
>   `manager/src/fdroid/AndroidManifest.xml`（`tools:node="remove"`），仅在 `-Pfdroid`
>   时由 `androidComponents` 喂给变体 —— 仍然不是 product flavor，任务名 / 产物路径 /
>   变体名都不变，recipe 一个字都不用改；GitHub 版不受影响。细节见 `变体方案.md` 第二节。
> - `tools/fdroid/com.churan.shizako.yml` 现在**与 MR 里的文件逐字一致**（按
>   `fdroid rewritemeta` 规范化，无注释），可直接整份覆盖到 fdroiddata 的 `metadata/`。
>   注意：文件里的 `commit:` 指着某次提交，那次提交自己不可能包含这份文件，
>   所以仓库这份副本相对 pin 永远差一次提交，差异只有这一行。
> - recipe 用 `gradleprops: [fdroid]` 传 `-Pfdroid`。pin 的提交必须能带这个开关构建；
>   本机验证要挂代理，因为该开关会关掉国内镜像、改走官方源：
>
>   ```
>   GRADLE_OPTS="-Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=7890" \
>     ./gradlew :manager:assembleRelease -Pfdroid --no-daemon
>   ```
> - 待办：等 linsui 在 fdroiddata 侧再触发一次流水线（fork 侧流水线一向无作业、直接 failed）；
>   可复现构建（RBS）尚未开启，需要维护者给签名指纹方面的指导。
> - GitLab 通道：`gitlab.com` 的 API **直连可用**（本机 curl 要加 `--ssl-no-revoke`），
>   不需要 7890 代理；改文件用 `PUT /projects/:id/repository/files/:path` +
>   `encoding=base64`，比 clone 整个 fdroiddata 轻得多。

## 1. 提交方式

F-Droid 不用 GitHub，走 **GitLab**：

1. 注册/登录 <https://gitlab.com>
2. Fork <https://gitlab.com/fdroid/fdroiddata>
3. 把 `com.churan.shizako.yml` 放到 fork 的 `metadata/` 目录
4. 提 Merge Request（模板会要求你自查一遍下面的清单）

## 2. 两个硬拦路虎 —— 均已解决

### 2.1 仓库里有预编译二进制 —— 已解决，且第二个已彻底消失

仓库里**没有任何预编译二进制入库**。当前 `manager/src/main/assets/` 只有两个文件：

| 文件 | 现状 |
|---|---|
| `manager/src/main/assets/rish` | 启动脚本（882 B），随源码入库 |
| `manager/src/main/assets/rish_shizuku.dex` | ✅ 未入库（`.gitignore` 忽略），由 `:shell:assemble` 构建时生成 |
| ~~`manager/src/main/assets/shizako-stub.apk`~~ | ✅ **已彻底移除（zako3.16）**：`:stub` 模块、`copyStubApk` 任务、`StubManager` 全部删除，占位包不再构建也不再打包。同时 `manager/build.gradle` 里保留了一个无条件的 `removeStubApk` 清理任务，防止旧工作区里的历史文件被重新打进 APK |

验证过：删掉盘上的生成物后重新构建，产物里仍含 `rish` / `rish_shizuku.dex`（新鲜克隆等价场景）。

### 2.2 构建环境：离线 + 国内镜像 + NDK —— 已解决

- 镜像：`settings.gradle` 检测到 `-Pfdroid` 时**自动关闭全部阿里云镜像**，
  改走 google() / mavenCentral() / gradlePluginPortal()。GitHub 版（不带参数）不变。
  依赖仓库因此**不需要** sed。
- Gradle 发行包：仓库 wrapper 指向国内镜像 `mirrors.cloud.tencent.com`（国内开发机下载快），
  recipe 用 `prebuild:` 在构建机上改回官方 `services.gradle.org` —— 构建机出网白名单
  不一定覆盖国内镜像，官方地址最稳，且不改仓库、不影响本地开发。
- 离线验证：`-Pfdroid --offline` 配置与解析通过（本机缓存热；F-Droid 构建机
  对允许源有预置/代理机制 —— 他们 metadata 里 `sudo: curl nodejs.org` 是白名单网络的旁证）。
- NDK：根 `build.gradle` 与 recipe 均为 **29.0.14206865**（一致 ✔）。
  仍需 MR 时确认 F-Droid 构建机有这一版，没有就降级并同步改两处。

## 3. 上架前还要知道的三件事

| 事项 | 影响 |
|---|---|
| **签名** | 4.51 起采用上游签名可复现构建（`binary` + `AllowedAPKSigningKeys`）：F-Droid 分发的是与 GitHub 版同一项目 release 证书签名的 APK，可互相覆盖升级。旧版（≤421，F-Droid key 签名）需要卸载重装一次。前提是参考包必须和 F-Droid 构建机重建产物字节一致，否则该版本被跳过发布 |
| **版本号规范** | `versionName` 形如 `zako4.51元旦特供`（F-Droid `-Pfdroid` 产物带 `-f` 后缀，仅供核对内容），recipe 里 `versionCode` **每次发版递增**。当前应用侧与 recipe 均为 **zako4.51元旦特供 / 451** |
| **与官方 Shizuku 的关系** | **可以共存**。两个变体都只声明自己的 authority `com.churan.shizako.shizuku`，不再声明上游 authority，因此不会与官方 Shizuku 冲突（旧版曾声明上游 authority，那时的确不能共存 —— 该行为已在 zako3.16 移除，见 `manager/build.gradle` 里 `manifestPlaceholders` 上方的注释）。F-Droid 审核若问起，按此说明：自用 authority、不占用上游任何标识 |

## 4. 审核可能追问的点（提前准备答复）

1. **为什么用自有的权限名** → 上游许可禁止 fork 使用官方 app id 与权限名（`NOTICE` 已声明）
2. **更新检查请求 api.github.com** → F-Droid 版已彻底关闭自更新与更新检查
   （`FdroidBuild.allowSelfUpdate`，设置页连入口都不显示），该问题不复存在
3. **预编译二进制的来源与构建方式** → 见 2.1，全部构建时从本仓库源码生成
4. ⚠️ **MR 时验证**：libsu（`com.github.topjohnwu.libsu`）只发布在 jitpack.io
   （Maven Central 实测 404）→ 需确认 jitpack 在构建机依赖源允许范围内；
   备选：srclibs 源码构建，或换一个 Maven Central 上的 root 库
5. ⚠️ **MR 时验证**：recipe `UpdateCheckData` 从根 build.gradle 提取的 versionName
   不带 `-f` 后缀 → 若 fdroiddata linter 报不一致，把后缀下沉进根 versionName

## 5. 常规发版流程（GitHub + F-Droid）

> 操作顺序、命令模板与安全护栏以 `md/F版发布流程.md` 为准，本节作为要点对照。

发布分为 GitHub 版和 F-Droid 版两条结果链。只生成 `-f` APK、只更新仓库
recipe，或只打开 fdroiddata MR，都不等于 F-Droid 已发布。

1. 在应用仓库更新 `versionCode` / `versionName`，把版本草稿整理进根
   `更新日志.md`，同步架构基线。
2. 先跑 Full 门禁，再单独运行 `:manager:assembleRelease -Pfdroid` 构建
   `-f` 变体。两个 release APK 都要做 `aapt2 dump badging`、`apksigner verify`
   和 SHA-256 校验。
3. 提交源码并推送 `main`，创建与根版本名相同的 tag。记下该版本对应的完整
   commit 哈希，供 fdroiddata recipe 使用。
4. 准备 F-Droid 参考包 `shizako-fdroid-release.apk`（**与 GitHub 版同一 release 签名**，
   F-Droid 验证可复现后直接原样分发它），**只在本地构建与签名**（不上传 keystore 到
   GitHub Actions secrets）：
   - 只生成到本地：`bash tools/fdroid/build-reference-apk.sh <tag>`，产物在
     `out/fdroid/shizako-fdroid-release.apk`；
   - 生成并直接上传到该版本已存在的 GitHub Release（推荐，避免漏传）：
     `GH_TOKEN=<有仓库写权限的token> bash tools/fdroid/build-reference-apk.sh <tag> --upload`
     （本机需代理时再加 `UPLOAD_PROXY=http://127.0.0.1:7890`；也可用 `GH_TOKEN_FILE`
     指定存放 token 的文件，token 不要写进命令行以外的仓库文件或日志）。
     上传目标由配方 `binary` URL 推导（`%v` = 该 tag 的 `versionName`），脚本保证：
     - 上传的 Release tag 就是 `binary` 中的 tag，且本地 `<tag>` 必须解析到有效 commit；
     - 只往**已存在**的 Release 传 `shizako-fdroid-release.apk` 资产，绝不创建 tag/Release，
       也不改 Release 标题或说明；
     - 若远端同名资产已存在且 SHA-256 相同，直接视为成功跳过（可重复执行）；内容不同
       默认报错拒绝覆盖，必须显式加 `CLOBBER=1` 才会先删旧资产再上传；
     - `DRY_RUN=1` 可只读预演（打印 Release、指纹、大小与将要执行的动作，不写远端）；
       `SKIP_BUILD=1` 可跳过 8 分钟重建，直接复用 `out/fdroid/` 已验过指纹的包重传。
   - GitHub Release 同时上传普通版 APK（本地正式签名包）。
5. 更新应用仓库的 `tools/fdroid/com.churan.shizako.yml`：保留旧版本构建项，
   在 `Builds` 顶部新增目标版本项，`commit` 填第 3 步的完整哈希，`binary` 保留模板
   `https://github.com/cr1437/Shizako/releases/download/%v/shizako-fdroid-release.apk`
   （`%v` = `versionName` = tag 名），`AllowedAPKSigningKeys` 不变，并同步
   `CurrentVersion` / `CurrentVersionCode`。只做版本相关最小改动；源码已移除
   `compileSdkExtension`，新版本 recipe 不需要那条 sed。
6. 从官方 `fdroid/fdroiddata` 的最新 `master` 建立 fork 分支，不直接复用旧
   MR 分支或旧 fork master，否则会出现历史与冲突。更新
   `metadata/com.churan.shizako.yml` 后推送分支，向官方仓库创建更新 MR。
7. MR 的验收条件是目标版本字段正确、`mergeable` 且无冲突。fork 侧流水线
   可能直接 `failed` 且没有任何 job，这是 fork CI 环境噪声，不等于 metadata
   校验失败；不要把它当作发布完成。
8. 维护者合并 MR 后，等 F-Droid 构建完成（会核对重建产物与参考包字节一致），再查询：

   ```text
   https://f-droid.org/api/v1/packages/com.churan.shizako
   ```

   只有返回的 `versionCode` 达到本次目标值，且 `versionName` 出现对应
   `-f` 版本，才能报告“F-Droid 已更新”。在此之前只能报告“已提交 MR”或
   “等待合并/构建”。

GitHub Release 和 F-Droid 是两个独立发布通道：GitHub 推送成功不代表
F-Droid 更新完成，F-Droid MR 打开也不代表应用页已经可下载新版本。

## 6. 本机构建环境备忘（给以后的会话）

> 以下为 **2026-10-17 实测可用**的环境；已随项目迁移更新过一次（见下方「已过期」）。

- **仓库位置**：`E:\DeepSeek Work\Shizako-KernelSU-UI-Desktop-20261001`
  （全 ASCII，只含一个空格 —— 实测可直接构建，无需 junction）。
- **环境变量**（构建前设置，缺一不可）：
  - `JAVA_HOME = E:\DeepSeek Work\_tools\sdk\jdk\jdk-21.0.2`
    —— **必须 JDK 21**：根 `build.gradle` 是 `VERSION_21`、`manager` 是 `jvmTarget = "21"`，
    仓库未声明 toolchain，Gradle 直接用 `JAVA_HOME`。用 JDK 8/17 会在编译阶段失败。
  - `GRADLE_USER_HOME = E:\DeepSeek Work\_tools\gradle-home`
    —— 依赖缓存与 wrapper 发行包都在这里（**不在** `~/.gradle`）。
- **Android SDK**：`E:\DeepSeek Work\_tools\sdk`（写在 `local.properties` 的 `sdk.dir`）。
- **代理**：GitHub 相关操作走 `127.0.0.1:7890`；Gradle 访问官方仓库时需显式给 JVM 传代理
  （系统代理只有 PowerShell/WinINET 用，Java 不读）：
  ```
  -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=7890 -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=7890
  ```
  本地依赖已齐全时可加 `--offline` 跳过网络。
- **切换变体时给 `-Pkotlin.incremental=false`**：`-Pfdroid` 翻转 BuildConfig 常量
  触发 K2 增量重编，会出现一批「同模块兄弟类 Unresolved」的幽灵报错
  （报错位置漂移、import 行起头）→ 见到这个形态先怀疑增量缓存，加参数重跑，
  或删 `manager/build/kotlin` + 杀 Kotlin daemon。
- **签名**：`signing.properties` 在仓库根（被 gitignore）。注意 `signing.gradle` 是
  `apply from` 在 **`manager/build.gradle` 末尾**，所以 `file(...)` 相对 **`manager/`** 解析，
  写 `../shizako.jks` 指向仓库根的 `shizako.jks` 才对。**该文件读不到时 `signing.gradle`
  会静默回落到 debug 签名** —— 发版前务必用 `apksigner verify --print-certs` 核对指纹。
- **发版构建 GitHub 版时记得**：AGP 会清掉同变体旧产物，两个包不会同时留在
  `manager/build/outputs/apk/release/`；需要保留就及时把产物拷进 `out/apk/`
  （`:manager:assembleRelease` 的 `doLast` 也会自动往 `out/apk/` 拷一份）。

### 已过期，不要照抄

- ~~必须经 ASCII junction `E:\build\Shizako-KernelSU-UI` 构建~~ —— 那是项目还在
  `E:\工作区\Shizako-KernelSU-UI`（**中文路径**）时的事；项目已迁到上面那个 ASCII 路径，
  junction 与 `android.overridePathCheck` 都不再需要。
- ~~`JAVA_HOME=E:\jdk21`、`GRADLE_USER_HOME=E:\gh`、`-Djava.io.tmpdir=E:/tmp`~~ ——
  这些是旧机器的路径。另外 `E:/tmp` 这种绝对临时目录**绝对不要**写进被跟踪的
  `gradle.properties`（CI 与 F-Droid 构建机是 Linux，会秒挂，见该文件注释）。
