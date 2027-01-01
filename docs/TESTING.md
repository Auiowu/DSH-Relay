# 测试与验证 — 手机端

> 更新日期：2027-01-01  
> 当前状态：首版 Android 已实现；自动化测试、lint 与 debug 构建在 Android CI 通过；2027-01-01 完成真机首轮验收（Redmi K70 至尊版，Android 17）与 D1–D5 修复复测。真实 DSH 写操作、弱网/进程被杀恢复、性能量化等仍未验证。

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

## 3. 测试结果（2027-01-01，`main` = `82a4a44`）

| 模块 / 任务 | 结果 | 说明 |
| --- | --- | --- |
| `:core:protocol:test` | 47 项通过 | 5 个测试文件（PairingUri、指纹、SettingsPatch、协议版本、vendor fixtures） |
| `:core:data:testDebugUnitTest` | **71 项通过** | 7 个文件（HttpRelayApi、PinnedTls、WsClient、SessionProjection、RepositoryFlow 等）；较 65 项新增取消/失败清理等 6 项（PR #7）；使用 MockWebServer/自签 TLS/内存桩，不含 Android Keystore/Room 真机测试 |
| `:app:testDebugUnitTest` | **74 项通过** | 8 个测试类 + `TestSupport`：`AppViewModelTest` 7、`PairingViewModelTest` 9、`HomeViewModelTest` 4、`PureLogicTest` 13、`SessionDetailViewModelTest` 18、`PairingCopyTest` 3、`ScrollFollowControllerTest` 15、`VisibleTimelineTest` 5 |
| 合计 | **192 项通过** | 47 + 71 + 74 |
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
| pull_request | #7 `fix/cancel-streaming` | 原 PR head `06d4c50` | success | [53111893722](https://github.com/Auiowu/DSH-Relay/actions/runs/53111893722) |
| pull_request | #8 `fix/device-feedback` | 原 PR head `2159194` | success | [53113051097](https://github.com/Auiowu/DSH-Relay/actions/runs/53113051097) |
| pull_request | #9 `fix/user-scroll-follow` | 原 PR head `9eca4b7` | success | [53116075142](https://github.com/Auiowu/DSH-Relay/actions/runs/53116075142) |
| push | `main` | `82a4a44` | success | [53116851314](https://github.com/Auiowu/DSH-Relay/actions/runs/53116851314) |

注：`4a1dd7a`、`bfd3968` 以及 PR #7/#8/#9 的 PR head 均为原评审时的 PR 分支历史提交（squash 合并前），不在当前 `main` 历史中；当前 `main` 合并提交为 `0598af7`（#7）、`070b051`（#8）、`82a4a44`（#9）等。

合入记录：PR #1（`dccaa36`，工程地基与 CI）、PR #2（`19ba8bd`，协议与数据核心）、PR #3（`7183911`，Compose 界面与交互）、PR #5（`dbe507a`，Android 草稿 Release 工作流）、PR #6（`b5d7587`，发布工作流文档）、PR #7（`0598af7`，D2 取消/失败清理流式占位）、PR #8（`070b051`，D1/D3/D4/D5）、PR #9（`82a4a44`，D1 用户拖动后停止自动跟随）。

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
| 事件投影 | 快照连续应用、空快照、重复/缺口、未知事件消费 seq、未知角色/状态、delta 累积与最终消息覆盖、失败/取消状态、乐观消息替换与关联、草稿保留、工具 upsert、快照重置、历史前插；取消/失败回合的流式占位清理 | `core/data/src/test/.../SessionProjectionTest.kt` |
| 仓库流程 | 配对成功/校验失败/坏协议或坏令牌、持久化与连接、恢复、刷新分页去重、快照订阅与 delta、缺口 resync 后重新订阅、`loadOlder`、发送乐观+幂等、失败重试复用 `clientMessageId`、取消与设置成功/不支持、取消/失败清理、`revokeAndForget` 在 unpair 失败时仍清理、WS 撤销与升级处理、`close` | `core/data/src/test/.../RepositoryFlowTest.kt` |
| App ViewModel 与纯逻辑 | 启动/恢复/重试/撤销提示、配对错误映射、主页刷新/状态、详情发送/停止/设置/加载更早/错误提示、连接 UI/时间/设备名/Markdown-lite 等纯逻辑 | `app/src/test/java/com/dshrelay/app/` |
| 自动跟随（D1） | 用户拖动/惯性期间不自动拉回；稳定贴底后恢复跟随；发送/键盘/新消息的 pin 行为；加载更早不跳底 | `app/src/test/.../ScrollFollowControllerTest.kt`（15 项） |
| 时间线过滤（D5） | 过滤空正文且非流式的 assistant 消息；流式占位保留；工具/用户/通知始终可见 | `app/src/test/.../VisibleTimelineTest.kt`（5 项） |
| 配对帮助文案（D3） | 文案与插件 README/`docs/PLUGIN_DEV.md` §5、local-control 口令/`X-DSH-Relay-Local-Token` 说明一致，不回显敏感值 | `app/src/test/.../PairingCopyTest.kt`（3 项） |

未覆盖（必须诚实保留）：Compose 实际渲染与截图的自动化断言（真机首轮已人工验收部分界面）、真机输入法/滚动/fling 的自动化、Android Keystore 密钥失效/轮换与真机负向、Room 真机迁移/并发/损坏恢复、真实插件服务端契约的写路径联调、真实 TLS 证书链与轮换、弱网/断网长时间重连、IPv6、多设备并发、进程被杀/后台回收、性能与内存量化。

## 5. 真机验收记录（2027-01-01）

**设备与环境**：Redmi K70 至尊版（型号 2407FRK8EC，工程代号 rothko），Android 17 / API 37，屏幕 1220×2712，520dpi；通过 USB adb 安装修复版 debug APK（未配置 release 签名）。**性能观测**：冷启动约 537ms（多次冷启动无崩溃/ANR）；总 PSS 约 158MB（单次观测，非量化基准）。设备日志未发现崩溃/ANR/异常。

**测试用本地模拟中继**（真实插件 TLS/WSS server + FakeBackend，仅用于测试）覆盖：配对；任务列表；会话详情；发送、流式输出与取消；模型/推理/团队三弹层（含团队开关、并行上限 1–8 clamp、说明卡）；项目页与我的页；浅色/深色/跟随系统主题；应用重启后配对与主题保持；删除/断开配对。

**真实 DSH 只读联调**：使用真实 DSH 中已授权安装的插件 preview.2/preview.3，**只读、未发送真实消息、未修改真实会话设置**。结果：原生预览版配对成功（preview.3 配对 URI 的 host 正确指向默认路由所使用的物理网卡地址）；真实任务列表 10+ 条；真实会话历史加载约 2–4s，Markdown/工具卡正常渲染；无空白 DSH 气泡（D5 修复后仅剩连续 `run_code` 工具卡）；真实模型名（如 DeepSeek V4.1 Flash 1214，长名称省略）与推理档位（Off/Low/High/Max）显示正确；团队协作不支持时置灰；项目页 9 个真实工作区；“我的”页信息与“断开并忘记”撤销成功。真实 DSH 的所有测试设备配对均已撤销，App 当前未配对。

**缺陷修复与复测（D1–D5）**：

| 编号 | 旧版现象 | 修复与复测结果 |
| --- | --- | --- |
| D1 | 发送后不自动滚到底部 | 修复后发送自动跟随、流式跟随；快速 swipe 与慢速拖拽上移后，delta 与落定均不拉回（见工作区临时 QA 记录截图 73a/73b，不随仓库分发）；拖回底部后恢复跟随，再次发送自动贴底（73c）；加载更早不跳底。PR #9 修复用户拖动后停止跟随；PR #8 为初版+竞态修复。该路径在模拟中继复测通过；真实 DSH 写路径未验证 |
| D2 | 取消后流式占位卡仍显示“运行中” | 修复后快速取消（约 0.85s）占位消失、无半截文本、用户消息保留；模拟中继复测通过（PR #7，`SessionProjection` 清理流式占位） |
| D3 | 配对页旧帮助文案提示浏览器打开回环地址（实际会 403） | 改为说明按插件 README 与 `docs/PLUGIN_DEV.md` §5，带 local-control 口令（`X-DSH-Relay-Local-Token` 请求头）请求回环接口获取配对链接；复测通过（PR #8，`PairingCopy`） |
| D4 | 任务标题截断过早 | 使用 `weight(1f)` 后标题基本完整显示；复测通过（PR #8） |
| D5 | 真实 DSH 只有工具调用/空正文的 assistant 消息渲染为空白 DSH 卡片 | 过滤空正文且非流式的 assistant 消息后，真实 preview.3 历史仅剩连续 `run_code` 工具卡，无空白卡片；复测通过（PR #8，`VisibleTimeline`） |

**本轮未测**：横屏、系统字体缩放、冷启动内存/帧率的量化基准、弱网/断网长时间重连、加载更早到底、工具卡展开、空剪贴板、通知推送；真实 DSH 的写操作（发送消息、取消、修改真实会话设置）；真实 DSH 上的 D1 自动滚动（仅模拟中继复测）；Keystore 密钥失效/轮换、证书不匹配/轮换、IPv6、多设备并发、进程被杀恢复。

## 6. 尚未验证（截至 2027-01-01）

- 真实 DSH 写操作：发送消息、取消任务、修改真实会话设置未在真实 DSH 上验证（受只读限制）；真实 DSH 写路径上的自动滚动同样未验证。
- 横屏、系统字体缩放、IME/键盘 insets、412×916 布局；空剪贴板；推送通知（首版未做通知）。
- 弱网/断网/网络切换与长时间重连、进程被杀/后台回收后恢复；HyperOS 后台/前台行为未做系统化验收。
- 加载更早到底、工具卡展开的真机交互；长会话帧率、内存峰值、启动耗时的量化基准（仅单次冷启动约 537ms、PSS 约 158MB 观测）。
- 真实 Android Keystore 的密钥失效/轮换、证书不匹配/轮换/中间人负向场景、真机备份导出负向；Room 真机迁移/并发/损坏恢复。
- IPv6 局域网互联、多设备并发。
- release 构建、签名、安装升级、混淆/裁剪未验证；未发布。Release Android 的 `v*` tag push 创建草稿 GitHub pre-release 的路径未实测（2027-01-01 仅手动 `workflow_dispatch` 冒烟 run 53105867676 success，`release` job 被跳过、未创建 Release）。

## 7. 设备与环境矩阵

| 维度 | 计划覆盖 | 当前状态 |
| --- | --- | --- |
| 目标平台与系统版本 | Android，minSdk 26 / targetSdk 35；优先红米 K70 至尊版 / HyperOS | 真机首轮：Redmi K70 至尊版 2407FRK8EC，Android 17 / API 37（1220×2712，520dpi） |
| 测试设备 | 至少一款目标真机（记录型号、系统版本、屏幕尺寸） | 已测一台真机；其他机型/系统版本与模拟器未测 |
| 网络条件 | 同一局域网 Wi-Fi、弱网、断网、网络切换；IPv6 | 局域网配对/只读联调已测；弱网/断网/网络切换/IPv6 未测 |
| 插件端环境 | 与插件仓库验证的 DSH 版本与操作系统对应，手机与电脑同一局域网 | 真实 DSH + 已授权插件 preview.2/preview.3 只读联调通过；preview.3 为当前有效预发布（preview.1/.2 已作废） |
| 构建类型 | debug（Android CI / Release Android 产物）与 release（待配置签名后验证） | debug 已由 CI 构建并在真机安装；release 未验证；草稿 Release 的 tag 路径未实测 |

真机单次验收不能自动等同于所有设备与全场景通过。

## 8. 证据要求

- 记录：日期、设备/模拟器型号与系统版本、工具链版本、执行的命令或步骤、实际结果、与预期的差异。
- UI 变化附目标设备或模拟器的实际截图（脱敏），并注明模拟器还是真机；设计稿不能冒充运行结果。
- 测试失败写失败与复现方式；修复后重跑并保留新结果。
- 不在证据中粘贴真实令牌、配对码、私有会话原文、真实局域网 IP 或本机绝对路径。
- 文档改动可做的检查：仓库内相对链接与锚点可解析、文中版本/测试数量/CI run 与代码及 Actions 一致、未验证项未被写成已验证。
