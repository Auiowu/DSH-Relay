# AI 上手 — DSH Relay（手机端）

> 写给刚加入本仓库的 AI / 协作者。先读本文件恢复上下文，再按需进入细节文档。  
> 更新日期：2027-01-01

## 30 秒了解

- **这个仓库是什么**：连接远程电脑上 DeepSeek Harness（DSH）的 Android 手机 APP（Kotlin + Jetpack Compose），首版只做局域网直连。
- **现在在哪**：正式制作阶段（2027-01-01 起）。首版 Android 已合入 `main`（PR #1–#3）；真机首轮验收与 D1–D5 修复也已合并（PR #7/#8/#9，当前 `main` = `82a4a44`）。自动化测试 **192 项**通过（protocol 47 + data 71 + app 74），Android CI 通过，debug APK 由 CI 产出 artifact。
- **真机验收**：2027-01-01 在 Redmi K70 至尊版（Android 17/API 37，1220×2712，520dpi）完成首轮验收——测试用本地模拟中继跑通配对/列表/详情/发送/流式/取消/三弹层/项目/我的/主题/重启保持/断开；真实 DSH 中已授权安装的插件 v0.1.0-preview.3 完成只读联调（真实任务/历史/工具卡/模型推理档位/9 个工作区/撤销配对）。
- **还差什么**：真实 DSH 写操作（发送/取消/改真实会话设置）、真实 DSH 上的 D1 自动滚动（仅模拟中继复测）、横屏/系统字体缩放/IME、弱网/后台/进程被杀、加载更早到底/工具卡展开/性能量化；release 签名与分发（D6 待定，许可证待定）。首版仍不能写成“全部已验证”“已正式发布”。
- **谁定方案与发布**：许可证、分发渠道、是否上架等仍由用户决定；已接受工程决定见 [`DECISIONS.md`](DECISIONS.md)。

## 阅读顺序

1. 本文件。
2. [`../AGENTS.md`](../AGENTS.md)：硬规则（阶段、子代理、PR/CI 门禁、安全红线、路径隐私）。
3. [`DECISIONS.md`](DECISIONS.md)：已接受决定（A-001 起）与仍待定项。
4. [`PROJECT_STRUCTURE.md`](PROJECT_STRUCTURE.md)：实际目录、模块、测试与文档职责。
5. 按任务继续读：[`ARCHITECTURE.md`](ARCHITECTURE.md)、[`PRODUCT.md`](PRODUCT.md)、[`TESTING.md`](TESTING.md)、[`SECURITY.md`](SECURITY.md)、[`ROADMAP.md`](ROADMAP.md)、[`CONTRIBUTING.md`](CONTRIBUTING.md)。
6. 需要工作区全局信息时，看工作区根的 `README.md`、`PLAN.md`、`DECISIONS.md`、`docs/ARCHITECTURE.md`、`docs/GLOSSARY.md`（不随本仓库分发）。

## 当前可以安全做的事

- 阅读本仓库代码与文档；只读查看插件仓库及协议权威（<https://github.com/Auiowu/dsh-plugin-relay/tree/main/protocol>）。
- 在独立分支/独立 worktree 中修复 bug、补充测试、完善文档；按 PR 流程提交并由独立评审合并。
- 运行 Gradle 单测、lint、`assembleDebug`；在具备 JDK 17 与 Android SDK 35 的环境（`<android-env>`）执行。
- 在用户授权的范围内做真机/模拟器验收并记录证据；证据放仓库外工作区临时区，不提交截图与日志，除非是明确的仓库文档资源。
- 在用户明确要求下，把调研结论写到工作区临时区。

## 现在不能做的事

- 不未经授权把插件安装或启用到用户现有 DSH profile，不改用户 profile 或配置。
- 不提交密钥、令牌、`.env`、签名文件、构建产物、`local.properties` 或本机绝对路径。
- 不直接推送 `main`、不 force push、不绕过失败的 hook 或必需 CI 检查；不自行合并自己的 PR。
- 不把未在真机/真实环境验证的内容写成“已验证”“可用”“已发布”；不把自动测试当作用户端到端验收。
- 不向插件仓库复制本仓库代码，不私自定义协议；协议变更先改插件仓库 `protocol/`，再单独 PR 更新 vendor 快照。
- 不在提交、PR 描述、文档中写本机绝对路径、用户名或 worktree 绝对位置。

## 当前决定速查

| 问题 | 结论 | 详见 |
| --- | --- | --- |
| 平台与框架 | Android 首发，Kotlin + Jetpack Compose；`:app` / `:core:data` / `:core:protocol`；minSdk 26 / targetSdk 35 / JDK 17 | A-004 |
| 连接模型 | 局域网直连，HTTPS/WSS 同端口（默认 48765），不经过中继 | A-005 |
| 配对与凭据 | `dshrelay://pair?...` 配对 URI + 证书指纹 pin；设备令牌存 Android Keystore（AES-256-GCM） | A-005 |
| 协议权威 | 插件仓库 `protocol/`（v1 + P1–P10 澄清）；App vendor fixtures/schema 做契约测试 | A-006 |
| 首版范围 | 配对、连接、已有会话列表/详情实时输出、发送/停止、模型/推理/团队设置、主题、断开并忘记；不做中继/语音/附件/推送/扫码/新建删除会话等 | A-008、[`PRODUCT.md`](PRODUCT.md) |
| 验证状态 | 192 项单元测试（47+71+74）、lint 0 errors、assembleDebug 与 Android CI 通过；真机首轮验收完成（模拟中继 + 真实插件只读）；真实 DSH 写操作、弱网/后台、性能量化等未验证 | [`TESTING.md`](TESTING.md) |
| 许可证与分发（D6） | **待定**：无 release 签名、无正式分发；Android CI 产出 debug APK artifact，Release Android 在 `v*` tag push 时创建草稿 pre-release（仅 debug，tag 路径未实测；手动触发只出 artifact） | [`DECISIONS.md`](DECISIONS.md) |
| 通知与后台（A-107） | **待定**：首版不做通知 | [`PRODUCT.md`](PRODUCT.md) |

## 命令速查

```bash
# 仓库根目录；Windows 用 gradlew.bat
./gradlew --no-daemon :core:protocol:test :core:data:testDebugUnitTest :app:testDebugUnitTest :core:data:lintDebug :app:lintDebug :core:data:assembleDebug :app:assembleDebug
```

更多测试证据、CI run 与覆盖范围见 [`TESTING.md`](TESTING.md)。

## 手机端的特别提醒

- 手机与桌面不同：屏幕小、网络会切换、系统会回收后台进程、权限需要用户授予；连接、重连、草稿保留与状态恢复要按“随时可能断线”考虑。
- 凭据与会话属于敏感数据：Keystore、TLS pin、日志脱敏、备份排除、最小权限是硬约束。
- Android Keystore、Room、Compose 渲染、高刷/滚动、IME insets 与 HyperOS 后台行为无法用 JVM 单测替代，改动相关代码时必须说明未验证项。
- 首版不伪造未实现能力：不支持的能力入口应置灰/提示，而不是展示不可用控件。

## 改代码 / 改文档时的流程

1. 从最新 `main` 建独立分支并在独立 worktree 开发；写入范围不与其他模块重叠。
2. 涉及行为、架构、范围或安全要求变化时，先更新 [`DECISIONS.md`](DECISIONS.md)（必要时代理工作区级决定），再改实现与文档。
3. 新行为补测试；运行相关 Gradle 任务；协议/契约改动先合并插件仓库 PR 再更新 vendor 快照。
4. `git add` 仅本次文件，写清提交说明；推送分支并提 PR；由独立评审与 Android CI 通过后合并，不自行合并。
5. 同步文档：架构/数据流 → [`ARCHITECTURE.md`](ARCHITECTURE.md)；目录 → [`PROJECT_STRUCTURE.md`](PROJECT_STRUCTURE.md)；范围/状态 → [`PRODUCT.md`](PRODUCT.md)、[`ROADMAP.md`](ROADMAP.md)；测试/证据 → [`TESTING.md`](TESTING.md)；安全 → [`SECURITY.md`](SECURITY.md)；用户可见变化 → [`../CHANGELOG.md`](../CHANGELOG.md)。

## 交付时的自检

- [ ] 是否只改了本次写入范围内的文件；没有把构建产物、`local.properties`、密钥、截图或临时材料带进仓库？
- [ ] 是否有把待定项误写成已确认、把未验证项写成已验证，或把未跑过的构建/测试写成通过？
- [ ] 文档中新增的命令、路径、版本、测试数量、PR/Actions 引用是否实际核对过？
- [ ] 是否只 `git add` 了本次文件并写好提交说明？提交、PR、文档中是否没有本机绝对路径/用户名/worktree 绝对位置？
- [ ] 用户可见变化是否记入 [`../CHANGELOG.md`](../CHANGELOG.md)？
