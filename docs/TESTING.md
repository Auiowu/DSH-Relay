# 测试与验证 — 手机端

> 更新日期：2027-01-01  
> 当前状态：首版 Android 已实现；自动化测试、lint 与 debug 构建在 Android CI 通过。真机、真实局域网端到端与性能尚未验证。

## 1. 环境要求

- JDK 17、Android SDK platform 35、build-tools 35.0.0；Gradle 使用仓库 wrapper（8.11.1，带分发 SHA-256 校验）。
- 本地 SDK 路径写入 `local.properties`（已在 `.gitignore`，不提交）；CI 在 `ubuntu-latest` 上通过 `sdkmanager` 安装 platform 35 与 build-tools 35.0.0。
- 在仓库根目录执行命令；Windows 将 `./gradlew` 换成 `gradlew.bat`。

## 2. 构建、测试与 lint 命令

```bash
# 完整门禁：三模块单元测试 + 两模块 lint + assembleDebug
./gradlew --no-daemon --stacktrace \
  :core:protocol:test \
  :core:data:testDebugUnitTest \
  :app:testDebugUnitTest \
  :core:data:lintDebug \
  :app:lintDebug \
  :core:data:assembleDebug \
  :app:assembleDebug
```

也可以按模块运行：

```bash
./gradlew --no-daemon :core:protocol:test
./gradlew --no-daemon :core:data:testDebugUnitTest :core:data:lintDebug :core:data:assembleDebug
./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

- debug APK 输出：`app/build/outputs/apk/debug/app-debug.apk`（不提交仓库）。
- 当前未配置 release 签名、未验证 release 构建；`app/build.gradle.kts` 的 release 未启用 minify。

## 3. 测试结果（2027-01-01，`main` = `7183911`）

| 模块 / 任务 | 结果 | 说明 |
| --- | --- | --- |
| `:core:protocol:test` | 47 项通过 | 5 个测试文件（PairingUri、指纹、SettingsPatch、协议版本、vendor fixtures） |
| `:core:data:testDebugUnitTest` | 65 项通过 | 7 个文件（HttpRelayApi、PinnedTls、WsClient、SessionProjection、RepositoryFlow 等），使用 MockWebServer/自签 TLS/内存桩；不含 Android Keystore/Room 真机测试 |
| `:app:testDebugUnitTest` | 51 项通过 | 6 个文件：`AppViewModelTest` 7、`PairingViewModelTest` 9、`HomeViewModelTest` 4、`SessionDetailViewModelTest` 18、`PureLogicTest` 13、`TestSupport`（桩） |
| 合计 | **163 项通过** | 47 + 65 + 51 |
| `:core:data:lintDebug` | 0 errors；3 warnings | 告警与有意同步的提交/常量及自定义 trust manager 相关，属已知；具体以 CI 日志为准 |
| `:app:lintDebug` | 0 errors；1 warning（`ObsoleteSdkInt`） | 提示 `mipmap-anydpi-v26` 可合并；保留标准自适应图标目录 |
| `:core:data:assembleDebug`、`:app:assembleDebug` | 成功 | CI 上传 `dsh-relay-debug-apk` artifact（保留 14 天） |

### CI 运行记录

工作流：`.github/workflows/android.yml`（Android CI），触发 `pull_request`（到 `main`）、`push`（到 `main`）、`workflow_dispatch`；JDK 17（Temurin），安装 Android SDK platform 35、build-tools 35.0.0、platform-tools，校验 Gradle wrapper，运行第 2 节命令并上传 debug APK。

| 事件 | 分支 / PR | headSha | 结果 | run |
| --- | --- | --- | --- | --- |
| pull_request | #2 `feat/android-core` | `4a1dd7a` | success | [53102368987](https://github.com/Auiowu/DSH-Relay/actions/runs/53102368987) |
| pull_request | #3 `feat/android-ui` | `bfd3968` | success | [53103449773](https://github.com/Auiowu/DSH-Relay/actions/runs/53103449773) |
| push | `main` | `7183911` | success | [53103921717](https://github.com/Auiowu/DSH-Relay/actions/runs/53103921717) |
| push | `main` | `dbe507a` | success | [53105790965](https://github.com/Auiowu/DSH-Relay/actions/runs/53105790965) |

注：`4a1dd7a`、`bfd3968` 是 PR #2、#3 原评审 head 的历史 PR 分支提交（squash 合并前），不在当前 `main` 历史中；当前 `main` 上的合并提交分别为 `19ba8bd`、`7183911`。

合入记录：PR #1（`dccaa36`，工程地基与 CI）、PR #2（`19ba8bd`，协议与数据核心）、PR #3（`7183911`，Compose 界面与交互）、PR #5（`dbe507a`，Android 草稿 Release 工作流）。

### Release Android（草稿发布）工作流

工作流文件：[`../.github/workflows/release.yml`](../.github/workflows/release.yml)（name `Release Android`），触发 `push` tag `v*` 与 `workflow_dispatch`；权限顶层 `contents: read`，仅 `release` job 为 `contents: write`。

- **build job**（`ubuntu-latest`，JDK 17 / Android SDK 35，Gradle wrapper 校验）：执行与第 2 节相同的 `:core:protocol:test`、`:core:data:testDebugUnitTest`、`:app:testDebugUnitTest`、`:core:data:lintDebug`、`:app:lintDebug`、`:core:data:assembleDebug`、`:app:assembleDebug`；把 `app-debug.apk` 重命名为 `dsh-relay-<tag 或 7 位 short sha>-debug.apk`，上传 artifact `dsh-relay-debug-apk`（保留 14 天）。
- **release job**（`Draft GitHub pre-release (tags only)`）：仅在 `push` 事件且 `ref_type == tag`、`refs/tags/v*` 时运行；下载 artifact 后用 `gh` 创建**草稿** GitHub pre-release（`--draft --prerelease --generate-notes`，标题 `DSH Relay <tag> (debug build)`，附 debug APK）；若同 tag 已存在 Release（草稿或正式）则拒绝覆盖并失败。
- **手动 `workflow_dispatch` 或普通 push 只构建并上传 artifact，不创建 Release。**
- **未配置签名密钥/正式签名**（仅 debug 构建）；D6 分发仍待定。

| 事件 | 分支 / ref | headSha | 结果 | run | 说明 |
| --- | --- | --- | --- | --- | --- |
| workflow_dispatch | `main` | `dbe507a` | success | [53105867676](https://github.com/Auiowu/DSH-Relay/actions/runs/53105867676) | 2027-01-01 冒烟：`Build, test and prepare debug APK` 成功；`Draft GitHub pre-release (tags only)` 被 skipped；`gh release list` 为空（未创建任何 Release） |

**未验证**：真实 `v*` tag push 触发 `release` job 创建草稿 Release 的路径尚未实测，不能据冒烟结果写成已验证。


## 4. 覆盖范围

| 范围 | 覆盖内容 | 测试位置 |
| --- | --- | --- |
| 协议解析与契约 | `PairingUri` 合法/非法主机、端口、指纹、配对码、重复参数、编码、错误不回显配对码；证书指纹 SHA-256、十六进制解析、常量时间比较；`SettingsPatch` 缺失 vs 显式 null、空补丁拒绝；协议版本；vendor fixtures（28 valid、5 invalid）反序列化与未知字段/未知枚举容忍；客户端/服务端帧编码 | `core/protocol/src/test/kotlin/com/dshrelay/protocol/` |
| REST | 协议头与 Bearer 头、缺失令牌不发请求、路径/查询参数编码、pair 请求体、错误码与 HTTP 回退、非 JSON/空响应、发送/取消/设置/配对解除 | `core/data/src/test/.../HttpRelayApiTest.kt` |
| TLS pin | 匹配指纹接受、不同指纹拒绝、指纹替代系统主机名校验、trust manager 只校验叶证书、自签证书指纹派生、WS URL（IPv6 加括号、不含令牌） | `core/data/src/test/.../PinnedTlsTest.kt` |
| WebSocket | hello 首帧、20 s ping / 10 s pong、关闭码到重连/清凭据/升级/刷新的映射、HTTP 升级失败、退避与抖动、非预期帧 | `core/data/src/test/.../WsClientTest.kt` |
| 事件投影 | 快照连续应用、空快照、重复/缺口、未知事件消费 seq、未知角色/状态、delta 累积与最终消息覆盖、失败/取消状态、乐观消息替换与关联、草稿保留、工具 upsert、快照重置、历史前插 | `core/data/src/test/.../SessionProjectionTest.kt` |
| 仓库流程 | 配对成功/校验失败/坏协议或坏令牌、持久化与连接、恢复、刷新分页去重、快照订阅与 delta、缺口 resync 后重新订阅、`loadOlder`、发送乐观+幂等、失败重试复用 `clientMessageId`、取消与设置成功/不支持、`revokeAndForget` 在 unpair 失败时仍清理、WS 撤销与升级处理、`close` | `core/data/src/test/.../RepositoryFlowTest.kt` |
| App ViewModel 与纯逻辑 | 启动/恢复/重试/撤销提示、配对错误映射、主页刷新/状态、详情发送/停止/设置/加载更早/错误提示、连接 UI/时间/设备名/Markdown-lite 等纯逻辑 | `app/src/test/java/com/dshrelay/app/` |

未覆盖（必须诚实保留）：Compose 实际渲染与截图、真机输入法/滚动/fling、Android Keystore 真机行为、Room 真机迁移/并发、真实插件服务端契约联调、真实 TLS 证书链与轮换、局域网/弱网/断网、IPv6、多设备并发、后台/进程回收、性能与内存。

## 5. 尚未验证（截至 2027-01-01）

- 未在红米 K70 至尊版 / HyperOS 真机或任何模拟器上安装运行与截图：Compose 实际渲染/视觉验收、412×916 与字体缩放、IME/键盘 insets、深色主题实际效果均未验证。
- HyperOS 后台/前台切换、系统回收后恢复、锁屏与最近任务行为未验证；首版未做通知推送。
- 未与真实插件端在真实 DSH 运行时完成端到端联调：配对、会话、实时事件、发送、停止、设置、重连、撤销。当前网络测试均为 `MockWebServer` 自签 TLS + 内存桩。
- 真实 Android Keystore 写入/读取/清除、密钥失效处理、Room 真机读写/WAL 行为未验证。
- IPv6 局域网互联、多设备并发、弱网/断网/网络切换、进程被杀恢复未验证。
- 性能压测未做：长会话帧率、内存占用、冷启动耗时无实测数据。
- release 构建、签名、安装升级、混淆/裁剪未验证；未发布。Release Android 的 `v*` tag push 创建草稿 GitHub pre-release 的路径未实测（2027-01-01 仅手动 `workflow_dispatch` 冒烟 run 53105867676 success，`release` job 被跳过、未创建 Release）。

## 6. 设备与环境矩阵（待填写）

| 维度 | 计划覆盖 | 当前状态 |
| --- | --- | --- |
| 目标平台与系统版本 | Android，minSdk 26 / targetSdk 35；优先红米 K70 至尊版 / HyperOS | 未在真机/模拟器验证 |
| 测试设备 | 至少一款目标真机（记录型号、系统版本、屏幕尺寸） | 待测 |
| 网络条件 | 同一局域网 Wi-Fi、弱网、断网、网络切换；IPv6 | 待测 |
| 插件端环境 | 与插件仓库验证的 DSH 版本与操作系统对应，手机与电脑同一局域网 | 待联调 |
| 构建类型 | debug（Android CI / Release Android 产物）与 release（待配置签名后验证） | 仅 debug 经 CI 构建；草稿 Release 的 tag 路径未实测 |

开发机或模拟器通过只能作为开发证据，不能自动等同于目标真机全部通过。

## 7. 证据要求

- 记录：日期、设备/模拟器型号与系统版本、工具链版本、执行的命令或步骤、实际结果、与预期的差异。
- UI 变化附目标设备或模拟器的实际截图（脱敏），并注明模拟器还是真机；设计稿不能冒充运行结果。
- 测试失败写失败与复现方式；修复后重跑并保留新结果。
- 不在证据中粘贴真实令牌、配对码、私有会话原文或本机绝对路径。
- 文档改动可做的检查：仓库内相对链接与锚点可解析、文中版本/测试数量/CI run 与代码及 Actions 一致、未验证项未被写成已验证。
