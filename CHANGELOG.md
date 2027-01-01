# Changelog

本文件记录用户可见的变化。格式参考 Keep a Changelog；版本号遵循语义化版本（发布后启用）。

## [Unreleased]

### Added

- 2027-01-01：新增 `Release Android` 草稿发布工作流（`.github/workflows/release.yml`，触发 `push` tag `v*` 与 `workflow_dispatch`）：手动触发只构建、测试并上传 debug APK artifact（`dsh-relay-<tag 或 7 位 short sha>-debug.apk`，artifact `dsh-relay-debug-apk`）；仅 `v*` tag push 时由 `release` job 创建**草稿** GitHub pre-release（`--draft --prerelease --generate-notes`，标题 `DSH Relay <tag> (debug build)`，同 tag 已存在 Release 则拒绝覆盖）。冒烟：`main` 手动触发 run 53105867676 success（`Draft GitHub pre-release` 被 skipped，未创建任何 Release）；**真实 `v*` tag 路径未实测**。未配置签名密钥/正式签名，D6 分发仍待定。

### Notes

- 后续改动记录于此。

## [0.1.0] - 2027-01-01

首版 Android 切片（局域网直连）已实现并合入 `main`；**尚未发布、尚未真机验证**。

### Added

- **工程地基（PR #1，`dccaa36`）**：Android 多模块工程（`:app` / `:core:data` / `:core:protocol`），Gradle wrapper 8.11.1、版本目录、`.gitignore`/`.gitattributes` 与 Android CI 工作流。
- **协议与数据核心（PR #2，`19ba8bd`）**：协议 DTO/帧、`PairingUri` 严格解析、证书指纹（SHA-256 + 常量时间比较）、`SettingsPatch`、vendor fixtures/schema 契约测试；`RelayRepository` 契约与默认实现、TLS 指纹 pin、REST/WS（hello、心跳、关闭码、退避重连、重连补订、快照重同步）、事件投影、Room（WAL，5 张表）、Android Keystore AES-256-GCM 令牌库、发送幂等与设置降级、撤销清理。
- **界面与交互（PR #3，`7183911`）**：Compose 主题（浅/深/跟随系统并持久化）、配对页（粘贴 pairing URI、设备名、中文错误映射）、三 Tab 主界面（任务/项目/我的）、会话详情（流式消息、工具活动折叠、加载更早、停止、连接横幅、错误重试、自动滚底）、输入增强（折叠/展开输入卡，模型/推理等级/团队协作选择器与弹层，不支持时置灰提示）、自适应启动图标与向量图标。
- **测试与 CI**：`core:protocol` 47 + `core:data` 65 + `app` 51 = 163 项单元测试通过；`core:data:lintDebug` 与 `app:lintDebug` 0 errors；`assembleDebug` 成功；Android CI 上传 `dsh-relay-debug-apk` artifact（保留 14 天）。CI 记录：PR #2 run 53102368987 success、PR #3 run 53103449773 success、`main` push run 53103921717 success。
- **安全**：仅 HTTPS/WSS（禁用明文）；TLS 只信任配对 URI 中指纹匹配的叶证书、无系统 CA 回退；设备令牌存 Android Keystore（AES-256-GCM），SharedPreferences 仅存 IV 与密文；`allowBackup=false` 与 `dataExtractionRules` 排除备份/迁移；权限仅 `INTERNET` 与 `ACCESS_NETWORK_STATE`；`.gitignore` 忽略签名/密钥文件。

### Changed

- 仓库从“文档与规划”阶段进入正式制作阶段；协议唯一权威在插件仓库 `protocol/`（v1 + P1–P10 澄清），App vendor fixtures/schema 做契约测试（vendor 提交 `c773a9f`）。
- 文档同步更新为已实现架构、首版范围、测试证据与未验证清单。

### Known limitations / 未验证

- **未发布**：无 release 签名、无正式安装包或分发渠道；许可证与分发方式（D6）仍待定；Android CI 仅产出 debug APK artifact（草稿 Release 工作流见 Unreleased）。
- **未真机验证**：未在红米 K70 至尊版 / HyperOS 或模拟器上运行与截图；Compose 实际渲染、412×916 与字体缩放、IME/键盘 insets、HyperOS 后台行为均未验证。
- **未端到端联调**：未与真实插件端在真实 DSH 运行时完成局域网配对/收发/重连；真实 Android Keystore/Room 行为、IPv6、多设备并发、弱网/进程被杀恢复、长会话性能均未验证。
- **首版不做**：中继/外网、iOS、语音输入、附件/图片上传、通知推送、QR 扫码、新建/删除会话、多用户、应用商店上架、手工 host/port 输入、应用锁/生物识别。

## 初始提交

- 2026-12-31：创建仓库并添加 README（`dc23eb9`）。
- 2026-12-31：文档体系基线（`1780c45`）。
- 2026-12-31：补充子代理分派与复用规则（`4aac300`）。
