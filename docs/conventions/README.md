# 规范索引（docs/conventions）

本目录是 `springboot-script` 全部**规范性约束**的唯一正文。根 `AGENTS.md` 只保留「入口 + 命令 + 架构大图 + 索引」，具体规则以这里为准。

## 目录

| 文档 | 内容 | 来源 | 优先级 |
|---|---|---|---|
| [`modeling/domain-modeling.md`](modeling/domain-modeling.md) | 模型设计规范：分层依赖、值对象/实体、构造与工厂、行为状态、命名、脚本契约、时间与副作用 | 改编自 `hr-domain` 建模规范（issue #27） | P0 / P1 |
| [`workflow/github-issue.md`](workflow/github-issue.md) | GitHub Issue 标准处理流程：8 步 + 红线 + 提交/回复格式（含分支与 worktree 纪律） | 改编自 `flow-engine` Issue 规范 | 最高 |

## 优先级图例

- **P0**：违反就会埋 bug，新增代码必须遵守；存量按模块逐步还债。
- **P1**：应当遵守，评审时以它为准；存量允许有回流，但新代码不得扩大缺口。
- **P2**：建议项，可按场景取舍。
- **最高**：流程红线，任何任务（含 issue 处理）不得违反。

## 冲突处理顺序

1. 用户（维护者）当场明确的指示；
2. `workflow/github-issue.md` 的硬性红线（`main` 人工控制、`dev` 仅作基线、worktree 交付）；
3. 模型设计规范（P0 → P1 → P2）；
4. 根 `README.md`、`docs/design.md`、`examples/README.md` 只补充能力与实现细节，不得与上述规范冲突。

## 修改方式

规范变更走正常提交：改本目录 → 同步根 `AGENTS.md` 索引（如涉及入口变化）→ 在提交信息里说明依据（issue 编号或维护者裁决）。与其他文件冲突时，以本目录正文为准。
