# Protocol vendor / 协议契约快照来源

本目录（`:core:protocol`）的测试资源是插件仓库协议契约的只读快照：

- 来源仓库：`Auiowu/dsh-plugin-relay`（`dsh-plugin-relay/`）
- 来源路径：`protocol/`
- 协议版本：`v1`（`1`）
- 被 vendor 的提交：`c773a9fe4445f57c0b1e6fbaed24ad5a2f790c6f`（2027-01-01 评审澄清 P1–P10 合并后的 `main`）
- 基线提交：`90e180d`（v1 初版契约）

## 快照内容

| 位置 | 来源 | 说明 |
| --- | --- | --- |
| `core/protocol/src/test/resources/protocol-fixtures/v1/` | `protocol/fixtures/v1/` | 28 个 valid fixture、5 个 invalid fixture 与 `manifest.json`，用于契约反序列化测试 |
| `core/protocol/src/test/resources/protocol-schema/v1/` | `protocol/schema/v1/` | 三份 JSON Schema 快照（只读参考，不在本仓库重定义权威） |

本仓库不复制/改写 `protocol/v1.md` 作为第二份权威；实现以插件仓库 `protocol/` 为准。权威契约更新时，先合并插件仓库 PR，再在本仓库单独提 PR 更新上述快照与提交哈希（不得先改 vendor 再反向要求插件适配）。

## 同步方式（维护者）

```powershell
# 在插件仓库抓取最新 main（如需绕过失效代理）
git -C <plugin-repo> -c "http.https://github.com.proxy=" fetch origin
# 把 protocol/fixtures/v1、protocol/schema/v1 导出并覆盖到本目录
git -C <plugin-repo> archive -o <tmp>/proto.zip origin/main protocol/fixtures/v1 protocol/schema/v1
Expand-Archive <tmp>/proto.zip <tmp>
Copy-Item -Recurse -Force <tmp>/protocol/fixtures/v1/* core/protocol/src/test/resources/protocol-fixtures/v1/
Copy-Item -Recurse -Force <tmp>/protocol/schema/v1/* core/protocol/src/test/resources/protocol-schema/v1/
```

## 实现对齐的澄清语义（c773a9fe）

- 未知事件 `type`、未知字段、未知枚举值不崩溃：未知 `type` 仍按 `seq` 消费并推进 `lastAppliedSeq`，不触发重同步；`SessionEvent.raw` 保留原始 JSON。
- WS：upgrade 前认证失败为 HTTP 401（清令牌回配对）；在线撤销为 close 4403（清令牌回配对）；成功 upgrade 后 5 s 缺首帧为 4408（仅退避重连，不清令牌）；hello 版本为整数≠1 → error(version_unsupported)+close 4426；其余首帧非法 → invalid_request+1008；v1 成功 upgrade 后不发送 4401（客户端把 401 类失败内部映射为 4401 语义）。
- REST 请求体上限 128 KiB；`text` ≤ 16384 Unicode 码点；JSON 以 UTF-8 原始输出（不手工转义非 ASCII）。
- URL/query 中的 token 永不使用，认证只用 `Authorization: Bearer` 头。
- 设置：PATCH 中与当前相同的 `modelId` 不算变更；模型不支持推理却传非空 `reasoning` → 409 `not_supported`；`SettingsPatch` 区分字段缺失与显式 `null`。
