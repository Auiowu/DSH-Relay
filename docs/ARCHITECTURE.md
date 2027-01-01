# 架构说明 — 手机端

> 状态：**首版 Android 已实现**（合入 `main`，以代码、PR 与 Android CI 为准）；2027-01-01 完成真机首轮验收与 D1–D5 修复（模拟中继全流程 + 真实插件 v0.1.0-preview.3 只读联调）；真实 DSH 写操作、弱网/后台、性能量化等尚未验证。
> 更新日期：2027-01-01

## 1. 系统位置

```text
手机（DSH Relay Android APP · Kotlin + Jetpack Compose）
  :app（Compose UI / ViewModel / 主题 / 资源）
    └─ :core:data（RelayRepository、TLS pin、REST / WS、SessionProjection、Room、Keystore 令牌）
         └─ :core:protocol（协议 DTO、PairingUri、证书指纹、SettingsPatch、协议常量）
                │
                │ 同一局域网：HTTPS REST + WSS 事件流（同端口，默认 48765）
                │ 自签 TLS + 配对 URI 证书指纹 pin；Bearer 设备令牌 + X-DSH-Relay-Protocol: 1
                ▼
远程电脑
  └─ DSH 插件 dsh-plugin-relay（协议服务端，协议权威：protocol/）
       └─ DeepSeek Harness
```

- 首版只做**局域网直连**，不实现中继/外网；协议与客户端接口为未来扩展预留，但当前不依赖任何中继。
- 手机端只与插件按协议 v1 通信，不直接调用 DSH 的内部接口；不包含插件端或中继服务端代码。
- 插件仓库 `protocol/` 目录是协议唯一权威（v1 + P1–P10 澄清）；本仓库只实现并 vendor fixtures/schema 做契约测试（[`../core/protocol/PROTOCOL_VENDOR.md`](../core/protocol/PROTOCOL_VENDOR.md)）。

## 2. 模块职责

| 模块 | 类型 | 职责 | 关键位置 |
| --- | --- | --- | --- |
| `:app` | Android application（`com.dshrelay.app`） | 单 Activity + Compose；配对页、三 Tab 主界面、会话详情、输入增强、主题 token、ViewModel；`RelayApplication` 创建并持有 `DefaultRelayRepository` | `app/src/main/java/com/dshrelay/app/**`、`app/src/main/res/**` |
| `:core:data` | Android library | `RelayRepository` 契约与 `DefaultRelayRepository`；`PinnedTls`、`HttpRelayApi`、`RelayWsClient`、`SessionProjection`、Room 存储、`KeystoreTokenVault`；状态流与动作实现 | `core/data/src/main/kotlin/com/dshrelay/core/data/**` |
| `:core:protocol` | Kotlin/JVM | 协议 DTO 与帧、`ProtocolConstants`、`PairingUri` 严格解析、`CertificateFingerprint`（SHA-256 + 常量时间比较）、`SettingsPatch`（区分字段缺失与显式 `null`）、`RelayJson`；测试资源为 vendor 契约快照 | `core/protocol/src/main/kotlin/com/dshrelay/protocol/**` |

依赖方向固定为 `:app → :core:data → :core:protocol`。UI 只依赖 `:core:data` 的公开契约（`RelayRepository`、`ConnectionState`、`Session`、`Workspace`、`RelayOptions`、`TimelineItem`、`SessionDetail`、`PairOutcome`、`SendOutcome`、`ActionResult`）。

## 3. 启动、配对与数据流

### 3.1 启动

`RelayApplication` 创建 `DefaultRelayRepository(applicationContext)`；`AppViewModel` 启动时调用 `restoreAndConnect()`：读取 Room 中保存的配对信息与 Keystore 中的令牌，存在则建立 TLS pin 的 REST/WS 客户端并连接，不存在则进入配对页。`RelayApp` 根据启动状态、配对信息与连接状态在启动页、配对页、三 Tab 主页和会话详情间切换。

### 3.2 配对

1. 用户在配对页粘贴 `dshrelay://pair?...` 并输入设备名（默认 `Build.MODEL`，空则 `Android`）。
2. `PairingUri.parse` 严格校验主机（IPv4/IPv6 字面量）、端口、64 位十六进制指纹、配对码长度与字符集、重复参数、百分号编码等；错误信息不回显配对码。
3. 用 URI 中的指纹创建 `PinnedTls` OkHttpClient，调用 `POST /v1/pair`（携带 `X-DSH-Relay-Protocol: 1` 与配对请求体）。
4. 成功后检查响应协议版本与令牌格式，令牌写入 `KeystoreTokenVault`，配对元数据写入 Room `paired_server`，随即建立 WSS 连接并刷新会话/工作区/options。
5. 失败按错误码映射为中文提示（格式、指纹/证书、版本、网络、配对码等）；解析或配对失败不崩溃。

### 3.3 连接、REST 与 WebSocket

- **REST**（`HttpRelayApi`，OkHttp）：`GET /v1/info`、`POST /v1/pair`、`GET /v1/me`、`POST /v1/unpair`、`GET /v1/options`、`GET /v1/workspaces`、`GET /v1/sessions`（`limit`/`cursor` 分页）、`GET /v1/sessions/{id}/snapshot`、`GET /v1/sessions/{id}/events`（`beforeSeq`/`afterSeq`/`limit`）、`POST /v1/sessions/{id}/messages`、`POST /v1/sessions/{id}/cancel`、`GET|PATCH /v1/sessions/{id}/settings`。所有请求带 `X-DSH-Relay-Protocol: 1`；受保护接口带 `Authorization: Bearer <token>`；令牌不放 URL。生产超时：connect 10 s、read/write 15 s、call 30 s。
- **WebSocket**（`RelayWsClient` + `OkHttpWsEngine`）：`wss://<host>:<port>/v1/ws`（IPv6 主机加方括号），使用与 REST 相同的 pin 客户端；握手请求带 `Authorization` 与协议头。连接后首帧为 `hello`；应用层心跳 20 s `ping`，10 s 未收到 `pong` 判定超时；服务端帧按顺序分发。
- **关闭与失败语义**：`4401`/`4403` 清理凭据回配对页；`4426` 停止重连并提示升级；`4404` 刷新会话列表后重连；`1000/1001/1008/1009/1011/4408/4429`、HTTP 升级失败与网络错误按退避重连。退避从 1 s 起指数增长、上限 30 s，并加入最多 25% 抖动；网络恢复可触发立即重试。
- **订阅与恢复**：进入会话时先取 `snapshot`、再 `subscribe`；`resync_required` 或发现 `seq` 缺口时先取快照、重建投影并按最新 `seq` 重新订阅；断线重连后自动重新订阅已观察会话；同一连接订阅数上限 16。

### 3.4 事件投影与持久化

- `SessionProjection` 是纯内存、无 I/O 的投影：只接受 `seq == lastAppliedSeq + 1`；`seq <= last` 视为重复丢弃；`seq > last + 1` 视为缺口并触发一次快照重同步。
- 未知事件类型、未知字段、未知枚举值不崩溃；未知类型仍消费 `seq` 并推进 `lastAppliedSeq`，原始 JSON 保留在 `SessionEvent.raw`。
- 增量（delta）帧不推进 `seq`；最终助手消息总是覆盖流式文本；快照会重置状态、重放连续事件并清理瞬态流式缓冲。
- `DefaultRelayRepository` 维护乐观待发消息（`clientMessageId`），以幂等重试与 HTTP `accepted` / 持久事件关联；发送失败保留草稿供重试，不静默重复发送。
- **Room**（`dsh_relay.db`，WAL，schema v1，`core/data/schemas/com.dshrelay.core.data.RelayDatabase/1.json`）表：`paired_server`、`sessions`、`workspaces`、`session_events`、`session_settings`。事件表主键 `(sessionId, seq)`；快照/事件以事务方式写入。
- `DefaultRelayRepository` 还负责：启动恢复、刷新与分页去重、`loadOlder` 历史前插、模型/推理/团队设置 PATCH（乐观回填 + 失败回滚）、`not_supported` 能力降级、`revokeAndForget`（尽力 `unpair`，无论成功与否清理令牌、配对信息与缓存）、`close()` 释放资源并停止重连；通过 `ConnectivityManager` 监听网络变化以尽快重连。

## 4. 安全设计（已实现部分）

- **TLS pin**：`PinnedTls` 只信任叶证书 DER SHA-256 等于配对指纹的证书；`PinnedTrustManager` 不查询系统信任库、无回退；`PinHostnameVerifier` 以同一指纹校验替代系统主机名校验；`ConnectionSpec.MODERN_TLS`。
- **凭据**：`KeystoreTokenVault` 用 Android Keystore 不可导出的 AES-256-GCM 密钥加密令牌，仅将 Base64 IV 与密文存入应用私有 SharedPreferences；密钥失效或数据损坏时清除并视为无令牌。
- **明文与备份**：`usesCleartextTraffic=false`；`allowBackup=false`、`fullBackupContent=false`，`dataExtractionRules` 排除 cloud-backup 与 device-transfer 全部域。
- **权限**：`:app` 仅 `INTERNET`；`:core:data` 仅 `ACCESS_NETWORK_STATE`；无相机、通知、生物识别等权限。
- **错误与日志**：主代码不使用 `android.util.Log`/`println`；配对错误不回显配对码；错误信息映射为可操作提示。自动化测试证据与未验证项见 [`SECURITY.md`](SECURITY.md)。

## 5. UI 与状态层

- **主题**：`ui/theme/Tokens.kt` 定义浅/深两套设计 token（画布、卡片、文字、分隔线、选中态、危险色、字阶、圆角等）；`ThemePreference` 以 SharedPreferences 持久化“跟随系统/浅色/深色”，状态栏与导航栏图标随主题切换。
- **配对页**：品牌引导、多行等宽 pairing URI 输入、“粘贴”按钮仅在点击时读取剪贴板、可编辑设备名、加载/禁用态与中文错误映射。
- **三 Tab 主界面**（`HomeScreen`）：任务（已有会话列表、运行中指示、预览、工作区、相对时间、空/加载/错误重试、刷新）、项目（工作区列表与会话数、空态/刷新）、我的（服务器/设备/连接信息、主题三选、断开并忘记确认弹窗、关于）。
- **会话详情**（`SessionDetailScreen` + `SessionDetailViewModel`）：顶栏、连接横幅（连接中/重连中/离线 + 重试）、`LazyColumn(reverseLayout = true)` 稳定 key、用户气泡/助手卡片/流式标记/失败与取消标签、基础 Markdown-lite、工具活动折叠卡、15 分钟/跨日时间分割、加载更早、仅当用户位于底部时跟随流式滚动、错误重试、运行中“停止”。
- **输入增强**（`Composer`）：折叠 56 dp 胶囊 / 展开 132 dp 输入卡；最多 6 行内滚动；模型胶囊（仅名称 + chevron）、语音与加号入口（当前提示暂未开放）；模型/推理等级/团队协作三行选择器与弹层（团队含开关、并行上限步进器与说明卡）；模型/推理/团队全部来自服务端 `options` 与 `session settings`，不支持时置灰或提示。发送防重复；失败保留草稿并提示。
- **状态管理**：ViewModel 通过 `RelayRepository` 的 `StateFlow`/`Flow` 观察连接、会话、详情；UI 不直接访问网络或数据库。
- **注意**：真机首轮验收（Redmi K70 至尊版，Android 17）已人工验证浅/深/跟随系统主题、详情滚动/自动跟随（D1）、取消清理（D2）、配对帮助文案（D3）、标题宽度（D4）、空正文助手气泡过滤（D5）等；横屏、系统字体缩放、IME/键盘 insets、412×916、HyperOS 后台行为仍未验证。

## 6. 依赖与版本

以 `gradle/libs.versions.toml` 与各模块 `build.gradle.kts` 为准：

| 项 | 版本 / 说明 |
| --- | --- |
| Kotlin | 2.1.21（含 Compose compiler 插件、serialization 插件） |
| AGP / Gradle | 8.9.2 / 8.11.1（wrapper 固定，带 SHA-256 校验） |
| KSP | 2.1.21-2.0.1（Room 编译器） |
| Compose BOM | 2025.05.01（Material3 等） |
| compileSdk / targetSdk / minSdk | 35 / 35 / 26 |
| JDK | 17 |
| OkHttp | 4.12.0（运行时）；`mockwebserver`、`okhttp-tls` 仅测试 |
| kotlinx.serialization | 1.8.1（JSON） |
| kotlinx.coroutines | 1.10.2（`coroutines-test` 仅测试） |
| Room | 2.7.1（runtime、ktx、compiler via KSP） |
| lifecycle | 2.9.0（runtime/viewmodel 的 ktx、compose 变体） |
| navigation-compose / activity-compose / core-ktx | 2.9.0 / 1.10.1 / 1.16.0 |
| 测试框架 | JUnit 4.13.2 |

未使用 Hilt/Koin/Retrofit/material-icons-extended。

## 7. CI/CD 与草稿发布

- **Android CI**（[`../.github/workflows/android.yml`](../.github/workflows/android.yml)）：`pull_request` 到 `main`、`push` 到 `main`、`workflow_dispatch`；运行三模块单测、两模块 lint 与 `assembleDebug`，上传 `dsh-relay-debug-apk` artifact（保留 14 天）。
- **Release Android**（[`../.github/workflows/release.yml`](../.github/workflows/release.yml)）：触发 `push` tag `v*` 与 `workflow_dispatch`；顶层权限 `contents: read`，仅 `release` job 为 `contents: write`。build job 运行同一组测试/lint/`assembleDebug`，把 debug APK 重命名为 `dsh-relay-<tag 或 7 位 short sha>-debug.apk` 并上传 artifact。`release` job 仅在 `push` 且 `ref_type == tag`、`refs/tags/v*` 时运行，用 `gh` 创建**草稿** GitHub pre-release（`--draft --prerelease --generate-notes`，标题 `DSH Relay <tag> (debug build)`，附 debug APK；同 tag 已存在 Release 则拒绝覆盖）。
- **手动 `workflow_dispatch` 或普通 push 只构建并上传 artifact，不创建 Release。** 未配置签名密钥/正式签名，产物仅为 debug 构建；D6 分发仍待定。
- **验证状态**：2027-01-01 手动 `workflow_dispatch` 冒烟 run 53105867676 success（build 成功、`Draft GitHub pre-release` 被 skipped、未创建任何 Release）；同日 `main` 的 Android CI run 53105790965 success。真实 `v*` tag push 触发草稿 Release 的路径**未实测**。

## 8. 安全边界与明确未做

- App 只负责自身凭据保护、传输校验与按协议请求；**权限裁决点在插件/DSH**，隐藏 UI 入口不等于安全控制。
- 未实现：中继/外网、证书轮换与多指纹、生物识别/应用锁、通知/后台保活、崩溃上报、截屏限制、二维码/深链外部唤起。
- 真机 Keystore/Room 行为、证书错误/过期/轮换、真实局域网中间人场景、IPv6、多设备并发均未验证；见 [`SECURITY.md`](SECURITY.md) 与 [`TESTING.md`](TESTING.md)。

## 9. 关键文件

| 主题 | 文件 |
| --- | --- |
| 工程与版本 | [`../settings.gradle.kts`](../settings.gradle.kts)、[`../build.gradle.kts`](../build.gradle.kts)、[`../gradle/libs.versions.toml`](../gradle/libs.versions.toml) |
| CI | [`../.github/workflows/android.yml`](../.github/workflows/android.yml) |
| 草稿发布 | [`../.github/workflows/release.yml`](../.github/workflows/release.yml)（Release Android：手动只出 artifact，`v*` tag 创建草稿 pre-release） |
| 协议常量与 DTO | [`../core/protocol/src/main/kotlin/com/dshrelay/protocol/`](../core/protocol/src/main/kotlin/com/dshrelay/protocol/)（`ProtocolConstants.kt`、`Models.kt`、`Frames.kt`、`SessionEvent.kt`、`PairingUri.kt`、`CertificateFingerprint.kt`、`SettingsPatch.kt`） |
| 协议 vendor 说明 | [`../core/protocol/PROTOCOL_VENDOR.md`](../core/protocol/PROTOCOL_VENDOR.md) |
| 仓库契约与模型 | [`../core/data/src/main/kotlin/com/dshrelay/core/data/RelayModels.kt`](../core/data/src/main/kotlin/com/dshrelay/core/data/RelayModels.kt) |
| 默认仓库实现 | [`../core/data/src/main/kotlin/com/dshrelay/core/data/DefaultRelayRepository.kt`](../core/data/src/main/kotlin/com/dshrelay/core/data/DefaultRelayRepository.kt) |
| TLS pin 与 WS 地址 | [`../core/data/src/main/kotlin/com/dshrelay/core/data/PinnedTls.kt`](../core/data/src/main/kotlin/com/dshrelay/core/data/PinnedTls.kt) |
| REST | [`../core/data/src/main/kotlin/com/dshrelay/core/data/RelayApi.kt`](../core/data/src/main/kotlin/com/dshrelay/core/data/RelayApi.kt) |
| WebSocket 监督器 | [`../core/data/src/main/kotlin/com/dshrelay/core/data/Ws.kt`](../core/data/src/main/kotlin/com/dshrelay/core/data/Ws.kt) |
| 事件投影 | [`../core/data/src/main/kotlin/com/dshrelay/core/data/SessionProjection.kt`](../core/data/src/main/kotlin/com/dshrelay/core/data/SessionProjection.kt) |
| Room 与存储 | [`../core/data/src/main/kotlin/com/dshrelay/core/data/RelayDatabase.kt`](../core/data/src/main/kotlin/com/dshrelay/core/data/RelayDatabase.kt)、[`../core/data/src/main/kotlin/com/dshrelay/core/data/RelayStore.kt`](../core/data/src/main/kotlin/com/dshrelay/core/data/RelayStore.kt) |
| Keystore 令牌库 | [`../core/data/src/main/kotlin/com/dshrelay/core/data/TokenVault.kt`](../core/data/src/main/kotlin/com/dshrelay/core/data/TokenVault.kt) |
| 应用入口与导航 | [`../app/src/main/java/com/dshrelay/app/RelayApplication.kt`](../app/src/main/java/com/dshrelay/app/RelayApplication.kt)、[`../app/src/main/java/com/dshrelay/app/MainActivity.kt`](../app/src/main/java/com/dshrelay/app/MainActivity.kt)、[`../app/src/main/java/com/dshrelay/app/ui/RelayApp.kt`](../app/src/main/java/com/dshrelay/app/ui/RelayApp.kt) |
| 配对 / 主页 / 详情 | [`../app/src/main/java/com/dshrelay/app/ui/pairing/`](../app/src/main/java/com/dshrelay/app/ui/pairing/)、[`../app/src/main/java/com/dshrelay/app/ui/home/`](../app/src/main/java/com/dshrelay/app/ui/home/)、[`../app/src/main/java/com/dshrelay/app/ui/detail/`](../app/src/main/java/com/dshrelay/app/ui/detail/) |
| 主题与组件 | [`../app/src/main/java/com/dshrelay/app/ui/theme/`](../app/src/main/java/com/dshrelay/app/ui/theme/)、[`../app/src/main/java/com/dshrelay/app/ui/components/`](../app/src/main/java/com/dshrelay/app/ui/components/) |
| Manifest 与备份规则 | [`../app/src/main/AndroidManifest.xml`](../app/src/main/AndroidManifest.xml)、[`../app/src/main/res/xml/data_extraction_rules.xml`](../app/src/main/res/xml/data_extraction_rules.xml)、[`../core/data/src/main/AndroidManifest.xml`](../core/data/src/main/AndroidManifest.xml) |

## 10. 已验证与未验证

| 方面 | 已验证（自动化测试 / CI） | 未验证（需真机或真实环境） |
| --- | --- | --- |
| 协议 | DTO/帧/未知字段容忍、PairingUri、指纹、SettingsPatch、vendor fixtures 契约测试（47 项） | 与真实插件服务端的长期兼容性 |
| 数据与网络 | REST 头/路径/错误映射（MockWebServer）、TLS pin 匹配/拒绝/主机名替换、WS 心跳/关闭码/退避、仓库状态流/发送幂等/设置/撤销、事件投影（71 项） | 真实 DSH 写路径、弱网、进程被杀恢复、IPv6、多设备并发 |
| UI | ViewModel 行为与纯逻辑（74 项）、Debug 构建与 lint；真机首轮人工验收（主题、滚动跟随、D1–D5 修复复测） | 横屏、412×916、字体缩放、IME/键盘 insets、HyperOS 后台、真实 DSH 写路径与自动滚动 |
| 存储安全 | 代码与静态配置（Keystore 加密、备份排除、明文禁用、权限）；真机配对 token Keystore 保存/重启恢复与撤销成功 | Keystore 密钥失效/轮换、证书不匹配/轮换、真实 DSH 写路径、截屏/通知泄露场景 |
| 性能 | 无 | 长会话帧率、内存、冷启动耗时 |
| CI / 发布 | Android CI 通过；Release Android 手动触发冒烟 success（仅 build artifact，release job skipped，未创建 Release） | `v*` tag push 创建草稿 pre-release 路径、同 tag 拒绝覆盖、release 签名与正式分发 |

完整证据与命令见 [`TESTING.md`](TESTING.md)；安全条目状态见 [`SECURITY.md`](SECURITY.md)。
