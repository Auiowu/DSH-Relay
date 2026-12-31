# DSH Relay

> 连接远程电脑上 DeepSeek Harness（DSH）的手机 APP。

## 状态

- **阶段**：Phase 0 文档基线已完成；Phase 1 方案决策待开始。
- **实现**：尚无 APP 代码、尚无技术栈或构建配置、没有可安装的安装包。当前仓库只有文档。
- **未定**：目标平台、技术框架、连接模型、MVP 功能范围、配对认证方式、推送与分发方式、许可证（见 [`docs/DECISIONS.md`](docs/DECISIONS.md) 与工作区根目录的 `PLAN.md`）。

## 定位

- 安装在手机上，配合 DSH 插件连接并操作远程电脑上的 DSH。
- 与插件仓库 [Auiowu/dsh-plugin-relay](https://github.com/Auiowu/dsh-plugin-relay) 配合工作；两端协议与连接方式尚未确定。
- 不包含插件端代码；不直接访问远程电脑文件系统，不绕过 DSH 权限与审批。

## 文档导航

| 想了解 | 先读 |
| --- | --- |
| AI 在本仓库工作的硬规则 | [`AGENTS.md`](AGENTS.md) |
| 新加入的 AI 如何快速接手 | [`docs/AI_ONBOARDING.md`](docs/AI_ONBOARDING.md) |
| 目录与文档结构 | [`docs/PROJECT_STRUCTURE.md`](docs/PROJECT_STRUCTURE.md) |
| 产品目标、候选场景与边界 | [`docs/PRODUCT.md`](docs/PRODUCT.md) |
| App 侧架构现状、平台候选与待决问题 | [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) |
| 本仓库已确认的决定 | [`docs/DECISIONS.md`](docs/DECISIONS.md) |
| 分阶段里程碑 | [`docs/ROADMAP.md`](docs/ROADMAP.md) |
| 贡献流程与提交约定 | [`docs/CONTRIBUTING.md`](docs/CONTRIBUTING.md) |
| 移动端威胁与安全要求（未实现） | [`docs/SECURITY.md`](docs/SECURITY.md) |
| 测试策略、真机矩阵与证据要求 | [`docs/TESTING.md`](docs/TESTING.md) |
| 变更记录 | [`CHANGELOG.md`](CHANGELOG.md) |

## 当前可以做什么

- 阅读文档、补充方案对比、记录待决问题、修正文档错误。
- 在用户明确确认平台和方案前，不初始化项目脚手架、不新增实现代码、不引入框架依赖。

## 许可证

尚未选择许可证（待定，见工作区根 `PLAN.md` D6）。在许可证确定前，默认保留所有权利，不视为开源许可。
