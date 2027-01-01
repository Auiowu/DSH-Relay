# 决策记录 — 手机端仓库

记录本仓库内或主要影响本仓库的已确认决定。跨仓库决定见工作区根 `DECISIONS.md`（不随本仓库分发）。

状态：`已接受` / `待定` / `已废弃` / `被替代`。只有用户确认或用户授权开工范围内的工程决定才标为「已接受」；工程决定注明“工程决定，随用户授权开工”。

## 已接受

| 编号 | 日期 | 决定 | 状态 |
| --- | --- | --- | --- |
| [A-001](#a-001-仓库独立与命名) | 2026-12-31 | 手机端仓库独立创建，GitHub 仓库名 `Auiowu/DSH-Relay`（远端名无空格），public，默认分支 `main` | 已接受 |
| [A-002](#a-002-先文档后实现方案待用户确认) | 2026-12-31 | 用户确认方案前只维护文档、不写 APP 实现 | 被替代（2027-01-01，由 A-004 替代） |
| [A-003](#a-003-仓库文档基线) | 2026-12-31 | 采用 README + AGENTS + CHANGELOG + docs/ 的文档骨架 | 已接受 |
| [A-004](#a-004-android-首发与多模块技术栈) | 2027-01-01 | Android 首发，Kotlin + Jetpack Compose 多模块工程（`:app` / `:core:data` / `:core:protocol`） | 已接受（工程决定，随用户授权开工） |
| [A-005](#a-005-局域网直连与配对安全基线) | 2027-01-01 | 首版局域网直连；自签 TLS + 证书指纹 pin；配对 URI 换设备令牌；Android Keystore 保存令牌 | 已接受（工程决定，随用户授权开工） |
| [A-006](#a-006-协议权威与-vendor-契约快照) | 2027-01-01 | 协议权威在插件仓库 `protocol/`；App 按 v1 实现并 vendor fixtures/schema 做契约测试 | 已接受（工程决定，随用户授权开工） |
| [A-007](#a-007-首版-ui-还原输入增强与能力降级) | 2027-01-01 | 按设计规范与用户偏好实现 Compose UI、输入增强与能力降级，并记录与设计稿的偏差 | 已接受（工程决定，随用户授权开工） |
| [A-008](#a-008-首版-mvp-范围与不做清单) | 2027-01-01 | 首版只做局域网直连的配对、会话浏览、实时输出、发送/停止与设置；不做中继、语音、附件、推送、扫码等 | 已接受（工程决定，随用户授权开工） |
| [A-009](#a-009-分支独立评审与-ci-门禁及路径隐私) | 2027-01-01 | 模块分支 + PR 到 `main` + 独立评审 + Android CI 必过；`main` 保护；路径隐私硬性要求 | 已接受（流程决定） |
| [A-010](#a-010-依赖与测试策略及验证口径) | 2027-01-01 | 版本集中管理、最小依赖；单元测试 + CI 为当前证据，真机/端到端未验证不得写成已验证 | 已接受（工程决定，随用户授权开工） |

## 原待定项（2027-01-01 更新）

下列问题在文档阶段列为待定；正式制作启动后已有结论或仍待定：

| 编号 | 原待定问题 | 当前状态 | 关联 |
| --- | --- | --- | --- |
| A-101 | 目标平台优先级与最低系统版本 | 已关闭：Android 首发，minSdk 26 / targetSdk 35（A-004） | 工作区 D3 / A-004 |
| A-102 | 技术框架 | 已关闭：Kotlin + Jetpack Compose，多模块（A-004） | 工作区 D3 / A-004 |
| A-103 | 连接模型与网络层实现 | 已关闭：局域网直连，HTTPS/WSS 同端口，OkHttp + 自签 TLS pin（A-005） | 工作区 D1 / A-005 |
| A-104 | MVP 功能范围与页面 | 已关闭：首版范围见 A-007、A-008 与 [`PRODUCT.md`](PRODUCT.md) | 工作区 D2 / A-008 |
| A-105 | 配对引导与设备认证交互 | 已关闭：`dshrelay://pair?...` 配对 URI + 证书指纹 pin + 设备令牌（A-005） | 工作区 D4 / A-005 |
| A-106 | 协议契约权威位置与版本策略 | 已关闭：插件仓库 `protocol/` 为唯一权威，v1，App vendor fixtures（A-006） | 工作区 WS-007 / A-006 |
| A-107 | 通知与后台行为 | **待定**：首版不做通知推送；后台保活边界与后续通知内容待定 | [`PRODUCT.md`](PRODUCT.md)、[`ROADMAP.md`](ROADMAP.md) |
| A-108 | 凭据与缓存的安全存储、应用锁/生物识别、注销清理范围 | 部分关闭：令牌用 Android Keystore AES-256-GCM；Room 缓存配对/会话/事件/设置；应用锁/生物识别未做（待定）；注销清理已实现 `revokeAndForget` | [`SECURITY.md`](SECURITY.md) |
| A-109 | 分发方式与签名安排 | **待定**：D6；当前无 release 签名与正式分发；Android CI 产出 debug APK artifact，Release Android 在 `v*` tag push 时创建草稿 pre-release（仅 debug，tag 路径未实测） | 工作区 D6、[`CONTRIBUTING.md`](CONTRIBUTING.md) |
| A-110 | 许可证 | **待定**：D6；确定前默认保留所有权利 | README、工作区 D6 |

---

## A-001 仓库独立与命名

- **日期**：2026-12-31
- **状态**：已接受
- **背景**：用户要求创建两个独立仓库并上传 GitHub；GitHub 仓库名不支持空格。
- **决定**：手机端作为独立仓库，远端 `Auiowu/DSH-Relay`（public，`main`）。
- **理由**：独立的仓库便于与插件端分别构建、测试和发布。
- **影响**：插件端代码不进本仓库；跨仓库改动分别提交与提 PR。

## A-002 先文档后实现，方案待用户确认

- **日期**：2026-12-31
- **状态**：被替代（2027-01-01，由 A-004 替代）
- **背景**：用户说明先建仓库、后续再定方案。
- **决定**：在用户明确确认平台与技术方案前，本仓库只维护文档；不初始化手机项目、不添加依赖或构建配置。
- **理由**：平台与框架决定整个工程形态，提前脚手架会产生返工。
- **影响**：该约束于 2027-01-01 用户授权正式制作后结束；当前以 A-004 起各项已接受决定为准。

## A-003 仓库文档基线

- **日期**：2026-12-31
- **状态**：已接受
- **背景**：用户要求在仓库加入项目结构、AI 参与项目所需文档，并在工作区根维护计划与 AGENTS。
- **决定**：本仓库包含 `README.md`、`AGENTS.md`、`CHANGELOG.md` 及 `docs/` 下的 AI 上手、项目结构、产品、架构、决策、路线图、贡献、安全、测试文档。
- **理由**：让新加入的人和 AI 能快速知道“现在在哪、能做什么、去哪找决定、如何交付”。
- **影响**：结构或决定变化时同步更新对应文档；未实现或未验证内容必须明确标出状态。

## A-004 Android 首发与多模块技术栈

- **日期**：2027-01-01
- **状态**：已接受（工程决定，随用户授权开工）
- **背景**：用户于 2027-01-01 确认 Android 首发并授权正式制作；需要确定首版平台、语言、UI 框架与工程形态。
- **决定**：首版为原生 Android，Kotlin 2.1.21 + Jetpack Compose（Compose BOM 2025.05.01）；模块为 `:app`（Android 应用）、`:core:data`（Android 库）、`:core:protocol`（纯 Kotlin/JVM）。AGP 8.9.2、Gradle 8.11.1、KSP 2.1.21-2.0.1、compileSdk/targetSdk 35、minSdk 26、JDK 17；应用包名 `com.dshrelay.app`。未使用 Hilt/Koin/Retrofit。
- **理由**：与 Android Keystore、备份规则、通知/后台限制等系统能力贴合；多模块把协议、数据/连接、界面拆开，便于并行开发、独立测试与复用；纯 JVM 的协议模块可做最快契约测试。
- **影响**：`settings.gradle.kts`、根 `build.gradle.kts`、`gradle/libs.versions.toml`、各模块 `build.gradle.kts`；依赖方向 `:app → :core:data → :core:protocol`；iOS 不在首版范围（后续如做另议，不在本仓库预设）。
- **相关文档**：[`ARCHITECTURE.md`](ARCHITECTURE.md)、[`PROJECT_STRUCTURE.md`](PROJECT_STRUCTURE.md)

## A-005 局域网直连与配对安全基线

- **日期**：2027-01-01
- **状态**：已接受（工程决定，随用户授权开工）
- **背景**：首版连接模型为用户确认的局域网直连；协议与安全基线由工作区 WS-005 / WS-008 落盘。
- **决定**：手机与插件在同一局域网内直连，HTTPS/WSS 同端口（默认 `48765`），不经过中继。配对使用 `dshrelay://pair?...` URI（主机、端口、证书指纹、一次性配对码等）；客户端仅信任叶证书 DER SHA-256 等于配对 URI 指纹的证书，不咨询系统 CA、无回退，并以同一指纹校验替代系统主机名校验。配对成功后设备令牌只保存在 Android Keystore（AES-256-GCM 加密，SharedPreferences 仅存 IV/密文）；令牌仅用于 `Authorization: Bearer` 头，不放 URL。禁用明文流量。
- **理由**：局域网直连让首版不依赖中继部署；指纹 pin 抵御中间人，Keystore 防止令牌明文落盘，符合 D4 安全基线。
- **影响**：`core/data` 的 `PinnedTls`、`KeystoreTokenVault`、`DefaultRelayRepository`、`RelayApi`、`Ws.kt`；`app` 的配对页与 Manifest 配置；安全验证状态见 [`SECURITY.md`](SECURITY.md)。真机首轮已验收配对 token Keystore 保存/重启恢复、TLS pin 握手与撤销（2027-01-01）；Keystore 密钥失效/轮换、证书不匹配/轮换与真实 DSH 写路径未验证。
- **相关文档**：[`SECURITY.md`](SECURITY.md)、[`ARCHITECTURE.md`](ARCHITECTURE.md)

## A-006 协议权威与 vendor 契约快照

- **日期**：2027-01-01
- **状态**：已接受（工程决定，随用户授权开工）
- **背景**：协议需要唯一权威，避免两端各自维护一份契约；工作区 WS-007 已确定权威位置。
- **决定**：协议唯一权威为插件仓库 `protocol/`（v1 + P1–P10 澄清，见 <https://github.com/Auiowu/dsh-plugin-relay/tree/main/protocol>）。本仓库按 v1 实现 DTO、帧、常量与校验；将 `protocol/fixtures/v1`（28 个 valid、5 个 invalid、`manifest.json`）与 `protocol/schema/v1`（3 份 JSON Schema）只读 vendor 到 `core/protocol/src/test/resources/` 做契约测试；vendor 来源提交为 `c773a9f`（基线 `90e180d`）。权威更新时先合并插件仓库 PR，再在本仓库单独 PR 更新快照与提交哈希。
- **理由**：单一权威避免口径漂移；vendor fixtures 让 App 的序列化/反序列化与协议契约直接对拍，同时不复制第二份权威文档。
- **影响**：`core/protocol/PROTOCOL_VENDOR.md`、`core/protocol/src/test/resources/protocol-fixtures/v1/`、`core/protocol/src/test/resources/protocol-schema/v1/`、`core/protocol/src/test/kotlin/.../ProtocolFixturesTest.kt`。
- **相关文档**：[`../core/protocol/PROTOCOL_VENDOR.md`](../core/protocol/PROTOCOL_VENDOR.md)

## A-007 首版 UI 还原、输入增强与能力降级

- **日期**：2027-01-01
- **状态**：已接受（工程决定，随用户授权开工）
- **背景**：设计阶段已产出 Figma 规范与用户偏好；首版需要在有限范围内实现可用的三 Tab 与会话详情交互，并避免展示不能工作的入口。
- **决定**：按设计 token 实现浅/深/跟随系统主题；配对页支持粘贴 pairing URI 与设备名；主界面三 Tab（任务/项目/我的）；会话详情用 `reverseLayout` 稳定 key 列表、流式输出、工具折叠、加载更早、停止、自动跟随底部与重试；输入区折叠 56 dp / 展开 132 dp，提供模型、推理等级、团队协作三行选择器与弹层，模型/推理/团队数据全部来自服务端 `options` 与 `session settings`，不支持时置灰并提示。与设计稿的偏差按实际能力记录（见 [`PRODUCT.md`](PRODUCT.md)）：任务 Tab 为已有会话列表不新建会话、项目页仅列表与刷新、“我的”页不保留 5 行占位菜单、使用系统字体、仅 URI 粘贴配对。
- **理由**：优先交付真实可用、可验证的闭环；不伪造服务端未提供的能力；减少无法工作的入口带来的误导。
- **影响**：`app/src/main/java/com/dshrelay/app/ui/**`、`app/src/main/res/**`；2027-01-01 已完成真机首轮验收（模拟中继全流程 + 真实插件只读联调），D1–D5 修复复测通过（见 [`TESTING.md`](TESTING.md)）；横屏/字体缩放/IME 与真实 DSH 写路径未验证。
- **相关文档**：[`PRODUCT.md`](PRODUCT.md)、[`ARCHITECTURE.md`](ARCHITECTURE.md)

## A-008 首版 MVP 范围与不做清单

- **日期**：2027-01-01
- **状态**：已接受（工程决定，随用户授权开工；对应工作区 WS-009）
- **背景**：正式制作需要限制首版范围，避免功能膨胀阻塞局域网闭环。
- **决定**：首版做：配对与连接状态、会话列表、会话详情/实时输出（含流式与工具活动）、在已有会话中发送消息、停止任务、模型/推理等级/团队协作设置（以服务端能力为准）、加载更早历史、主题切换、断开并忘记。首版不做：中继/外网、iOS、语音输入、附件/图片上传、通知推送、QR 扫码、新建/删除会话、多用户、应用商店上架、手工 host/port 输入。
- **理由**：聚焦局域网直连的可验证闭环；安全敏感或成本较高的能力单独评估。
- **影响**：产品文档、UI 入口与测试范围；后续新增范围需先更新本决策与 [`PRODUCT.md`](PRODUCT.md)、[`ROADMAP.md`](ROADMAP.md)。

## A-009 分支、独立评审与 CI 门禁及路径隐私

- **日期**：2027-01-01
- **状态**：已接受（流程决定；对应工作区 WS-011 与本仓库落地要求）
- **背景**：首版由多个模块并行实现，需要可追溯的分支、独立评审与自动化门禁，避免直接改 `main` 或带病合入。
- **决定**：每个模块从最新 `main` 建独立分支并在独立 worktree 开发，完成后推送并提 PR 到 `main`；PR 必须经独立于作者的评审者审查，并通过 Android CI（`strict`，执行三模块单测、两模块 lint 与 assembleDebug，上传 debug APK artifact）后才能合并；作者不自行合并。`main` 受保护，不直接推送、不 force push、不绕过 hook。提交信息、PR 描述与文档不得包含本机绝对路径、用户名或 worktree 绝对位置，使用仓库相对路径/GitHub 链接/占位符。提交身份使用 GitHub noreply 身份。
- **理由**：独立评审与 CI 双重把关能发现越界改动、测试缺口与隐私路径泄露；分支隔离让并行模块不互相覆盖。
- **影响**：`.github/workflows/android.yml`、PR 流程与 [`CONTRIBUTING.md`](CONTRIBUTING.md)、[`TESTING.md`](TESTING.md)；`.gitignore` 补充密钥与签名文件的忽略规则。

## A-010 依赖与测试策略及验证口径

- **日期**：2027-01-01
- **状态**：已接受（工程决定，随用户授权开工）
- **背景**：需要明确首版依赖边界、测试层级与“什么算验证过”，防止把单元测试或设计稿当成真机验收。
- **决定**：依赖版本集中在 `gradle/libs.versions.toml`；运行时使用 OkHttp 4.12.0、kotlinx.serialization 1.8.1、coroutines 1.10.2、Room 2.7.1、lifecycle 2.9.0、navigation-compose 2.9.0、activity-compose 1.10.1、core-ktx 1.16.0；`coroutines-test`、`mockwebserver`、`okhttp-tls` 仅用于测试；不引入 Hilt/Koin/Retrofit。测试为 JUnit 4（当前 protocol 47、data 71、app 74，合计 192 项；PR #7–#9 后新增取消/失败清理与滚动/过滤/文案测试），配 `core:data:lintDebug`、`app:lintDebug` 与 `assembleDebug`。验证口径：自动化测试与 CI 可证明“已实现/单元测试覆盖”；真机首轮验收（2027-01-01）已覆盖模拟中继全流程与真实插件只读联调，真实 DSH 写操作、弱网/后台、性能量化等仍属“未验证”。
- **理由**：最小依赖降低维护与安全面；分层测试保证核心协议/投影/网络逻辑可快速回归；明确验证口径避免过度宣称。
- **影响**：`gradle/libs.versions.toml`、各模块 `build.gradle.kts`、[`TESTING.md`](TESTING.md)、[`SECURITY.md`](SECURITY.md)；后续新增依赖或测试层需说明理由并更新文档。

---

## 新增决策模板

```markdown
## A-XXX 标题

- **日期**：YYYY-MM-DD
- **状态**：待定 / 已接受 / 已废弃 / 被替代（写清被哪条替代）
- **背景**：为什么现在要决定
- **决定**：选了什么
- **理由**：为什么选它，放弃了哪些选项
- **影响**：影响哪些文件、行为、另一仓库或测试
- **相关文档**：链接
```
