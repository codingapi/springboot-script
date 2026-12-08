# GitHub Issue 标准处理流程

> 来源：改编自 `flow-engine` 的 `docs/conventions/workflow/github-issue.md`，按 `springboot-script` 的仓库形态适配（前端在同仓库 `examples/script-console`，不是子模块）。
> 适用范围：`codingapi/springboot-script` 的**所有 GitHub issue**。
> 优先级：最高（与分支红线同级，冲突时以本文件硬性红线为准）。

## 解决什么问题

不遵守此流程会导致：

- 问题分析结论只留在本地，issue 参与者无法同步进展；
- 直接在主干工作区改代码，污染工作区、难以回滚和并行处理多个 issue；
- 修复完成后 issue 长期悬空，无法追溯「哪个提交解决了哪个 issue」；
- 分支、worktree、合并目标不统一，发布时遗漏改动。

## 核心原则

1. **分析可以不开 worktree，改代码必须开**：定位阶段只读代码即可；一旦确定要修改，必须新建 git worktree + 特性分支。
2. **先回复，再动手**：定位到问题后，先在对应 issue 回复根因与处理方案。
3. **dev 只作为基线，不参与交付**：worktree 基于 `dev` 代码创建；修复提交、推送与 issue 关联全部发生在该 issue 的特性分支上。完成后**不合并 `dev`**，是否合并由人工决定，助手只在任务完成时提示分支与 PR 链接。
4. **`main` 不得由 AI 写**：不提交、不推送、不 reset/merge/rebase `main`；进入 `main` 只能由人工通过 PR 合并。
5. **提交即关联 issue**：提交信息使用 `Closes #<id>` 关联；是否已真正关闭取决于是否进入默认分支（`main`），未自动关闭时由维护者确认后手动关闭。
6. **推送后再回复**：特性分支推送到 GitHub 之后，才在 issue 回复修复内容、提交与验证结果；**未推送前不得发布完成回复**（定位回复不受此限）。
7. **回复必须可追溯代码**：只要回复内容涉及代码改动，就必须附上「仓库 + 分支 + 提交号（SHA）」，有 PR 时附 PR 链接。未涉及代码改动（纯分析、纯文档结论）时才可省略，并说明没有代码提交。
8. **与用户沟通及编写文档时，所有内容必须使用中文表述**。

## 标准步骤

### 1. 读取 issue

```bash
gh issue view <id> --repo codingapi/springboot-script \
  --json number,title,state,labels,body,comments,author,createdAt
```

### 2. 定位问题（可不建 worktree）

- 使用代码搜索、文档（根 `README.md`、`docs/design.md`、`docs/conventions/`）定位根因；
- 明确影响范围：哪个模块（annotation / framework / infra / interface / starter）、哪种脚本字段模式（KEY / CONTENT / REF）、是否涉及新接口 `/api/script/*` 或旧兼容层 `/api/groovy-script/*`、是否涉及前端维护台 `examples/script-console`；
- 判断是否属于已有能力缺陷，优先复用既有机制（Context / 端口 / 拦截器 / 批量存储）而非新增。

### 3. 回复 issue（定位结论）

将以下内容整理为中文评论：

- 问题原因（引用具体类/文件/方法）；
- 影响范围（哪些模块、模式、接口、版本）；
- 处理方案（改动点、接口/配置变化、兼容性——特别注意旧接口兼容层与存量 KEY 模式数据不受影响）；
- 交付方式（基于 `dev` 的特性分支名，完成后由维护者合并）；
- 若本次回复引用了已经存在的代码提交（例如复用其他 issue 的修复），同样要附上对应分支与提交号。

```bash
gh issue comment <id> --repo codingapi/springboot-script --body-file /tmp/issue-<id>-analysis.md
```

### 4. 创建 worktree 与特性分支

`.worktrees/` 已被 `.gitignore` 忽略：

```bash
git worktree add .worktrees/issue-<id> -b feature/issue-<id>-<slug> dev
cd .worktrees/issue-<id>
```

命名约定：`feature/issue-<issue编号>-<简短英文描述>`。

> worktree 仅以 `dev` 代码为**基线**；创建之后的所有提交、推送与 issue 关联都只发生在该特性分支上，`dev` 不参与交付。

### 5. 修复与验证（TDD）

- 先补测试（红灯），再实现（绿灯），最后重构；
- 后端（仓库根目录，无 wrapper，直接用 `mvn`）：

  ```bash
  mvn clean test                                        # 全量测试
  mvn -pl <module> -am test                             # 单模块（-am 连带上游）
  mvn -pl <module> -am test -Dtest=SomeTest             # 单个测试类
  mvn -pl <module> -am test -Dtest=SomeTest#someCase    # 单个测试方法
  mvn -P travis verify                                  # CI 口径：测试 + 覆盖率门槛
  ```

  `-Dtest=` 过滤不到用例时 surefire 直接 BUILD FAILURE，忽略要加 `-Dsurefire.failIfNoSpecifiedTests=false`；
- 前端（`examples/script-console`，worktree 无 `node_modules`，先装依赖）：

  ```bash
  npm ci
  npm run build        # tsc --noEmit + vite build
  ```

  **改了 `.tsx`/`.ts` 必须重新构建并提交 `dist/`**：CI 的 `Frontend (React)` job 会比对产物与源码是否同步，产物入库是离线打包的前提；
- 涉及 `examples` 三个示例应用的改动，跑对应示例的契约测试（它们断言「照抄示例能不能跑通」）；
- **修改代码后必须本地编译/测试通过**，失败项如实报告，不得声称已验证。

### 6. 推送特性分支到 GitHub（任务到此结束）

```bash
git push -u origin feature/issue-<id>-<slug>
```

- 只推送该 issue 的特性分支，`dev` 保持不动，是否合并由人工决定；
- 禁止推送到 `dev` / `main`，禁止在本地合并 `dev`；
- 任务完成提示中给出分支地址与 PR 链接即可，不代为合并；
- 推送后可清理本地 worktree（`git worktree remove <path>`），分支保留。

### 7. 提交信息与 issue 关闭

提交信息格式：

```
fix: <一句话描述> (<关联范围>)

<可选的改动说明>

Closes #<id>
```

- `Closes #<id>` 只在提交进入**默认分支**（`main`）时由 GitHub 自动关闭；
- 推送到特性分支不会关闭 issue；特性分支合并到 `dev` 后仍保持打开，待 `dev → main` 合并时自动关闭；
- 如需提前关闭，必须由维护者确认后执行 `gh issue close <id>`，不得擅自关闭。

### 8. 推送后回复 issue

**前置条件：特性分支已推送到 GitHub**。未推送前只可说明「修复已提交到本地特性分支，待推送」，不得发布完成结论。

回复内容包含：

- 根因与最终方案（与步骤 3 的差异）；
- 变更文件/能力（新增公共 API、接口/配置变化）；
- 验证结果（测试用例数、构建结果、覆盖率门槛是否通过）；
- **代码提交清单（必填，涉及代码改动时）**：列出 `仓库 / 分支 / 提交号(SHA) / PR 链接`，例如：

  ```
  - codingapi/springboot-script：feature/issue-<id>-<slug> @ 0f1aadb9（PR：#123）
  ```

  仅有分析结论、没有代码提交时，注明「本次无代码提交」；
- 升级/兼容提示（如有行为变更：旧接口兼容层、存量 KEY 数据、配置默认值是否受影响）。

## 禁止事项

- 不得向 `dev` / `main` 推送，不得在本地合并 `dev`（是否合并由人工决定）；
- 不得对 `main` 执行 reset / merge / rebase 等任何写操作；
- 特性分支推送是标准步骤，但推送前必须确认远程分支名，避免误推；
- 不得在主工作区（非 worktree）直接修改业务代码；
- 不得跳过测试与编译验证；
- 不得在特性分支推送前发布完成回复（定位回复不受此限）；
- 不得在代码未进入默认分支前擅自关闭 issue；
- 不得改前端源码却不提交重建后的 `dist/`。

## 检查清单

- [ ] issue 已读取并确认现状
- [ ] 定位结论已在 issue 回复
- [ ] worktree + 特性分支已创建（基于 `dev`）
- [ ] 测试先行且全量通过，构建通过（涉及覆盖率门槛时跑 `mvn -P travis verify`）
- [ ] 前端改动已重建并提交 `dist/`（如涉及）
- [ ] 特性分支已推送到 GitHub（`dev` / `main` 未改动）
- [ ] 提交信息包含 `Closes #<id>`
- [ ] 推送后已在 issue 回复修复与验证结果
- [ ] 回复中已附代码提交清单（仓库 / 分支 / 提交号 / PR 链接；无代码改动已注明）
