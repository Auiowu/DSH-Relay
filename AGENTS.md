# AGENTS.md — DSH Relay（手机端）

本文件适用于 `DSH Relay` 仓库（GitHub 仓库 `Auiowu/DSH-Relay`）。工作区根目录的 `AGENTS.md` 与全局 `~/.dsh/AGENTS.md` 同时有效；发生冲突时，优先级为：用户当轮明确要求 > 全局规则 > 工作区根 `AGENTS.md` > 本文件。

## 先读什么

1. [`README.md`](README.md)
2. [`docs/AI_ONBOARDING.md`](docs/AI_ONBOARDING.md)
3. [`docs/DECISIONS.md`](docs/DECISIONS.md)
4. [`docs/PROJECT_STRUCTURE.md`](docs/PROJECT_STRUCTURE.md)
5. [`docs/TESTING.md`](docs/TESTING.md)、[`docs/CONTRIBUTING.md`](docs/CONTRIBUTING.md)
6. 涉及架构或安全时再读 [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)、[`docs/PRODUCT.md`](docs/PRODUCT.md)、[`docs/SECURITY.md`](docs/SECURITY.md)

## 子代理与任务分派（硬性要求）

- **不要自己直接做事。** 收到任务先分析、拆解成可独立验收的子任务，再分派给子代理或智能体团队执行；根代理负责拆解、分派、整合、复核与对用户负责。
- **按任务难易设置模型与思考强度。** 机械、范围明确的简单任务使用较低思考强度；涉及架构、安全、协议、跨仓库协调或复杂排障的任务使用较高思考强度；分派时明确所用模型与思考强度（或写明无法选择的实际可用选项）。
- **子代理数量不限。** 在不重叠的写入范围和可并行时尽量同时分派；有依赖的任务写清前置产物。每个任务说明包含目标、写入范围、必要上下文、验收标准，以及 `Timeline: tree=<id>; tasks=<ids>`。
- **返工先定位归属。** 出现问题或验收不通过时，先判断属于哪一部分、由哪个子代理负责，优先把修改派回原负责子代理，并附上具体失败证据与复核标准；不要默认自己重做或另起新代理覆盖。
- **复用子代理。** 子代理完成后不要丢弃；同一模块的后续修改、补充和返工优先通过消息继续交给原负责子代理，以复用上下文、提高缓存命中并节省预算。只有原代理不可用、确需全新独立视角或写入范围冲突时才新建子代理。

## 当前阶段硬约束（正式制作阶段，2027-01-01 起）

- **正式制作阶段已开始，首版 Android 切片已合并，真机首轮验收已完成。** 用户于 2027-01-01 确认 Android 首发、局域网直连并授权按 [`docs/DECISIONS.md`](docs/DECISIONS.md) 的已接受决定制作。工程地基（PR #1）、协议与数据核心（PR #2）、Compose 界面（PR #3）已合并到 `main`；真机首轮验收发现的 D1–D5 缺陷修复已合并（PR #7 `0598af7`、PR #8 `070b051`、PR #9 `82a4a44`，当前 `main` = `82a4a44`）。真机（Redmi K70 至尊版，Android 17/API 37）用测试用本地模拟中继完成配对、列表、详情、发送/流式/取消、三弹层、主题、重启保持与断开并忘记，并用真实 DSH 中已授权安装的插件 v0.1.0-preview.3 做只读联调（配对/真实任务/历史/工具卡/模型推理档位/项目/撤销）。**未验证**：真实 DSH 的写操作（发送/取消/改真实会话设置）、真实 DSH 上的 D1 自动滚动（仅模拟中继复测）、弱网/断网长时重连、进程被杀恢复、横屏、字体缩放、加载更早到底、工具卡展开、空剪贴板、推送；无崩溃/ANR 记录。首版仍不得写成“已正式发布”或“全部已验证”；D6 仍待定。
- **未经用户授权，不得把插件安装或启用到用户现有 DSH profile，不得修改用户 profile 或配置。** 安装/启用只通过正式路径进行；不得提交密钥、令牌、`.env`、签名文件、`node_modules`、构建产物或本地绝对路径。
- **没有实际运行和验证过的内容，不写成“已实现”“可用”“已验证”。** 代码合入可写“已实现（合入 `main`；自动化测试覆盖）”，并同时标明真机、端到端等未验证项。状态词统一使用：`已确认`、`待定`、`提案`、`进行中`、`已完成`、`已验证`、`草案`、`计划`；决策用 `已接受` / `待定` / `已废弃` / `被替代`；安全要求用 `计划` / `进行中` / `已验证`。
- **代码、测试与 CI 结果以本仓库 PR、GitHub Actions 与 `main` 上代码为准。** 文档不编造测试结果、提交哈希或 PR 号；未验证项必须明确标出。
- **路径隐私（硬性要求）。** 提交信息、PR 描述与文档中不得出现本机绝对路径、用户名、本机 worktree 或工具路径；一律使用仓库相对路径、GitHub 链接或占位符（`<repo>`、`<worktree>`、`<android-env>`）。
- **许可证与分发渠道（D6）仍待定**，不得写成已定，也不得替用户决定；仓库当前没有正式签名、正式发布包或分发渠道。CI（Android CI）产出 debug APK artifact；`Release Android` 工作流在 `v*` tag push 时创建草稿 GitHub pre-release（仅 debug 构建，tag 路径未实测），手动触发只产出 artifact。

## 首版工程事实（Android）

- **技术栈与版本**以 `gradle/libs.versions.toml`、`build.gradle.kts` 与 `gradle/wrapper/gradle-wrapper.properties` 为准：Kotlin 2.1.21、AGP 8.9.2、Gradle 8.11.1、KSP 2.1.21-2.0.1、Compose BOM 2025.05.01、compileSdk/targetSdk 35、minSdk 26、JDK 17；应用包名 `com.dshrelay.app`。未使用 Hilt/Koin/Retrofit。
- **模块与依赖方向**：`:app`（Compose UI、ViewModel、主题 token、资源）→ `:core:data`（配对、TLS pin、REST/WS、事件投影、Room、Keystore 令牌）→ `:core:protocol`（协议 DTO、PairingUri 严格解析、证书指纹、SettingsPatch、协议常量）。
- **协议权威**在插件仓库 `protocol/` 目录（v1 与 P1–P10 澄清，见 <https://github.com/Auiowu/dsh-plugin-relay/tree/main/protocol>）；本仓库只实现并 vendor fixtures/schema 做契约测试，vendor 来源、提交哈希与同步方式见 [`core/protocol/PROTOCOL_VENDOR.md`](core/protocol/PROTOCOL_VENDOR.md)。
- **构建与测试**（在仓库根目录；需要 JDK 17 与 Android SDK platform 35 / build-tools 35.0.0；Windows 用 `gradlew.bat`）：

  ```bash
  ./gradlew --no-daemon :core:protocol:test :core:data:testDebugUnitTest :app:testDebugUnitTest :core:data:lintDebug :app:lintDebug :core:data:assembleDebug :app:assembleDebug
  ```

  当前自动化测试 192 项（`:core:protocol` 47 + `:core:data` 71 + `:app` 74），lint 0 errors，`assembleDebug` 成功；真机首轮验收见 [`docs/TESTING.md`](docs/TESTING.md)。

  `assembleDebug` 产出 `app/build/outputs/apk/debug/app-debug.apk`；APK 只作为 CI Actions 工件，不提交仓库。当前没有 release 签名配置；发布侧只有 `Release Android` 草稿工作流（`.github/workflows/release.yml`，仅 debug 构建）：`v*` tag push 或手动 `workflow_dispatch` 触发，手动触发只构建并上传 artifact，`v*` tag 才创建草稿 GitHub pre-release；真实 tag 路径未实测；D6 分发仍待定。

## 并行开发与 PR 流程（2027-01-01 起）

- **按模块拆分子代理并行。** 模块之间写入范围不得重叠；有依赖的任务写清前置产物与接口；每个任务说明包含所属仓库、模块分支、写入范围、验收标准与 `Timeline: tree=<id>; tasks=<ids>`。
- **模块独立分支与 worktree。** 每个模块从仓库最新 `main` 建立独立分支，在独立的 `<worktree>` 中开发；不在 `main` 或共享主工作树直接开发。
- **PR 到 `main`。** 模块完成并自测后，推送模块分支到 `Auiowu/DSH-Relay` 并向 `main` 提 PR；PR 描述写清目标、改动文件、验证命令与结果、未验证项及 `Timeline: tree=<id>; tasks=<ids>`，不写本机路径。
- **独立评审与 CI 门禁。** 每个 PR 必须由独立于作者的评审子代理审查（改动范围、规则符合性、路径隐私、测试与 CI 证据），并且 Android CI（`strict`）通过后才能合并；作者不得自行合并。评审不通过时按“返工先定位归属”回派原负责子代理。
- **CI 门禁内容**（`.github/workflows/android.yml`，触发 `pull_request` 到 `main`、`push` 到 `main`、`workflow_dispatch`）：执行 `:core:protocol:test`、`:core:data:testDebugUnitTest`、`:app:testDebugUnitTest`、`:core:data:lintDebug`、`:app:lintDebug`、`:core:data:assembleDebug`、`:app:assembleDebug`，并上传 `dsh-relay-debug-apk` artifact（保留 14 天）。
- **草稿发布工作流**（`.github/workflows/release.yml`，name `Release Android`，触发 `push` tag `v*` 与 `workflow_dispatch`）：build job 运行同一组单测/lint/assembleDebug，将 `app-debug.apk` 重命名为 `dsh-relay-<tag 或 7 位 short sha>-debug.apk` 并上传 artifact `dsh-relay-debug-apk`（保留 14 天）；`release` job 仅在 `push` 且 `ref_type == tag`、`refs/tags/v*` 时运行，用 `gh` 创建**草稿** pre-release（`--draft --prerelease --generate-notes`，同 tag 已存在 Release 则拒绝覆盖）。手动触发或普通 push 不创建 Release。未配置签名密钥/正式签名；真实 `v*` tag 路径未实测（2027-01-01 仅冒烟了手动触发）。
- **保护 `main`。** 不直接推送 `main`，不 force push 共享分支，不绕过失败的 hook 或必需检查。CI 产出的 APK 等构建产物作为 Actions 工件，不提交进仓库；是否/如何分发按 D6（待定）。
- **只暂存本次改动的文件**，禁止 `git add -A`；不提交构建产物、缓存、IDE 配置、密钥或本地绝对路径。

## 安全红线

- **设备令牌**只存 Android Keystore：`KeystoreTokenVault` 用不可导出的 AES-256-GCM 密钥加密，应用私有 SharedPreferences 仅保存 Base64 IV 与密文；不写入明文偏好、剪贴板、日志、崩溃报告或分析事件。
- **传输**只用 HTTPS/WSS，禁止明文（`usesCleartextTraffic=false`）。TLS 仅信任配对 URI 中指纹（叶证书 DER SHA-256）完全匹配的证书，不咨询系统 CA、无回退；`HostnameVerifier` 同样以指纹校验替换系统主机名校验；使用 OkHttp `MODERN_TLS`。不提供“忽略证书错误”的开关。
- **配对与认证**：`dshrelay://pair?...` 参数一律视为不可信输入，由 `PairingUri` 严格校验；令牌不放 URL/query，只放 `Authorization: Bearer` 请求头；所有请求带 `X-DSH-Relay-Protocol: 1`；配对失败与撤销清理必须按协议语义处理（401/4401/4403 清凭据，4426 提示升级，4408 退避重连）。
- **备份排除**：`allowBackup=false`、`fullBackupContent=false`，`dataExtractionRules` 排除 cloud-backup 与 device-transfer 的全部域。
- **权限最小化**：当前仅声明 `INTERNET`（`:app`）与 `ACCESS_NETWORK_STATE`（`:core:data`）；不申请相机、通知、生物识别等无关权限。新增权限需先更新 [`docs/SECURITY.md`](docs/SECURITY.md) 与 [`docs/PRODUCT.md`](docs/PRODUCT.md)。
- **不提交**签名密钥、keystore、`keystore.properties`、`.env`、真实令牌、配对码或任何真实凭据；不把插件端或中继服务端代码复制进本仓库。
- **安全条目只在验证后改状态**：只有带自动化测试、CI 或真机证据的条目才可写“已验证”，并在 [`docs/SECURITY.md`](docs/SECURITY.md) 与 [`docs/TESTING.md`](docs/TESTING.md) 标注证据；真机配对 token 经 Keystore 保存并重启恢复、TLS pin 握手与撤销已在首轮验收通过，但 Keystore 密钥失效/轮换、证书不匹配/轮换、真实 DSH 写路径、弱网/进程被杀等尚未验证，必须保持“计划/进行中/未验证”。

## 手机端工程规则（Android 首版适用）

- **版本集中管理**：依赖版本只写在 `gradle/libs.versions.toml`；新增依赖说明用途、维护状态、许可证与安全影响；不引入来源不明或停止维护且无替代的依赖。
- **模块契约**：UI 只通过 `com.dshrelay.core.data` 的公开契约（`RelayRepository`、`ConnectionState`、`Session`、`RelayOptions`、`TimelineItem`、`SessionDetail` 等）访问数据层；协议权威在插件仓库，契约变更先合并插件仓库 PR，再在本仓库单独 PR 更新 vendor 快照与提交哈希（不得反向要求插件适配）。
- **测试要求**：新行为补单测；协议与投影逻辑用纯 JVM 测试；网络层用 `MockWebServer` + `okhttp-tls` 自签证书；Android Keystore、Room 真机行为、Compose 实际渲染/截图、真机交互必须真机或模拟器验证，单元测试不能替代。
- **生成物**：不提交 `build/`、`.gradle/`、`local.properties`、`*.apk` 等；debug APK 由 CI artifact 提供。
- **能力降级**：模型/推理等级/团队协作等设置由服务端 `options` 与 `session settings` 决定；不支持时置灰或提示，不呈现假数据。当前首版不包含语音输入、附件、推送、新建/删除会话、QR 扫码与手工 host/port 输入。
- **后台与恢复**：代码已实现连接监督、退避重连、心跳、resync 与前台恢复逻辑；真机已验收应用重启后配对恢复与主题保持，但 HyperOS 后台/前台切换、弱网/断网长时重连、进程被杀恢复尚未验证，文档必须如实标注。
- **适配与可访问性**：已实现浅色/深色/跟随系统主题（真机首轮验收通过）、系统字体与部分可访问性标签；横屏、系统字体缩放、IME 键盘 insets、412×916 与空闲状态尚未验收。
- **状态诚实**：设计稿、PR 描述与测试桩结果不能冒充真机运行结果；未验证项写“未验证”。

## 文档维护

- 语言：面向用户的文档用简体中文；命令、代码、路径、专有名词保留原文。
- 日期统一 `YYYY-MM-DD`；仓库内链接用相对路径；外部事实注明来源（PR、Actions run、代码路径或插件仓库链接）。
- 实现、范围、架构、安全或测试状态变化时，同步更新 [`docs/DECISIONS.md`](docs/DECISIONS.md)、[`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)、[`docs/PRODUCT.md`](docs/PRODUCT.md)、[`docs/ROADMAP.md`](docs/ROADMAP.md)、[`docs/SECURITY.md`](docs/SECURITY.md)、[`docs/TESTING.md`](docs/TESTING.md)、[`docs/PROJECT_STRUCTURE.md`](docs/PROJECT_STRUCTURE.md) 与 [`CHANGELOG.md`](CHANGELOG.md) 中受影响的部分。
- 截图、草稿、一次性脚本与调研资料不放进本仓库；稳定且属于交付物的素材才进入本仓库文档资源。文档中不写仓库外临时目录的绝对路径。
- 涉及工作区级决定时同步工作区根 `DECISIONS.md`（工作区根不是本仓库，不在此提交）。

## 目录边界

- 只改本仓库文件；需要改插件端或工作区文档时单独处理，不在本仓库复制另一仓库的内容；跨仓库改动分别在对应仓库提交并提 PR。
- 不要在外层工作区或其他目录误执行 `git init`；本目录已是独立仓库。外层工作区不是 Git 仓库，不在那里提交。

## Git 与交付约定

- 只 `git add` 本模块写入范围内的文件，禁止 `git add -A`；每个模块在各自分支提交一次。
- 提交 message：首行 `<type>: <本轮目标>`，空行后分条说明哪个文件、改了什么、为什么。类型用 `docs` / `feat` / `fix` / `test` / `refactor` / `security` / `chore`。
- 提交身份使用 GitHub noreply 身份（`156492935+Auiowu@users.noreply.github.com`）；不更改 git 身份配置。提交信息、PR 描述与文档不得出现本机绝对路径、用户名或 worktree 绝对位置。
- 不提交构建产物、依赖缓存、密钥、`.env`、日志或本地绝对路径；是否 push 与发布按当轮要求及上述 PR 流程执行。
- 不绕过失败的 hook；不改写已推送的共享历史；不直接推 `main`。
- 收工前检查：改动范围符合写入范围、文档/代码一致、测试与证据真实、无敏感信息与本地路径、相对链接可解析、`git status` 只包含预期改动。
