# Changelog

本文件记录用户可见的变化。格式参考 Keep a Changelog；版本号遵循语义化版本（发布后启用）。

## [Unreleased]

### Added

- 2027-01-01：新增 `Release Android` 草稿发布工作流（`.github/workflows/release.yml`，触发 `push` tag `v*` 与 `workflow_dispatch`）：手动触发只构建、测试并上传 debug APK artifact（`dsh-relay-<tag 或 7 位 short sha>-debug.apk`，artifact `dsh-relay-debug-apk`）；仅 `v*` tag push 时由 `release` job 创建**草稿** GitHub pre-release（`--draft --prerelease --generate-notes`，标题 `DSH Relay <tag> (debug build)`，同 tag 已存在 Release 则拒绝覆盖）。冒烟：`main` 手动触发 run 53105867676 success（`Draft GitHub pre-release` 被 skipped，未创建任何 Release）；**真实 `v*` tag 路径未实测**。未配置签名密钥/正式签名，D6 分发仍待定。

### Fixed

- 2027-01-01：真机首轮验收问题修复（D1–D5，PR #7 `0598af7`、PR #8 `070b051`、PR #9 `82a4a44`）：
  - **D1 自动滚动/跟随**：发送后自动贴底，流式输出跟随最新消息；用户拖动/惯性滚动后立即停止自动跟随，流式更新与最终落定均不拉回；回到底部并稳定贴底后恢复跟随，再次发送自动贴底；加载更早的消息不跳底（`ScrollFollowController`）。
  - **D2 取消/失败回合清理**：取消或失败的回合移除流式占位，不残留半截助手文本，保留用户消息（`SessionProjection` + 测试）。
  - **D3 配对帮助文案**：改为说明在电脑上按插件 README 与 `docs/PLUGIN_DEV.md` §5，带 local-control 口令（`X-DSH-Relay-Local-Token` 请求头）请求回环接口获取配对链接，并提示不要只在浏览器直接打开（`PairingCopy`）。
  - **D4 任务标题宽度**：任务列表标题使用剩余宽度（`weight(1f)`），截断更合理。
  - **D5 空白助手气泡**：过滤空正文且非流式的 assistant 消息（`VisibleTimeline`），真实 DSH 只有工具调用/空正文的历史不再出现空白 DSH 卡片。

### Added

- 2027-01-01：真机首轮验收记录（Redmi K70 至尊版 2407FRK8EC，Android 17/API 37，1220×2712，520dpi；USB adb 安装修复版 debug APK）：冷启动约 537ms、总 PSS 约 158MB，多次冷启动无崩溃/ANR；用测试用本地模拟中继完成配对、会话列表/详情、发送/流式/取消、模型/推理/团队三弹层、项目/我的、主题切换与重启保持、断开并忘记；用真实 DSH 中已授权安装的插件 v0.1.0-preview.3 完成只读联调（配对、真实任务列表/历史/Markdown/工具卡、真实模型与推理档位、团队不支持置灰、项目工作区、撤销配对）。未测项见 [`docs/TESTING.md`](docs/TESTING.md)。

### Notes

- 后续改动记录于此；自动化测试 192 项（protocol 47 + data 71 + app 74）。

## [0.1.0] - 2027-01-01

首版 Android 切片（局域网直连）已实现并合入 `main`；**尚未正式发布**。真机首轮验收及 D1–D5 修复见 [Unreleased]。

### Added

- **工程地基（PR #1，`dccaa36`）**：Android 多模块工程（`:app` / `:core:data` / `:core:protocol`），Gradle wrapper 8.11.1、版本目录、`.gitignore`/`.gitattributes` 与 Android CI 工作流。
- **协议与数据核心（PR #2，`19ba8bd`）**：协议 DTO/帧、`PairingUri` 严格解析、证书指纹（SHA-256 + 常量时间比较）、`SettingsPatch`、vendor fixtures/schema 契约测试；`RelayRepository` 契约与默认实现、TLS 指纹 pin、REST/WS（hello、心跳、关闭码、退避重连、重连补订、快照重同步）、事件投影、Room（WAL，5 张表）、Android Keystore AES-256-GCM 令牌库、发送幂等与设置降级、撤销清理。
- **界面与交互（PR #3，`7183911`）**：Compose 主题（浅/深/跟随系统并持久化）、配对页（粘贴 pairing URI、设备名、中文错误映射）、三 Tab 主界面（任务/项目/我的）、会话详情（流式消息、工具活动折叠、加载更早、停止、连接横幅、错误重试、自动滚底）、输入增强（折叠/展开输入卡，模型/推理等级/团队协作选择器与弹层，不支持时置灰提示）、自适应启动图标与向量图标。
- **测试与 CI**：当前 `core:protocol` 47 + `core:data` 71 + `app` 74 = **192 项**单元测试通过（PR #7/#8/#9 后新增取消/失败清理与 `ScrollFollowController`、`VisibleTimeline`、`PairingCopy` 测试）；`core:data:lintDebug` 与 `app:lintDebug` 0 errors；`assembleDebug` 成功；Android CI 上传 `dsh-relay-debug-apk` artifact（保留 14 天）。CI 记录：PR #2 run 53102368987、PR #3 run 53103449773、`main` push run 53103921717 均 success；PR #7 run 53111893722、PR #8 run 53113051097、PR #9 run 53116075142 与 `main` push run 53116851314 均 success。
- **安全**：仅 HTTPS/WSS（禁用明文）；TLS 只信任配对 URI 中指纹匹配的叶证书、无系统 CA 回退；设备令牌存 Android Keystore（AES-256-GCM），SharedPreferences 仅存 IV 与密文；`allowBackup=false` 与 `dataExtractionRules` 排除备份/迁移；权限仅 `INTERNET` 与 `ACCESS_NETWORK_STATE`；`.gitignore` 忽略签名/密钥文件。

### Changed

- 仓库从“文档与规划”阶段进入正式制作阶段；协议唯一权威在插件仓库 `protocol/`（v1 + P1–P10 澄清），App vendor fixtures/schema 做契约测试（vendor 提交 `c773a9f`）。
- 文档同步更新为已实现架构、首版范围、测试证据与未验证清单。

### Known limitations / 未验证

- **未发布**：无 release 签名、无正式安装包或分发渠道；许可证与分发方式（D6）仍待定；Android CI 仅产出 debug APK artifact（草稿 Release 工作流见 Unreleased）。
- **真机首轮验收已完成（2027-01-01）**：Redmi K70 至尊版（Android 17/API 37，1220×2712，520dpi）完成模拟中继全流程与真实插件 v0.1.0-preview.3 只读联调；**未验证**：真实 DSH 写操作（发送/取消/改真实会话设置）、真实 DSH 上的 D1 自动滚动（仅模拟中继复测）、横屏、系统字体缩放、IME/键盘 insets、弱网/断网长时重连、进程被杀恢复、加载更早到底、工具卡展开、空剪贴板、通知推送、长会话帧率/内存量化。
- **未验证边界**：Keystore 密钥失效/轮换、证书轮换、IPv6、多设备并发、release 签名与分发；详见 [`docs/TESTING.md`](docs/TESTING.md) 与 [`docs/SECURITY.md`](docs/SECURITY.md)。
- **首版不做**：中继/外网、iOS、语音输入、附件/图片上传、通知推送、QR 扫码、新建/删除会话、多用户、应用商店上架、手工 host/port 输入、应用锁/生物识别。

## 初始提交

- 2026-12-31：创建仓库并添加 README（`dc23eb9`）。
- 2026-12-31：文档体系基线（`1780c45`）。
- 2026-12-31：补充子代理分派与复用规则（`4aac300`）。
