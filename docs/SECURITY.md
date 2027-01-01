# 安全说明与验证状态 — 手机端

> 更新日期：2027-01-01  
> 状态口径：`已验证`（有自动化测试、静态检查或真机证据，并注明证据位置）、`进行中`（代码或配置已实现，但真机/真实环境未验证）、`计划`（尚未实现或未做）。2027-01-01 真机首轮验收已通过：配对 token 经 Keystore 保存并重启恢复、TLS pin 与模拟中继/真实插件 v0.1.0-preview.3 握手、断开并忘记撤销；Keystore 密钥失效/轮换、证书不匹配/轮换、真实 DSH 写路径等未验证项不得对外描述为“已验证”。

## 1. 保护对象

- 配对后获得的设备令牌。
- 远程会话内容、工作区信息及任务状态。
- 配对材料（配对 URI、一次性配对码、证书指纹）与用户设备信息。
- 用户设备上的 Room 缓存、SharedPreferences、通知、最近任务预览、日志与崩溃报告。
- 插件端与 DSH：手机端不应成为绕过权限、重放攻击或发送恶意载荷的工具。

## 2. 信任边界与角色

- **手机 APP**：自身是凭据持有者，应假设设备可能丢失、被他人短暂使用、处于不可信网络。
- **局域网网络**：不可信；连接端点身份由配对 URI 中固定的证书指纹校验，不依赖公共 CA。
- **远程插件 / DSH**：协议对端，也可能出现错误、旧版本或恶意构造的响应；App 校验来自对端的输入并处理异常。**权限裁决点在插件/DSH**，App 隐藏入口不等于安全控制。
- **其他应用与系统**：剪贴板、通知栏、最近任务、共享存储、日志/崩溃收集都可能泄露数据。
- **首版边界**：只做局域网直连，不经过中继；不实现通知、相机/扫码、语音、附件、应用锁/生物识别、崩溃上报。

## 3. 威胁与要求状态

| 编号 | 威胁 / 场景 | 要求与已实现措施 | 状态与证据 |
| --- | --- | --- | --- |
| M-01 | 手机丢失或他人拿到解锁后的手机 | 设备令牌只存 Android Keystore（AES-256-GCM，不可导出密钥），SharedPreferences 仅存 IV/密文；应用内提供“断开并忘记”（`revokeAndForget`）；应用锁/生物识别未做 | **部分已验证（真机首轮）**：真机配对后 token 经 Keystore 保存，应用重启后配对恢复/自动重连正常，撤销配对成功（2027-01-01）；**未验证**：Keystore 密钥失效/轮换后的降级、真机备份导出负向；应用锁/生物识别 `计划` |
| M-02 | 凭据落盘、备份或被日志带出 | 令牌不以明文写入偏好；主代码不使用 `android.util.Log`/`println`；令牌不放 URL；`allowBackup=false`、`fullBackupContent=false`、`dataExtractionRules` 排除 cloud-backup 与 device-transfer 全部域；CI 不注入任何签名/令牌秘密 | **部分已验证**：`HttpRelayApiTest` 断言 Bearer/协议头且缺失令牌不发请求；`PinnedTlsTest` 断言 WS URL 不含令牌；备份配置由静态检查确认；真机配对 token 经 Keystore 保存、重启后恢复连接正常（2027-01-01）；**未验证**：真机明文落盘/系统备份导出负向检验、日志泄露的主动攻击测试 |
| M-03 | 网络窃听或中间人 | 仅 HTTPS/WSS；`usesCleartextTraffic=false`；`PinnedTrustManager` 只接受叶证书 DER SHA-256 等于配对指纹的证书，不查询系统 CA、无回退；`PinHostnameVerifier` 用同一指纹替代系统主机名校验；`ConnectionSpec.MODERN_TLS`；不提供“忽略证书错误”开关 | **已验证（单元测试 + 真机首轮）**：`PinnedTlsTest` 覆盖匹配指纹接受、不同指纹拒绝、trust manager 只校验叶证书、主机名校验被替换；真机与测试用模拟中继、真实插件 v0.1.0-preview.3 均通过 TLS pin 握手并完成只读联调（2027-01-01）；**未验证**：证书不匹配/过期/轮换、真实局域网中间人场景 |
| M-04 | 深链/扫码/配对参数被构造 | 首版外部入口仅“用户粘贴 pairing URI”；`PairingUri` 严格校验 scheme/authority、主机（IPv4/IPv6 字面量）、端口范围、64 位十六进制指纹、配对码字符集与长度、重复参数、百分号编码；错误信息不回显配对码；令牌不放 URL | **已验证（单元测试 + 真机首轮）**：`PairingUriTest`（含 `codeIsNotEchoedInError`）；真机通过粘贴 pairing URI 与模拟中继、真实插件 v0.1.0-preview.3 配对成功（2027-01-01）；首版未做 QR 扫码与自动深链唤起，`计划` |
| M-05 | 注销或凭据失效后仍可访问数据 | 401/4401/4403 清理凭据并回到配对页；4426 停止重连提示升级；`revokeAndForget` 尽力 `unpair`，无论失败与否清理令牌、配对信息与 Room 缓存 | **已验证（单元测试 + 真机首轮）**：`RepositoryFlowTest.revokeAndForgetClearsEverythingEvenWhenUnpairFails`、`wsRevocationClearsCredentialsWhileUpgradeRequiredKeepsThem`；真机“断开并忘记”撤销配对成功（2027-01-01）；**未验证**：真机 Keystore 密钥失效路径、Room 清理后的残留取证 |
| M-06 | 通知、锁屏与最近任务泄露隐私 | 首版不发送通知；未实现 `FLAG_SECURE`/最近任务预览隐藏；无通知内容策略 | **计划 / 不适用**：首版无通知；最近任务/截屏保护 `计划` |
| M-07 | 日志、错误提示、截图泄露敏感信息 | 主代码无日志输出；配对错误映射为可操作中文提示，不回显配对码；HTTP 错误信息映射不输出完整服务端响应；文档示例使用 `<placeholder>`/不可用占位值 | **已验证（单元测试/代码检索）**：`PairingUriTest`、`PairingErrors` 相关 App 单测、代码中无 `Log`/`println`；**未验证**：崩溃/系统日志、真机截图与剪贴板行为 |
| M-08 | 运行环境风险（root、调试器、篡改包） | 不宣称能完全防御；未实现 root/调试检测与发布加固 | **计划**：首版未做；release 构建与加固未验证 |
| M-09 | 恶意或畸形响应导致崩溃或数据错乱 | 协议解码容忍未知字段/未知枚举/未知帧类型；未知事件消费 `seq` 不崩溃并保留原始 JSON；`SettingsPatch` 区分缺失与 null；协议常量限制 REST 请求体 128 KiB、文本 16384 码点、WS 帧 2 MiB、每连接订阅 16；解析失败不降级信任 | **已验证（单元测试）**：`ProtocolFixturesTest`、`SessionProjectionTest`、`SettingsPatchTest`、`PairingUriTest`；**未验证**：模糊测试与真实服务端异常负载 |
| M-10 | 平台权限滥用 | 仅声明 `INTERNET`（`:app`）与 `ACCESS_NETWORK_STATE`（`:core:data`，只读网络可用性用于重连）；无相机、通知、生物识别、存储等权限 | **已验证（静态检查）**：Manifest 仅上述两项；运行时权限申请不适用 |
| M-11 | 依赖或构建链风险 | 依赖版本集中在 `gradle/libs.versions.toml`；Gradle wrapper 固定 8.11.1 并带 SHA-256 校验，CI 使用 `gradle/actions/wrapper-validation`；CI 权限 `contents: read`；不引入来源不明 SDK；签名/令牌不入库 | **部分已验证**：依赖与 CI 配置可审阅；依赖漏洞扫描与许可证审计 `计划`（许可证 D6 待定） |
| M-12 | 不安全的发布配置 | 明文禁用、备份排除、debug 构建可重复；release 未配置签名、未启用 minify，未验证 release 构建与发布流程 | **进行中/计划**：当前仅有 debug APK 工件；release 加固与签名 `计划`，依赖 D6 |

## 4. 已实现的安全机制（代码位置）

- **TLS pin**：`core/data/.../PinnedTls.kt`（`PinnedTrustManager`、`PinHostnameVerifier`、`PinnedTls.createPinnedClient`、`relayWsUrl`）；`core/protocol/.../CertificateFingerprint.kt`。
- **令牌存储**：`core/data/.../TokenVault.kt`（`KeystoreTokenVault`，AndroidKeyStore 别名 `dsh_relay_token_v1`，AES/GCM/NoPadding，128-bit tag，随机 IV；密钥失效或数据损坏时清除密文并视为无令牌）。
- **认证与协议**：`core/data/.../RelayApi.kt`（受保护接口 `Authorization: Bearer`；所有请求 `X-DSH-Relay-Protocol: 1`；401 等错误映射）；`core/data/.../DefaultRelayRepository.kt`（配对校验响应协议版本与令牌格式、恢复、撤销清理）。
- **WebSocket 语义**：`core/data/.../Ws.kt` + `core/protocol/.../ProtocolConstants.kt`（hello 首帧、20 s ping / 10 s pong、4401/4403 清凭据、4426 升级、4404 刷新后重连、其余退避重连；连接头带 Bearer 与协议版本）。
- **配对解析**：`core/protocol/.../PairingUri.kt`（严格校验、错误不泄露配对码）。
- **系统配置**：`app/src/main/AndroidManifest.xml`、`app/src/main/res/xml/data_extraction_rules.xml`、`core/data/src/main/AndroidManifest.xml`、`.gitignore`（补充忽略 `keystore.properties`、`*.jks`、`*.keystore`、`*.p12`、`.env` 等）。
- **未实现/未做**：中继、证书轮换与多指纹、应用锁/生物识别、通知与最近任务隐藏、截屏限制、崩溃上报/分析、release 签名与加固、依赖漏洞扫描。

## 5. 未验证与已知限制

- 真机首轮已验收：配对 token 经 Android Keystore 保存、应用重启后读取恢复配对与连接、撤销配对成功；**未验证**：Keystore 密钥失效/删除后的降级、密钥轮换、真机备份导出/系统备份负向测试。自动化测试仍使用 `InMemoryTokenVault`。
- 真机首轮已运行 Room（WAL）的基本读写与重启保持；**未验证**：Room 迁移、并发、损坏恢复及清理后的残留取证。自动化测试仍使用内存 `RelayStore`。
- 真实插件 v0.1.0-preview.3 只读联调完成 TLS pin 配对、真实任务/历史读取与撤销；**未验证**：真实 DSH 写操作（发送/取消/改真实会话设置）、证书错误/轮换、局域网中间人、弱网/断网长时重连、进程被杀恢复、IPv6、多设备并发。
- 未实现证书固定之外的公钥/证书轮换机制；证书更换后需重新配对（协议未提供轮换流程）。
- 首版无通知、无应用锁/生物识别、无截屏/最近任务保护、无崩溃上报。
- 未做依赖漏洞扫描、许可证审计与 release 构建加固；D6 许可证与分发待定。

## 6. 报告安全问题

不要在公开 Issue 中公开可利用细节或真实凭据。优先使用 GitHub 仓库的私密漏洞报告渠道（若启用），否则直接私下联系仓库所有者。修复与披露前先确认影响范围。

## 7. 验证要求

每个 M-xx 条目在实现后必须有对应的正向与负向测试；涉及 Android Keystore、Room、Compose 渲染、局域网传输的条目必须在真机或模拟器上验证，并记录在 [`TESTING.md`](TESTING.md) 或链接到测试代码。未经验证的条目不能对外描述为“已安全实现”或“已验证”。
