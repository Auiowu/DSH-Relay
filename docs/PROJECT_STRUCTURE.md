# 项目结构

> 更新日期：2027-01-01  
> 当前状态：首版 Android 切片（工程地基、`:core:protocol`、`:core:data`、`:app`）已实现并合入 `main`；结构以 `main` 上实际文件为准。

## 仓库根目录

```text
DSH Relay/                         # 仓库根（GitHub：Auiowu/DSH-Relay）
├── README.md                      # 仓库入口：状态、架构、功能、构建/测试/安装、安全摘要、未验证项
├── AGENTS.md                      # 本仓库 AI / 协作者硬规则（阶段、子代理、PR/CI、安全、隐私路径）
├── CHANGELOG.md                   # 用户可见变更记录
├── settings.gradle.kts            # 模块声明：:app、:core:protocol、:core:data；仓库与插件版本管理
├── build.gradle.kts               # 根构建脚本：仅声明插件版本（apply false）
├── gradle.properties              # JVM、AndroidX、Kotlin 代码风格设置
├── gradlew / gradlew.bat          # Gradle wrapper 启动脚本（Linux/macOS 与 Windows）
├── .gitattributes                 # 文本换行与二进制处理（gradlew LF、bat CRLF、jar/keystore 二进制）
├── .gitignore                     # 忽略 build/、.gradle/、local.properties、IDE、缓存、APK/AAB 与密钥文件
├── .github/
│   └── workflows/
│       ├── android.yml            # Android CI：单测、lint、assembleDebug、上传 debug APK artifact
│       └── release.yml            # Release Android：手动只构建 artifact；v* tag 时创建草稿 GitHub pre-release（未实测）
├── gradle/
│   ├── libs.versions.toml         # 版本目录：AGP、Kotlin、KSP、Compose BOM、Room、OkHttp 等
│   └── wrapper/
│       ├── gradle-wrapper.jar     # Gradle wrapper（由 CI wrapper-validation 校验）
│       └── gradle-wrapper.properties  # Gradle 8.11.1 分发地址与 SHA-256
├── app/                           # :app —— Android 应用（Compose UI、ViewModel、资源）
├── core/
│   ├── protocol/                  # :core:protocol —— 纯 Kotlin/JVM 协议模块
│   └── data/                      # :core:data —— Android 数据/连接/存储库
└── docs/                          # 项目文档（见下）
```

## `:app` — Android 应用

```text
app/
├── build.gradle.kts               # applicationId com.dshrelay.app；compileSdk/targetSdk 35、minSdk 26、versionName 0.1.0；JDK 17
├── proguard-rules.pro             # release 混淆规则占位（当前 release 未启用 minify，未配置签名）
└── src/
    ├── main/
    │   ├── AndroidManifest.xml    # INTERNET；usesCleartextTraffic=false；allowBackup=false；dataExtractionRules；单 Activity
    │   ├── java/com/dshrelay/app/
    │   │   ├── RelayApplication.kt    # 创建并持有 DefaultRelayRepository
    │   │   ├── MainActivity.kt        # 单 Activity、EdgeToEdge、设置 Compose 内容
    │   │   ├── AppViewModel.kt        # 启动恢复、连接重试、配对/撤销状态与提示
    │   │   ├── ui/
    │   │   │   ├── RelayApp.kt            # 启动页 / 配对页 / 三 Tab 主页 / 会话详情切换
    │   │   │   ├── components/
    │   │   │   │   ├── Common.kt          # 通用组件：按钮、卡片、空/错/加载态、页头、弹层框架等
    │   │   │   │   └── DshIcons.kt        # 图标封装
    │   │   │   ├── home/
    │   │   │   │   ├── HomeScreen.kt      # 三 Tab：任务 / 项目 / 我的
    │   │   │   │   └── HomeViewModel.kt   # 会话/工作区/刷新/错误状态
    │   │   │   ├── pairing/
    │   │   │   │   ├── PairingScreen.kt   # 配对页：URI 粘贴、设备名、错误提示
    │   │   │   │   └── PairingViewModel.kt
    │   │   │   ├── detail/
    │   │   │   │   ├── SessionDetailScreen.kt   # 消息列表、工具卡、加载更早、停止、连接横幅
    │   │   │   │   ├── SessionDetailViewModel.kt # 会话详情与设置动作
    │   │   │   │   ├── Composer.kt             # 折叠/展开输入区、模型/推理/团队选择器与弹层
    │   │   │   │   ├── MarkdownText.kt         # Markdown-lite 渲染
    │   │   │   │   └── ScrollFollowController.kt # 自动跟随决策：用户拖动/惯性后停止跟随，稳定贴底后恢复（D1）
    │   │   │   └── theme/
    │   │   │       ├── Tokens.kt          # 浅/深主题 token（颜色、字阶、圆角、阴影）
    │   │   │       └── ThemePreference.kt # 跟随系统/浅色/深色持久化
    │   │   ├── util/
    │   │   │   ├── ComposerSettings.kt    # 输入区/设置相关纯逻辑
    │   │   │   ├── ConnectionUi.kt        # 连接状态到 UI 文案/样式的映射
    │   │   │   ├── DeviceNames.kt         # 默认设备名
    │   │   │   ├── MarkdownLite.kt        # 轻量 Markdown 解析
    │   │   │   ├── PairingCopy.kt         # 配对页帮助文案（指向插件 README 与 PLUGIN_DEV §5；D3）
    │   │   │   ├── PairingErrors.kt       # 配对错误中文映射
    │   │   │   ├── TimeFormat.kt          # 相对时间格式化
    │   │   │   └── VisibleTimeline.kt     # 过滤空正文且非流式的 assistant 消息（D5）
    │   │   └── res/
    │   │       ├── drawable/              # 向量图标（主题 tint）与启动图标前景/单色层
    │   │       ├── mipmap-anydpi-v26/     # 自适应启动图标（ic_launcher / ic_launcher_round）
    │   │       ├── values/                # strings、colors、themes
    │   │       ├── values-night/          # 深色主题资源
    │   │       └── xml/data_extraction_rules.xml  # 排除 cloud-backup 与 device-transfer 全部域
    │   └── ...
    └── test/java/com/dshrelay/app/    # 74 项 JVM 单元测试（8 个测试类 + TestSupport）
        ├── AppViewModelTest.kt
        ├── HomeViewModelTest.kt
        ├── PairingCopyTest.kt
        ├── PairingViewModelTest.kt
        ├── SessionDetailViewModelTest.kt
        ├── PureLogicTest.kt
        ├── ScrollFollowControllerTest.kt
        ├── VisibleTimelineTest.kt
        └── TestSupport.kt
```

## `:core:protocol` — 协议模块（纯 Kotlin/JVM）

```text
core/protocol/
├── PROTOCOL_VENDOR.md             # vendor 来源、被 vendor 的提交、同步方式与 P1–P10 澄清语义
├── build.gradle.kts               # kotlin("jvm") + serialization；JUnit 4 测试
└── src/
    ├── main/kotlin/com/dshrelay/protocol/
    │   ├── ProtocolConstants.kt       # 协议版本、头名称、默认端口 48765、WS 路径、心跳/退避常量、错误码与关闭码
    │   ├── ProtocolVersion.kt         # 协议版本辅助
    │   ├── Models.kt                  # REST DTO（ServerInfo、PairRequest/Response、SessionsPage、Snapshot、Options 等）
    │   ├── Frames.kt                  # WS 客户端/服务端帧与鉴权/错误结构
    │   ├── SessionEvent.kt            # 会话事件（保留未知字段与原始 JSON）
    │   ├── PairingUri.kt              # dshrelay://pair?... 严格解析与校验
    │   ├── CertificateFingerprint.kt  # 指纹解析、SHA-256 与常量时间比较
    │   ├── SettingsPatch.kt           # 设置 PATCH：区分字段缺失与显式 null，非空校验
    │   └── RelayJson.kt               # 协议 JSON 配置
    └── test/
        ├── kotlin/com/dshrelay/protocol/   # 47 项测试（PairingUri、指纹、SettingsPatch、协议版本、fixtures）
        │   ├── CertificateFingerprintTest.kt
        │   ├── PairingUriTest.kt
        │   ├── ProtocolFixturesTest.kt
        │   ├── ProtocolVersionTest.kt
        │   └── SettingsPatchTest.kt
        └── resources/
            ├── protocol-fixtures/v1/   # vendor 自插件仓库的 28 个 valid、5 个 invalid fixture 与 manifest.json
            └── protocol-schema/v1/     # vendor 自插件仓库的 3 份 JSON Schema 快照（common/rest/ws）
```

## `:core:data` — 数据、连接与存储库

```text
core/data/
├── build.gradle.kts               # Android library；Room KSP（schema 导出到 schemas/）；OkHttp、序列化、coroutines、lifecycle 等
├── schemas/
│   └── com.dshrelay.core.data.RelayDatabase/1.json  # Room schema v1
└── src/
    ├── main/
    │   ├── AndroidManifest.xml    # 仅 ACCESS_NETWORK_STATE（重连监测）
    │   └── kotlin/com/dshrelay/core/data/
    │       ├── RelayModels.kt          # 公开契约：ConnectionState、PairedServer、Session、Workspace、RelayOptions、TimelineItem、SessionDetail、PairOutcome、SendOutcome、ActionResult、RelayRepository
    │       ├── DefaultRelayRepository.kt  # 默认仓库实现：配对/恢复/刷新/分页/订阅/重连补订/loadOlder/发送幂等/设置/撤销/close
    │       ├── RelayApi.kt             # RelayApi 接口与 HttpRelayApi（HTTPS REST、Bearer、协议头、错误映射、超时）
    │       ├── PinnedTls.kt           # PinnedTrustManager、PinHostnameVerifier、PinnedTls（MODERN_TLS）、relayWsUrl
    │       ├── Ws.kt                   # RelayWsClient 监督器：hello、心跳、关闭码语义、退避重连；OkHttpWsEngine
    │       ├── SessionProjection.kt    # 纯内存事件投影：seq 连续性、重复/缺口、未知事件、delta、乐观消息；取消/失败回合清理流式占位（D2）
    │       ├── RelayDatabase.kt        # Room 实体/DAO/数据库（paired_server、sessions、workspaces、session_events、session_settings）与 RoomRelayStore
    │       ├── RelayStore.kt           # 存储抽象接口（JVM 测试用内存实现）
    │       ├── TokenVault.kt           # TokenVault、InMemoryTokenVault、KeystoreTokenVault（AES-256-GCM）
    │       └── CoreDataPlaceholder.kt  # 模块标识占位（保留）
    └── test/kotlin/com/dshrelay/core/data/   # 71 项 JVM 单元测试
        ├── CoreDataPlaceholderTest.kt
        ├── HttpRelayApiTest.kt         # MockWebServer：协议头、Bearer、错误映射、分页/路径编码
        ├── PinnedTlsTest.kt            # 指纹匹配/拒绝、主机名校验替换、WebSocket URL
        ├── RepositoryFlowTest.kt       # 配对/恢复/刷新/快照订阅/缺口重同步/发送幂等/设置/撤销
        ├── SessionProjectionTest.kt    # 事件投影规则
        ├── WsClientTest.kt             # 心跳、关闭码、升级失败、退避
        └── TestSupport.kt              # 测试桩（Fake API、WS 引擎、内存 Store/Vault）
```

## 文档目录 `docs/`

| 文件 | 职责 |
| --- | --- |
| `AI_ONBOARDING.md` | 新 AI 的 30 秒了解、阅读顺序、当前可做的事与禁区 |
| `PROJECT_STRUCTURE.md` | 本文件：实际目录、文件与文档职责 |
| `PRODUCT.md` | 目标、首版做/不做、状态与偏差 |
| `ARCHITECTURE.md` | 已实现架构、数据流、连接/安全、依赖与已验证/未验证 |
| `DECISIONS.md` | 已接受决定（A-001 起）与原待定项状态 |
| `ROADMAP.md` | 里程碑、已完成与待办（真机验收、端到端、发布） |
| `CONTRIBUTING.md` | 贡献流程、分支/PR/评审/CI、隐私路径、禁止提交内容 |
| `SECURITY.md` | 威胁、实现与验证状态（已验证/未验证/计划） |
| `TESTING.md` | 命令、测试数量、覆盖范围、CI 与证据要求、未验证清单 |

## 生成物与不提交内容

- 不跟踪：`build/`、`**/build/`、`.gradle/`、`local.properties`、`.idea/`、`*.iml`、`.kotlin/`、`.cxx/`、`captures/`、`*.apk`、`*.aab`、`*.ap_`、`*.dex`、`.DS_Store`、`Thumbs.db`，以及 `.gitignore` 补充的签名/密钥文件（`keystore.properties`、`*.jks`、`*.keystore`、`*.p12`、`.env` 等）。
- debug APK 由 `:app:assembleDebug` 产出在 `app/build/outputs/apk/debug/app-debug.apk`，并作为 Android CI 的 `dsh-relay-debug-apk` artifact 上传（保留 14 天），不提交仓库。Release Android 工作流同样上传该 artifact（重命名为 `dsh-relay-<tag 或 7 位 short sha>-debug.apk`），并在 `v*` tag push 时创建草稿 GitHub pre-release（仅 debug 构建，tag 路径未实测）。
- 当前没有独立 `scripts/`、`assets/`、`ios/`、`DESIGN.md` 或其它未列出的目录；新增时需同步本文件。

## 相关位置

- 插件仓库：[Auiowu/dsh-plugin-relay](https://github.com/Auiowu/dsh-plugin-relay)；协议权威：[protocol/](https://github.com/Auiowu/dsh-plugin-relay/tree/main/protocol)。
- 工作区级文档（总计划、根决策、系统架构）：在工作区根目录维护，不随本仓库分发。
- 过程资料、截图、临时脚本与模块 worktree 不放入本仓库；本仓库文档不写这些位置的绝对路径。
