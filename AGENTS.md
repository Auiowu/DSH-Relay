# AGENTS.md — DSH Relay（手机端）

本文件适用于 `DSH Relay` 仓库（本地目录名含空格，GitHub 仓库为 `Auiowu/DSH-Relay`）。工作区根目录的 `AGENTS.md` 与全局 `~/.dsh/AGENTS.md` 同时有效；发生冲突时，优先级为：用户当轮明确要求 > 全局规则 > 工作区根 `AGENTS.md` > 本文件。

## 先读什么

1. [`README.md`](README.md)
2. [`docs/AI_ONBOARDING.md`](docs/AI_ONBOARDING.md)
3. [`docs/DECISIONS.md`](docs/DECISIONS.md)
4. [`docs/PROJECT_STRUCTURE.md`](docs/PROJECT_STRUCTURE.md)
5. 涉及设计或安全时再读 [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)、[`docs/PRODUCT.md`](docs/PRODUCT.md)、[`docs/SECURITY.md`](docs/SECURITY.md)

## 当前阶段硬约束

- 当前是文档与规划阶段（2026-12-31）。**用户明确确认平台与方案前，不写 APP 实现代码、不初始化任何框架或项目脚手架、不生成原生工程、不添加依赖或构建配置。**
- 目标平台、框架、连接模型、功能范围、协议、认证方式等均为「待定」。可以对比候选，不能替用户选型。
- 文档中的能力状态必须真实：没有在目标平台实际运行验证的内容不得写「已实现」「可用」「已验证」。
- 本仓库是独立 GitHub 仓库，文档应自包含；不要用会失效的相对链接指向工作区根目录或其他子目录。引用工作区文档时写文档名，引用插件端时用 GitHub 链接。

## 手机端工程规则（方案确认后同样适用）

- 开始实现前先确定目标平台与框架（记录在 [`docs/DECISIONS.md`](docs/DECISIONS.md)），再初始化脚手架；不在一个仓库里并排堆多套未选定框架。
- 所有安装、构建、测试、打包命令必须在目标环境实际运行后写进 README / CONTRIBUTING；不写未验证的命令。
- 管理好生成物与原生工程：按所选框架约定决定哪些文件提交、哪些忽略；不把构建产物、缓存或本地 SDK 路径提交进仓库。
- 平台权限（通知、相机/相册用于扫码、生物识别等）按最小必要申请，并在没有权限时提供可用的降级路径。
- 处理后台/前台切换、弱网、断线重连和系统回收；不假设 APP 一直在前台运行。
- 适配不同屏幕尺寸与方向、深色模式（若产品需要）、系统字体缩放；关键操作有可访问性标签。
- 新增依赖说明用途、维护状态、许可证与安全影响；不引入来源不明或停止维护且无替代的依赖。

## 安全红线

- 设备凭据、会话数据、配对材料不写入明文日志、崩溃上报、剪贴板或普通偏好存储；移动端使用系统安全存储（iOS Keychain、Android Keystore 等，按最终框架落地）。
- 生产构建不得绕过 TLS 证书校验、不得默认允许明文 HTTP；不写死测试后门、通用口令或调试开关。
- 深链 / Universal Link / App Link 的参数一律视为不可信输入；配对令牌不长期暴露在 URL 中。
- 通知、最近任务缩略图、日志与截图不得默认暴露敏感会话内容或令牌。
- 不提交签名密钥、keystore、provisioning profile、服务账号 JSON、`.env` 或任何真实凭据。
- 不把插件端代码或中继服务端代码复制进本仓库。

## 文档维护

- 语言：面向用户的文档用简体中文；命令、代码、路径、专有名词保留原文。
- 日期统一 `YYYY-MM-DD`；链接用相对路径；外部事实注明来源。
- 技术选型或交互方案确认后，同步更新 [`docs/DECISIONS.md`](docs/DECISIONS.md)、[`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)、[`docs/PRODUCT.md`](docs/PRODUCT.md)、[`docs/ROADMAP.md`](docs/ROADMAP.md) 和受影响的安全/测试文档；涉及工作区级决定时同步根 `DECISIONS.md`。
- 代码落地后：新增/移动文件更新 [`docs/PROJECT_STRUCTURE.md`](docs/PROJECT_STRUCTURE.md)；用户可见变化更新 [`CHANGELOG.md`](CHANGELOG.md)；安全要求只有验证后才可从「计划」改为「已验证」。
- 截图、草稿、一次性脚本与调研资料放工作区 `Other/`，不放本仓库；稳定且属于交付物的素材才进入本仓库文档资源。

## 目录边界

- 只改本仓库文件；需要改插件端或工作区文档时单独处理，不在本仓库复制另一仓库的内容。
- 不要在外层工作区或其他目录误执行 `git init`；本目录已是独立仓库。

## Git 与交付约定

- 只 `git add` 本轮改动文件，禁止 `git add -A`；每个仓库本轮提交一次。
- 提交 message：首行 `<type>: <本轮目标>`，空行后分条说明哪个文件、改了什么、为什么。类型用 `docs` / `feat` / `fix` / `test` / `refactor` / `security` / `chore`。
- 不提交构建产物、依赖缓存、密钥、`.env`、日志或本地绝对路径；是否 push 以用户当轮要求为准。
- 不绕过失败的 hook；不改写已推送的共享历史。
- 收工前检查：文档/代码一致、测试证据真实、无敏感信息、`git status` 只包含预期改动。
