# AI 上手 — DSH Relay（手机端）

> 写给刚加入本仓库的 AI / 协作者。先读本文件恢复上下文，再按需进入细节文档。  
> 更新日期：2026-12-31

## 30 秒了解

- **这个仓库是什么**：连接远程电脑上 DeepSeek Harness（DSH）的手机 APP。
- **现在在哪**：刚建好仓库和文档，处于 Phase 0 → Phase 1；没有 APP 代码、没有选定平台或框架、没有可安装包。
- **谁定方案**：用户。手机平台、框架、交互范围、连接方式、配对认证、推送与分发都还没有确认；AI 负责整理选项和记录决定，不替用户拍板。
- **下一步**：用户给出方案方向 → 记录决策 → Phase 2 在目标平台做最小技术验证（构建、真机运行、安全存储、连接）→ 再写 MVP。

## 阅读顺序

1. 本文件。
2. [`../AGENTS.md`](../AGENTS.md)：硬规则（当前阶段不写实现、移动端安全红线、Git 约定）。
3. [`DECISIONS.md`](DECISIONS.md)：哪些已经确认、哪些仍待定。
4. [`PROJECT_STRUCTURE.md`](PROJECT_STRUCTURE.md)：文件在哪、改什么要同步什么。
5. 按任务继续读：[`PRODUCT.md`](PRODUCT.md)、[`ARCHITECTURE.md`](ARCHITECTURE.md)、[`ROADMAP.md`](ROADMAP.md)、[`SECURITY.md`](SECURITY.md)、[`TESTING.md`](TESTING.md)、[`CONTRIBUTING.md`](CONTRIBUTING.md)。
6. 需要工作区全局信息时，看上一级工作区的 `README.md`、`PLAN.md`、`docs/ARCHITECTURE.md`、`docs/GLOSSARY.md`（不随本仓库分发）。

## 当前可以安全做的事

- 阅读仓库、工作区文档与插件仓库（只读）。
- 把平台、框架、交互和 MVP 范围的选项与代价整理清楚，标明对插件端与协议的影响，交给用户选择。
- 修正文档错误、补充链接、维护结构说明。
- 在用户明确要求下，把调研结论写到工作区 `Other/reference/`。

## 现在不能做的事

- 不初始化任何手机项目脚手架、不选平台或框架、不写 APP 代码、不添加依赖或构建配置。
- 不把一个候选平台或框架写成结论；不因为熟悉某个框架就默认选它。
- 不向插件仓库复制代码，不私自定义最终协议。
- 不声称任何能力在真机上“能用”“安全”或“已验证”。

## 开始实现前必须确认的问题

| 问题 | 去哪里看 | 当前状态 |
| --- | --- | --- |
| 先做 Android、iOS 还是双平台？ | 工作区根 `PLAN.md` D3；[`ARCHITECTURE.md`](ARCHITECTURE.md) | 待定 |
| 用原生还是跨平台框架？ | [`ARCHITECTURE.md`](ARCHITECTURE.md)；[`DECISIONS.md`](DECISIONS.md) A-101/A-102 | 待定 |
| 连接模型怎么影响 App 网络层？ | 工作区根 `PLAN.md` D1；[`ARCHITECTURE.md`](ARCHITECTURE.md) | 待定 |
| MVP 要做哪些页面和操作？ | [`PRODUCT.md`](PRODUCT.md)；工作区根 `PLAN.md` D2 | 待定 |
| 首次配对与设备认证怎么交互？ | 工作区根 `PLAN.md` D4；[`SECURITY.md`](SECURITY.md) | 待定 |
| 是否做推送通知、后台保活边界是什么？ | [`PRODUCT.md`](PRODUCT.md)；[`ARCHITECTURE.md`](ARCHITECTURE.md) | 待定 |
| 如何分发（侧载、内测、商店）与许可证？ | 工作区根 `PLAN.md` D6；[`CONTRIBUTING.md`](CONTRIBUTING.md) | 待定 |

## 手机端的特别提醒

- 手机与桌面不同：屏幕小、网络会切换、系统会回收后台进程、权限需要用户授予；设计连接和状态时要按“随时可能断线、回到前台要能恢复”来考虑。
- 凭据与会话属于敏感数据：系统安全存储、日志脱敏、通知最小化展示是设计前提，不是收尾工作。
- 构建与发布链条较重（SDK、签名、真机/模拟器、商店或侧载）。平台决定后，先在 Phase 2 验证目标环境能否实际构建并安装到设备，再铺功能。

## 当用户确认一个方案时

1. 在 [`DECISIONS.md`](DECISIONS.md) 写清决定、备选和影响（跨仓库决定还要写工作区根 `DECISIONS.md`）。
2. 更新工作区根 `PLAN.md` 的待决策表与阶段；更新本仓库 [`ARCHITECTURE.md`](ARCHITECTURE.md)、[`PRODUCT.md`](PRODUCT.md)、[`ROADMAP.md`](ROADMAP.md)、[`SECURITY.md`](SECURITY.md)、[`TESTING.md`](TESTING.md) 中受影响的部分。
3. 涉及两端接口时，先在约定的权威位置写清契约，再写实现。
4. 从 Phase 2 技术验证开始，验证记录要有可复现步骤与真实结果，不把预期写成结果。

## 交付时的自检

- [ ] 是否只改了本仓库文件，工作区 `Other/` 的临时材料没有混入？
- [ ] 有没有把待定项误写成已确认，或把没跑过的构建/测试写成通过？
- [ ] 文档中新增的命令、路径、版本是否实际执行/核对过？
- [ ] 用户可见变化是否记入 [`../CHANGELOG.md`](../CHANGELOG.md)？
- [ ] 是否只 `git add` 了本轮文件并写好提交说明？
