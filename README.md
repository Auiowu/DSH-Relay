# DSH Relay

> 连接远程电脑上 DeepSeek Harness（DSH）的 Android 手机 APP。

## 状态

- **阶段**：正式制作阶段（2027-01-01 起）。首版 Android 切片已实现并合并到 `main`：工程地基（PR #1）、协议与数据核心（PR #2，`19ba8bd`）、Compose 界面与交互（PR #3，`7183911`）；真机首轮验收与 D1–D5 修复已合并（PR #7 `0598af7`、PR #8 `070b051`、PR #9 `82a4a44`，当前 `main` = `82a4a44`）。
- **实现**：`:core:protocol` + `:core:data` + `:app` 三个模块可构建；自动化测试 **192 项**通过（`core:protocol` 47 + `core:data` 71 + `app` 74），lint 0 errors，`assembleDebug` 成功，Android CI 通过（详见 [`docs/TESTING.md`](docs/TESTING.md)）。
- **真机验证**：2027-01-01 在真机（Redmi K70 至尊版 2407FRK8EC，Android 17/API 37，1220×2712，520dpi）通过 USB adb 安装修复版 debug APK 完成首轮验收：使用测试用本地模拟中继跑通配对、任务列表、详情、发送/流式/取消、模型/推理/团队三弹层、项目/我的、浅色/深色/跟随系统、重启保持、断开并忘记；并用真实 DSH 中已授权安装的插件 **v0.1.0-preview.3** 做只读联调（配对、真实任务列表与历史、Markdown/工具卡、真实模型/推理档位、项目工作区、撤销配对）。冷启动约 537ms、总 PSS 约 158MB，无崩溃/ANR。
- **未验证 / 未发布**：真实 DSH 的写操作（发送消息、取消、修改真实会话设置）因只读限制未验证；真实 DSH 上的 D1 自动滚动仅在模拟中继复测；横屏、系统字体缩放、弱网/断网长时间重连、加载更早到底、工具卡展开、空剪贴板、推送等未测。没有 release 签名、正式安装包或分发渠道；许可证与分发方式（D6）仍**待定**。详见[未验证与已知限制](#未验证与已知限制)。
- **插件预览版**：当前有效的预发布为 **v0.1.0-preview.3**（[插件仓库 Releases](https://github.com/Auiowu/dsh-plugin-relay/releases)）；preview.1（ESM 动态 require 问题）与 preview.2（多网卡默认 host 误选虚拟网卡）已作废。

## 定位

- 安装在 Android 手机上，配合插件仓库 [Auiowu/dsh-plugin-relay](https://github.com/Auiowu/dsh-plugin-relay) 连接并操作同一局域网内电脑上的 DSH。
- 首版只做**局域网直连**：手机通过 HTTPS/WSS 直连插件监听的端口（默认 `48765`），不经过中继服务器。
- 不包含插件端代码，不直接访问远程电脑文件系统，不绕过 DSH 的权限与审批。
- 协议权威在插件仓库 [`protocol/`](https://github.com/Auiowu/dsh-plugin-relay/tree/main/protocol)（v1 与 P1–P10 澄清）；本仓库按版本实现并 vendor fixtures/schema 做契约测试（见 [`core/protocol/PROTOCOL_VENDOR.md`](core/protocol/PROTOCOL_VENDOR.md)）。

## 架构总览

```text
手机（Android · Kotlin + Jetpack Compose）
  :app（Compose UI / ViewModel / 主题 token）
    └─ :core:data（RelayRepository、TLS pin、REST/WS、事件投影、Room、Keystore 令牌）
         └─ :core:protocol（协议 DTO、PairingUri、证书指纹、SettingsPatch）
                │
                │ 同一局域网：HTTPS（REST）+ WSS（事件流），默认端口 48765
                │ 自签 TLS + 配对 URI 中的证书指纹 pin；Bearer 设备令牌
                ▼
远程电脑
  └─ DSH 插件 dsh-plugin-relay（协议服务端）
       └─ DeepSeek Harness
```

- 传输：HTTPS/WSS 同端口；令牌只放 `Authorization: Bearer` 请求头，不放 URL；所有请求带 `X-DSH-Relay-Protocol: 1`。
- 实时：WebSocket 首帧 `hello`，应用层心跳 20 s ping / 10 s pong 超时，断线指数退避重连，重连与 `resync_required` 时先取 `snapshot` 再订阅。
- 数据：事件按 `seq` 严格连续投影，重复丢弃、缺洞触发快照重同步、未知事件消费 `seq` 不崩溃；Room（WAL）持久化配对信息、会话、工作区、事件与设置。
- 详细设计见 [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)，安全边界见 [`docs/SECURITY.md`](docs/SECURITY.md)。

## 仓库结构

| 路径 | 职责 |
| --- | --- |
| `app/` | Android 应用：Compose UI、ViewModel、配对页、三 Tab 主界面、会话详情与输入增强、主题 token、图标与启动图标、Manifest |
| `core/protocol/` | 纯 Kotlin/JVM 协议模块：DTO、`PairingUri` 严格解析、证书指纹（SHA-256 + 常量时间比较）、`SettingsPatch`（区分字段缺失与 `null`）、协议常量；测试资源为 vendor 的 fixtures/schema |
| `core/data/` | Android 库：`RelayRepository` 契约与默认实现、`PinnedTls`、`HttpRelayApi`、`RelayWsClient`、`SessionProjection`、Room 存储、`KeystoreTokenVault` |
| `gradle/`、`gradlew`、`gradlew.bat` | Gradle wrapper 与版本目录（`gradle/libs.versions.toml`） |
| `.github/workflows/android.yml` | Android CI：测试、lint、assembleDebug、上传 debug APK artifact |
| `.github/workflows/release.yml` | Release Android：手动触发或 `v*` tag 触发；构建 debug APK artifact，`v*` tag 时创建草稿 GitHub pre-release |
| `docs/` | 项目文档（决策、架构、产品、路线图、安全、测试、结构、上手、贡献） |

完整逐项清单见 [`docs/PROJECT_STRUCTURE.md`](docs/PROJECT_STRUCTURE.md)。

## 功能清单（首版已实现）

以下能力已合入 `main` 并有自动化测试/CI 覆盖；真机首轮验收（2027-01-01）覆盖了主要界面与模拟中继全流程，但标注“未验证”的部分不能视为已通过真机验收。

| 能力 | 实现状态 |
| --- | --- |
| 配对 | 粘贴 `dshrelay://pair?...` 配对 URI + 设备名（默认 `Build.MODEL`，空则 `Android`）；严格解析校验，失败映射为中文提示；不提供手工 host/port 输入 |
| 连接与状态 | 配对后建立 TLS pin 的 HTTPS/WSS 连接；显示连接中/已连接/重连中/离线错误；手动重试与刷新；401/4401/4403 清理凭据，4426 提示升级，4408 退避重连 |
| 任务 Tab | 已有会话列表（按更新时间倒序、标题、运行状态、预览、工作区、相对时间、空/加载/错误状态、刷新）；**不新建会话** |
| 项目 Tab | 工作区列表（会话数统计）+ 刷新；**不新建项目** |
| 我的 Tab | 服务器/设备/连接信息，主题（浅色/深色/跟随系统，持久化），“断开并忘记”（确认后 `revokeAndForget`），关于 |
| 会话详情 | 顶栏、连接横幅、消息气泡、基础 Markdown-lite、工具活动折叠卡、流式输出、加载更早、运行中“停止”、自动跟随底部、错误重试 |
| 输入增强 | 折叠 56 dp / 展开 132 dp 输入卡；发送（乐观消息 + 幂等 `clientMessageId`，失败保留草稿）；模型/推理等级/团队协作三行选择器（数据来自服务端 `options` 与 `session settings`）；不支持时置灰并提示 |
| 安全配置 | `usesCleartextTraffic=false`、`allowBackup=false`、`dataExtractionRules` 排除备份/迁移；权限仅 `INTERNET` + `ACCESS_NETWORK_STATE`；Android Keystore AES-256-GCM 保护令牌 |
| 资源 | 自适应启动图标与 24 个 VectorDrawable 图标；浅/深主题 token |

### 与设计稿的偏差 / 首版未做

- 任务 Tab 是已有会话列表而非“空首页 + 输入条”（数据层没有新建会话能力）；头部为品牌圆标 + 刷新，替代设计稿的菜单钮。
- 项目页仅工作区列表 + 刷新（没有新建项目）；“我的”页为信息卡/主题/断开并忘记/关于，未复刻旧设计中的 5 行占位菜单。
- 字体使用系统字体，未内嵌 Inter / Noto Sans SC。
- 仅支持粘贴 pairing URI，未做手工 host/port/指纹/配对码输入与 QR 扫码。
- 未做语音输入、附件/图片上传、通知推送、新建/删除会话；模型/推理选项来自服务端 `options`，不是 Figma 示例硬编码。
- 设计阶段的 Figma 规范来源与实现偏差以本节和 [`docs/PRODUCT.md`](docs/PRODUCT.md) 为准。

## 构建、测试与安装

环境要求：JDK 17、Android SDK platform 35、build-tools 35.0.0；Gradle 由 wrapper 固定为 8.11.1。本地 SDK 路径写在 `local.properties`（不提交）。

```bash
# 单元测试 + lint + 构建 debug APK（在仓库根目录；Windows 用 gradlew.bat）
./gradlew --no-daemon :core:protocol:test :core:data:testDebugUnitTest :app:testDebugUnitTest :core:data:lintDebug :app:lintDebug :core:data:assembleDebug :app:assembleDebug
```

- debug APK 输出：`app/build/outputs/apk/debug/app-debug.apk`。这是 **debug 构建**，供开发与本机安装验证；未配置 release 签名，不用于正式分发。
- CI（`.github/workflows/android.yml`）在 PR、`main` push 与手动触发时运行同一组任务，并上传 `dsh-relay-debug-apk` artifact（保留 14 天）；可在对应 Actions run 下载。
- **草稿发布工作流**（[`.github/workflows/release.yml`](.github/workflows/release.yml)，name `Release Android`）：触发 `push` tag `v*` 与 `workflow_dispatch`。build job 运行同一组测试/lint/`assembleDebug`，把 `app-debug.apk` 重命名为 `dsh-relay-<tag 或 7 位 short sha>-debug.apk` 并上传 artifact `dsh-relay-debug-apk`（保留 14 天）。仅当 `push` 的是 `v*` tag 时，release job 才用 `gh` 创建**草稿** GitHub pre-release（`--draft --prerelease --generate-notes`，标题 `DSH Relay <tag> (debug build)`，附 debug APK；同 tag 已存在 Release 则拒绝覆盖）。**手动 `workflow_dispatch` 或普通 push 只构建并上传 artifact，不创建 Release。**
- **尚未配置签名密钥/正式签名**；D6 分发仍待定。**真实 `v*` tag 触发草稿 Release 的路径未实测**；已实测的冒烟仅为主分支手动触发（见 [`docs/TESTING.md`](docs/TESTING.md)）。
- 完整测试证据、覆盖范围与未验证项见 [`docs/TESTING.md`](docs/TESTING.md)。

## 本地运行与配对流程

1. 在远程电脑上运行 DSH 并加载 `dsh-plugin-relay` 插件（需与手机处于同一局域网；插件需监听端口，默认 48765）。
2. 从插件侧获取 `dshrelay://pair?...` 配对 URI（含主机、端口、证书指纹、一次性配对码等）。
3. 在 Android 上安装 debug APK，打开 App 的配对页，粘贴 pairing URI 并确认设备名。
4. App 校验 URI → 以 URI 中的证书指纹 pin 该服务器的 TLS 证书 → `POST /v1/pair` 换取设备令牌 → 保存到 Android Keystore → 建立 WSS 连接并进入三 Tab 主界面。
5. 在“任务”中进入已有会话查看/发送消息/停止任务，在输入区调整模型、推理等级与团队协作（以服务端能力为准）。

> **真机验证范围（2027-01-01）**：已在真机（Redmi K70 至尊版，Android 17）上用测试用本地模拟中继（真实插件 TLS/WSS server + FakeBackend）跑通配对、任务列表、详情、发送/流式/取消、模型/推理/团队三弹层、项目/我的、主题、重启保持与断开配对；并用真实 DSH 中已授权安装的插件 v0.1.0-preview.3 完成**只读**联调（配对、真实任务列表/历史/工具卡、真实模型与推理档位、项目工作区、撤销配对）。**未验证**：真实 DSH 的写操作（发送/取消/改真实会话设置）、真实 DSH 上的 D1 自动滚动（仅在模拟中继复测）、弱网/断网长时间重连、进程被杀恢复、横屏、系统字体缩放、加载更早到底、工具卡展开、空剪贴板与推送。详见 [`docs/TESTING.md`](docs/TESTING.md)。

## 安全摘要

- **传输**：仅 HTTPS/WSS；`usesCleartextTraffic=false`；TLS 只信任配对 URI 中指纹匹配的叶证书 DER SHA-256，不咨询系统 CA、无回退；自定义 `HostnameVerifier` 以同一指纹校验替代系统主机名校验；OkHttp `MODERN_TLS`。
- **凭据**：设备令牌经 Android Keystore 中不可导出的 AES-256-GCM 密钥加密，应用私有 SharedPreferences 仅存 IV 与密文；`revokeAndForget()` 清理令牌、配对信息、会话缓存并尝试调用 `unpair`。
- **认证**：令牌不放 URL；REST 受保护接口与 WebSocket 使用 `Authorization: Bearer`；所有请求带 `X-DSH-Relay-Protocol: 1`。
- **输入校验**：配对 URI 严格解析，错误信息不回显配对码；协议解码容忍未知字段/未知事件，未知事件消费 `seq` 不崩溃。
- **系统面**：`allowBackup=false`、`fullBackupContent=false`、`dataExtractionRules` 排除全部备份/迁移域；仅申请 `INTERNET` 与 `ACCESS_NETWORK_STATE`。
- 逐项“已验证（自动化测试证据）/ 未验证 / 计划”见 [`docs/SECURITY.md`](docs/SECURITY.md)。

## 测试结果与 CI

截至 2027-01-01（`main` = `82a4a44`）：

| 检查 | 结果 | 证据 |
| --- | --- | --- |
| `:core:protocol:test` | 47 项通过 | Android CI |
| `:core:data:testDebugUnitTest` | 71 项通过（新增取消/失败清理等 6 项） | Android CI |
| `:app:testDebugUnitTest` | 74 项通过（8 个测试类：AppViewModel 7、PairingViewModel 9、HomeViewModel 4、PureLogic 13、SessionDetailViewModel 18、PairingCopy 3、ScrollFollowController 15、VisibleTimeline 5） | Android CI |
| 合计 | **192 项通过** | 47 + 71 + 74 |
| lint | 0 errors；`app` 1 warning（`ObsoleteSdkInt`）；`core:data` 3 warnings（同步提交/自定义 trust manager 相关，以 CI 日志为准） | Android CI |
| `assembleDebug` | 成功，产出 debug APK artifact | Android CI |
| CI（PR #7，D2） | success（run 53111893722） | Actions |
| CI（PR #8，D1/D3/D4/D5） | success（run 53113051097） | Actions |
| CI（PR #9，D1 自动跟随） | success（run 53116075142） | Actions |
| CI（`main` push，`82a4a44`） | success（run 53116851314） | Actions |

CI 工作流：`.github/workflows/android.yml`（Android CI，`ubuntu-latest`，JDK 17，SDK platform 35 + build-tools 35.0.0）。发布侧只有 `.github/workflows/release.yml`（Release Android，草稿 pre-release，仅 debug 构建）；2027-01-01 冒烟：手动 `workflow_dispatch` run 53105867676 success、Draft pre-release 被跳过且未创建任何 Release；同日 `main` 的 Android CI run 53105790965 success。

## 未验证与已知限制

- 真机首轮验收已完成（Redmi K70 至尊版，Android 17；模拟中继全流程 + 真实插件 v0.1.0-preview.3 只读联调），详见 [`docs/TESTING.md`](docs/TESTING.md)。**未测 / 未验证**：真实 DSH 的写操作（发送/取消/修改真实会话设置）；真实 DSH 上的 D1 自动滚动（仅在模拟中继复测）；横屏、系统字体缩放、IME/键盘 insets；弱网/断网长时间重连、进程被杀恢复；加载更早到底、工具卡展开、空剪贴板、通知推送。
- 未做性能量化压测：冷启动约 537ms、总 PSS 约 158MB 为真机首轮单次观测；长会话帧率、内存峰值、内存/帧率量化未测。
- 真实 Android Keystore 的配对写入与重启恢复已在真机通过；Keystore 密钥失效/轮换、证书轮换、真机证书不匹配/中间人负向场景、IPv6 局域网互通、多设备并发未验证。
- 未做发布签名、release 构建验证、应用商店分发；Release Android 的 `v*` tag 创建草稿 Release 路径未实测；许可证与分发渠道（D6）待定。
- 未实现：中继/外网、iOS、语音输入、附件/图片上传、通知推送、QR 扫码、新建/删除会话、多用户、应用锁/生物识别、手工 host/port 输入。

## 文档导航

| 想了解 | 先读 |
| --- | --- |
| AI / 协作者在本仓库工作的硬规则 | [`AGENTS.md`](AGENTS.md) |
| 新加入的 AI 如何快速接手 | [`docs/AI_ONBOARDING.md`](docs/AI_ONBOARDING.md) |
| 目录与文件清单 | [`docs/PROJECT_STRUCTURE.md`](docs/PROJECT_STRUCTURE.md) |
| 产品范围、首版做与不做、偏差 | [`docs/PRODUCT.md`](docs/PRODUCT.md) |
| 已实现的架构、数据流与依赖 | [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) |
| 已接受与待定的决定 | [`docs/DECISIONS.md`](docs/DECISIONS.md) |
| 里程碑与待办 | [`docs/ROADMAP.md`](docs/ROADMAP.md) |
| 贡献流程、分支与 PR 约定 | [`docs/CONTRIBUTING.md`](docs/CONTRIBUTING.md) |
| 安全实现、验证状态与未验证项 | [`docs/SECURITY.md`](docs/SECURITY.md) |
| 测试命令、覆盖范围、CI 与证据 | [`docs/TESTING.md`](docs/TESTING.md) |
| 用户可见变更 | [`CHANGELOG.md`](CHANGELOG.md) |

## 相关仓库与工作区

- 插件仓库：[Auiowu/dsh-plugin-relay](https://github.com/Auiowu/dsh-plugin-relay)；协议权威：[protocol/](https://github.com/Auiowu/dsh-plugin-relay/tree/main/protocol)。
- 工作区级计划、决策与总架构文档在工作区根目录维护（不随本仓库分发）；本文档不复制其内容，只保留本仓库所需结论与链接。

## 许可证与分发

许可证尚未选择，分发渠道尚未确定（D6 待定）。在许可证确定前，默认保留所有权利，不视为开源许可；首版不提供正式签名安装包分发，CI 仅产出 debug APK 工件；Release Android 工作流在 `v*` tag push 时创建草稿 pre-release（仅 debug 构建），但该 tag 路径尚未实测。
