# 贡献指南

> 更新日期：2027-01-01  
> 当前阶段：正式制作阶段；首版 Android 已合入 `main`。贡献需遵循模块分支、PR、独立评审与 Android CI 门禁。

## 开始前

1. 阅读 [`../README.md`](../README.md)、[`../AGENTS.md`](../AGENTS.md)、[`AI_ONBOARDING.md`](AI_ONBOARDING.md)、[`DECISIONS.md`](DECISIONS.md)。
2. 涉及结构改动先看 [`PROJECT_STRUCTURE.md`](PROJECT_STRUCTURE.md)；涉及架构、范围或安全改动先确认 [`DECISIONS.md`](DECISIONS.md) 是否有对应决定，必要时先更新决策记录。
3. 只改写入范围内的文件；跨仓库改动分别在对应仓库提交并提 PR。

## 环境与常用命令

环境：JDK 17、Android SDK platform 35、build-tools 35.0.0；Gradle 由仓库 wrapper 固定（8.11.1）。本地 SDK 路径写 `local.properties`（不提交）。

```bash
# 仓库根目录；Windows 用 gradlew.bat
./gradlew --no-daemon \
  :core:protocol:test :core:data:testDebugUnitTest :app:testDebugUnitTest \
  :core:data:lintDebug :app:lintDebug :core:data:assembleDebug :app:assembleDebug
```

- debug APK：`app/build/outputs/apk/debug/app-debug.apk`；CI 同时上传 `dsh-relay-debug-apk` artifact（保留 14 天）。
- **Release Android**（[`../.github/workflows/release.yml`](../.github/workflows/release.yml)，触发 `v*` tag 与 `workflow_dispatch`）：手动触发只构建并上传 debug APK artifact，不创建 Release；仅 `v*` tag push 时 `release` job 用 `gh` 创建**草稿** GitHub pre-release（`--draft --prerelease --generate-notes`，标题 `DSH Relay <tag> (debug build)`，同 tag 已有 Release 则拒绝覆盖）。真实 tag 路径未实测；2027-01-01 仅手动冒烟 run 53105867676 success（Draft 被跳过、未创建 Release）。
- 当前无 release 签名与正式分发（D6 待定）；不要自行引入签名配置或提交签名材料。

## 文档与决策

- 文档用简体中文，结论先行，日期用 `YYYY-MM-DD`，仓库内链接用相对路径，外部事实注明来源（PR、Actions run、代码路径或插件仓库链接）。
- 改变范围、架构、交互或安全要求时，先更新决策记录（工作区级或本仓库级），再改设计与计划文档。
- 不编造命令、版本、测试结果、PR 号或提交哈希；未验证项必须明确标出，不能写成已验证。
- 不在仓库放临时脚本、草稿、截图或日志；它们放工作区临时区，且文档/PR 中不写其绝对路径。
- 新增/移动/删除文件或目录时更新 [`PROJECT_STRUCTURE.md`](PROJECT_STRUCTURE.md)；用户可见变化更新 [`../CHANGELOG.md`](../CHANGELOG.md)；接口或数据流变化更新 [`ARCHITECTURE.md`](ARCHITECTURE.md)；安全变化更新 [`SECURITY.md`](SECURITY.md)；测试/证据变化更新 [`TESTING.md`](TESTING.md)。

## 分支、提交与 PR

- 从最新 `main` 建立独立分支，在独立 worktree 中开发；不在 `main` 或共享主工作树直接开发。
- 提交信息首行 `<type>: <本轮目标>`，类型用 `docs`、`feat`、`fix`、`test`、`refactor`、`security`、`chore`；空行后分条说明改了哪些文件、为什么。
- 只暂存本次改动的文件，不 `git add -A`；不提交 `build/`、依赖缓存、IDE 本地配置、APK/AAB 或凭据。
- 提交身份使用 GitHub noreply 身份（`156492935+Auiowu@users.noreply.github.com`）；不更改 git 身份配置。
- 推送模块分支并向 `main` 提 PR；PR 描述写清目标、改动文件、验证命令与结果、未验证项及 `Timeline: tree=<id>; tasks=<ids>`。
- 每个 PR 需独立于作者的评审者审查，并且 Android CI 通过后才能合并；作者不得自行合并。评审不通过时由原负责子代理修改。
- `main` 受保护：不直接推送、不 force push、不绕过失败的 hook 或必需检查。

## 隐私路径规则（硬性）

- 文档、提交信息、PR 描述、代码与测试注释中不得出现本机绝对路径（如 Windows 盘符路径、用户目录路径）、用户名、本机 worktree 路径或工具路径。
- 使用仓库相对路径、GitHub 链接或占位符（如 `<repo>`、`<worktree>`、`<android-env>`）；示例使用 `example.com`、`<placeholder>`、`127.0.0.1` 等不可用占位值。
- 合并前评审必须检查路径隐私。

## 代码与测试要求

- 新行为补测试；修复缺陷先补能复现的测试（可行时）。协议、投影、网络逻辑用 JVM 单测（JUnit 4；网络用 MockWebServer/okhttp-tls）；UI 逻辑由 ViewModel 单测覆盖。
- 协议权威在插件仓库 `protocol/`；App 侧只按 v1 实现并 vendor fixtures，不另立权威；更新 vendor 需单独 PR 并更新 [`../core/protocol/PROTOCOL_VENDOR.md`](../core/protocol/PROTOCOL_VENDOR.md) 的来源与提交哈希。
- 依赖版本只写在 `gradle/libs.versions.toml`；新增依赖说明用途、维护状态、许可证与安全影响。
- 平台权限变化（通知、相机、生物识别等）同步更新 [`SECURITY.md`](SECURITY.md)、[`PRODUCT.md`](PRODUCT.md) 与用户可见说明；当前首版仅 `INTERNET` 与 `ACCESS_NETWORK_STATE`。
- 能力降级：服务端不支持的模型/推理/团队设置要置灰或提示，不展示不可用入口；不伪造未实现能力。
- 涉及真机/模拟器行为（Android Keystore、Room、Compose 渲染、IME、HyperOS 后台、局域网端到端）的改动必须说明未验证项，必要时附脱敏运行截图/日志到工作区证据区。

## 不要提交的内容

- 签名密钥库（`*.jks`、`*.keystore`）、`keystore.properties`、证书私钥、`*.p12`、provisioning profile、商店/推送服务账号 JSON。
- `.env`、真实令牌、配对码、服务器地址里的内网敏感信息、崩溃日志或含隐私的截图。
- 构建产物（`*.apk`、`*.aab` 等）、`build/`、`.gradle/`、缓存、`local.properties`、IDE 本地配置与绝对路径。
- 本仓库不提交插件端或中继服务端代码。

## 验证证据

- 按 [`TESTING.md`](TESTING.md) 执行并记录：执行的命令、结果、设备/系统/工具链版本、未验证项。
- 没有真机或模拟器运行证据的内容不能写“已验证”；未测设备或场景明确标注。
- CI 结论以 GitHub Actions 实际运行为准；评审者核对改动范围、规则符合性、路径隐私、测试与 CI 证据。

## 发布（D6 确定后细化）

- 许可证与分发渠道尚未确定（D6 待定）。发布前需确认：版本号与 CHANGELOG、release 签名与构建、分发渠道、安装包校验信息、已知限制。
- 当前不提供正式签名安装包；Android CI 的 debug APK 是开发工件。`Release Android` 草稿工作流在 `v*` tag push 时会创建草稿 pre-release（仅 debug 构建，非正式发布）；该 tag 路径尚未实测，手动 `workflow_dispatch` 只出 artifact。草稿 Release 仍需人工检查后再决定是否发布，不得视为已验证或已发布。

## 安全与敏感信息

- 发现安全问题时不要在公开 Issue 放利用细节或真实凭据；通过仓库的私密漏洞报告渠道联系维护者（若未启用，先私下联系仓库所有者）。

## 许可证

尚未选定（D6 待定）。许可证确定前，贡献内容默认随仓库由所有者保留全部权利；许可证确定后会在此说明。
