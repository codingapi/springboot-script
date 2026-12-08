# AGENTS.md

本文件为 AI 编码助手（Claude Code / Codex / Cursor / Copilot / Kilo 等）在本仓库工作时提供指导。

**本文件是 AI 协作入口：仓库性质 + 常用命令 + 架构大图 + 规范索引。**
**详细规范正文在 [`docs/conventions/`](docs/conventions/README.md)。** 新增/修改约定时改 `docs/conventions/` 并在本文件索引中登记；与其他文件冲突时，以 `docs/conventions/` 正文为准。

## 仓库性质

`springboot-script` 是面向企业应用的 **Groovy 脚本能力框架**（`com.codingapi.script:1.0-SNAPSHOT`），Java 17 + Spring Boot 3.3.5，Maven 多模块。核心设计：脚本正文、类型元数据、业务字段三者解耦；脚本字段三种模式（KEY / CONTENT / REF）逐字段声明、可混用，数据库列始终存 key，模式互换不改表、不洗数据。

| 模块 | 定位 |
|---|---|
| `springboot-script-annotation` | 注解与编辑器 schema 模型，零运行时依赖（仅 `lombok:provided`） |
| `springboot-script-framework` | 纯能力层：值对象、schema 生成、上下文、执行器、缓存；不含 JPA、不依赖自动装配 |
| `springboot-script-infra` | JPA 实体、JDBC 仓储、Hibernate 拦截器、属性转换器、元数据注册器；`jakarta.persistence` 只在这一层 |
| `springboot-script-interface` | REST 接口（元数据、正文读写、校验、试运行），仅 Web 应用生效、可关闭 |
| `springboot-script-starter` | **全部自动装配**，业务引入这一个即可；集成测试与聚合覆盖率报告也在这里 |
| `examples` | 三个可运行示例（key / content / ref，端口都是 8090）+ React 脚本维护台 `script-console`；不发布，兼作 API 契约测试 |

能力细节、配置项、迁移指南与已知边界见根 [`README.md`](README.md)；架构与运行链路见 [`docs/design.md`](docs/design.md)。

## 常用命令

在仓库根目录执行（无 Maven wrapper，直接用 `mvn`）：

```bash
mvn clean test                                  # 全量构建 + 全部测试
mvn -pl springboot-script-framework -am test    # 只跑一个模块（-am 连带构建上游）
mvn -pl springboot-script-starter -am test -Dtest=SomeTest            # 单个测试类
mvn -pl springboot-script-starter -am test -Dtest=SomeTest#someCase   # 单个测试方法
mvn -P travis verify                            # CI 口径：测试 + 覆盖率门槛（jacoco:check 绑在 verify）
mvn -DskipTests package                         # 只编译
```

- `-Dtest=` 过滤不到用例时 surefire 直接 BUILD FAILURE；忽略要加 `-Dsurefire.failIfNoSpecifiedTests=false`。
- 覆盖率两道闸门：各模块 `jacoco:check`（门槛在父 pom 属性，模块可覆盖）+ Codecov 聚合（整体与新增代码 ≥ 70%，见 `codecov.yml`）；聚合报告由 starter 的 `report-aggregate` 产出。
- 示例应用：`mvn -pl examples/key-example spring-boot:run`（三个示例同端口 8090，同一时刻只能起一个）。
- 前端维护台（`examples/script-console`）：`npm ci` → `npm run build`（`tsc --noEmit` + `vite build`）；**`dist/` 产物入库，改了源码必须重建并提交 dist**，CI 的 `Frontend (React)` job 会比对同步性。

## 架构大图

### 1. 三对象模型与三条数据不变量

`ScriptMetadata`（标识 `type`，描述脚本怎么被调用，**纯内存不落库**）、`ScriptKeyRef`（标识 `key`，不可变正文 + 回填 key 的值对象）、`t_script_key`（脚本行：`meta_type` / `content` / `update_time` / `status`）。不变量：业务表脚本列**始终存 key**；正文只存在 `t_script_key`；元数据只存在内存。元数据由业务方 `ScriptMetadataProvider` 显式定义，启动时 `ScriptMetadataRegistrar` 收集，同 `type` 重复定义启动失败。

### 2. 三种字段模式（KEY / CONTENT / REF）

`String` + `@GroovyScript` = KEY（引用语义，不级联删除）；`String` + `mode = CONTENT` = 正文（拦截器回查历史 key，更新不换 key）；`ScriptKeyRef` = REF（零查询搬运 key，级联删除）。模式与类型冲突一律**启动期 fail-fast**。执行按模式挑入口：`scriptGateway.invoke / invokeKey / invokeField`；`invokeKey` 空 key 返回 `null`（没配）、key 不存在抛异常（脚本丢了），不静默降级。

### 3. 装配只在 starter，依赖单向

`starter → infra/interface → framework → annotation`。能力模块不提供自动装配；接口层逐个声明 `@Bean` + `@ConditionalOnMissingBean`，不扫包。框架实体/仓储包经 `ScriptJpaPackageRegistrar` 追加进 `AutoConfigurationPackages`，业务方无需 `@EntityScan`（显式写了 `@EntityScan` 则必须自己带上框架包）。

### 4. 生命周期挂载与副作用

脚本行读写走 Hibernate `Interceptor`（不是实体监听器、不在 Converter 里写库——flush 期追加写会被 `ActionQueue` 丢弃）；读方向靠 `AttributeConverter` + LRU 缓存。写入策略是**每次都写**（不做脏检查，避免静默丢数据）；缓存写后**失效**而非写缓存（事务回滚会留下脏正文）；多实例接 `ScriptCacheSynchronizer` 只广播 key。草稿是状态不是另一种 key（`DRAFT` → 业务落库自动晋升，TTL 清理只碰草稿）。文档型聚合（`@Lob` JSON）走 `GroovyScriptBatchStore`，只接受 REF。

### 5. REST 响应契约

新旧接口统一用 `com.codingapi.springboot.framework.dto.response` 信封（`Response` / `SingleResponse` / `MultiResponse`），**失败也是 HTTP 200**（兼容旧前端），`errCode` 稳定（`ScriptErrorCodes`）。异常处理器只作用于脚本自己的控制器，不用全局 advice。旧接口 `/api/groovy-script/*` 由兼容层保持原样，`legacy-api` 开关可关闭。

## 规范索引（正文在 `docs/conventions/`）

| 文档 | 内容 | 优先级 |
|---|---|---|
| [`docs/conventions/modeling/domain-modeling.md`](docs/conventions/modeling/domain-modeling.md) | 模型设计规范：分层与依赖、值对象/实体、构造与工厂、行为与状态、查询命名、脚本强类型契约、时间与副作用（改编自 hr-domain） | P0 / P1 |
| [`docs/conventions/workflow/github-issue.md`](docs/conventions/workflow/github-issue.md) | GitHub Issue 标准处理流程：8 步 + 红线 + 提交/回复格式，含分支与 worktree 纪律（改编自 flow-engine） | 最高 |

### 红线速览（细节见上表正文，冲突时以正文为准）

- **`main` 不得由 AI 写**：不提交、不推送、不 reset/merge/rebase；进入 `main` 只能由人工通过 PR 合并。
- **改代码必须开 worktree**：定位可只读；改动用 `.worktrees/issue-<号>` + `feature/issue-<号>-<描述>`，以 `dev` 为基线，只推特性分支，不推/不合并 `dev`，由人工合并。
- **issue 流程**：先回复定位结论 → worktree 修复 → 测试先行并通过 → 推特性分支 → 再回复（附仓库 / 分支 / SHA / PR）→ 提交含 `Closes #<号>`。
- **分层单向**：装配只在 starter；`jakarta.persistence` 只在 infra；framework 不含 JPA、不依赖自动装配；外部能力一律走端口，端口入参是快照。
- **值对象不可变**：`ScriptKeyRef` 修改走 `change` 返回新实例；构造即合法；实体不覆盖 `equals`、不挂 `@Data`；集合出口只读。
- **状态与拒绝**：状态用枚举（`ScriptStatus.of` 统一归一）；推进幂等或显式拒绝；模式/类型冲突启动期 fail-fast；异常带「对象 + 动作 + 期望」；算不出 / 取不到 / 没配置**不静默降级**。
- **命名**：一条 `getXxx`、多条 `findXxx`、必须存在 `requireXxx`；`get` 纯查询不抛业务异常；名字体现模式（Context / Cache / Gateway / Repository / Converter / Registrar）。
- **脚本契约**：元数据代码显式定义、纯内存；执行统一走 `ScriptGateway` / `ScriptExecutor`，不 `new GroovyShell()`；schema 按需现算不常驻。
- **时间**：需要时刻就传参，只记录发生就自取，不注入 `Clock`。
- **不为测试改模型**：不加测试后门；判据是「这个能力离开测试是否仍成立」。
- **文档与代码同次交付**：能力/接口/配置变更同步 README 与 `docs/design.md`；刻意兼容口径必须登记「已知边界」。
- **前端产物入库**：改 `examples/script-console` 源码必须 `npm run build` 并提交 `dist/`。
- **沟通与文档一律中文**。

## 维护方式

新增或修改规范：改 `docs/conventions/` 下对应正文 → 若影响入口/索引，更新本文件的「规范索引」与「红线速览」→ 与其他文件冲突时，以 `docs/conventions/` 正文为准。
