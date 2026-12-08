# 设计说明

本文描述 springboot-script 当前实现的架构、数据模型、运行链路与边界。
快速开始、接口清单与配置项见 [README](../README.md)。

## 1. 核心模型

| 模型 | 标识 | 职责 |
|---|---|---|
| `ScriptMetadata` | `type` | 描述脚本怎么被调用：方法名、返回类型、`binds`、`requests`、描述与标记 |
| `ScriptKeyRef` | `key` | 脚本值对象：不可变正文 + 持久化时回填的 key |
| `t_script_key` | `id`（脚本 key） | 脚本行：`meta_type`、`content`、`update_time`、`status` |

三条数据不变量：

1. 业务表的脚本列**始终存 key**，与字段模式无关；
2. 脚本正文只存在 `t_script_key`，业务字段按模式持有 key、正文或二者；
3. 脚本元数据只存在内存，不落库。

三者解耦后，没有任何脚本行也能取到完整的类型约束；业务对象也不需要为了拿到方法名而先创建一条脚本。

## 2. 元数据

### 2.1 注册

`ScriptMetadataProvider` 是唯一注册入口。业务方在 `provide()` 中按 `type` 返回完整的
`ScriptMetadata`，启动时由 `ScriptMetadataRegistrar`（`ApplicationRunner`）收集：

- 同一个 `type` 被多个 provider 定义直接启动失败；
- provider 返回 `null` 列表或空列表时跳过；返回 `null` 元数据或空 `type` 直接启动失败；
- 字段上的 `@GroovyScript(type)` 由 JPA 元模型反查，引用未注册类型时默认告警，
  `codingapi.script.metadata-strict=true` 时启动失败；
- 启动日志输出 KEY / CONTENT / REF 字段数量，便于确认存量字段分布。

元数据支持运行期调整：

```java
// 执行层：改方法名、返回类型、绑定对象
ScriptMetadataContext.getInstance().extend("order", metadata -> metadata.setMethod("executeV2"));

// schema 层：追加反射拿不到的信息（租户字段、配置中心下发的类型）
ScriptMetadataContext.getInstance().extendSchema("order", schema -> schema.addBind(field));
```

两处修改都只作用于内存，应用重启后由 provider 与业务代码重新注入。

### 2.2 编辑器 schema

`schema` 是元数据的派生物：`binds` / `requests` / `returnType` 里的 `Class` 由
`GroovyMetadataScanner.scan(ScriptMetadata)` 反射展开，字段与函数由注解标注：

| 注解 | 作用 |
|---|---|
| `@ScriptField` | 字段进入 schema，可指定名称与描述 |
| `@ScriptFunction` | 方法进入 schema，可指定名称与描述 |
| `@ScriptParameter` | 方法形参的名称与描述 |

展开规则：

- 深度上限 3 层，按类型去重，环形引用可终止；
- 只收录显式标注的字段与函数；
- JDK 类型与 `Map` / `List` / `Set` 等容器不展开内部结构 —— 容器只表达形状，具体 key 由运行时决定。

schema 不常驻：`ScriptMetadataContext#schema(type)` 每次现算，序列化完即可回收。
这样 `extend` 修改元数据后 schema 自动跟随，不会出现「编辑器能选到字段、执行时却没注入」的裂缝。
`extendSchema` 登记的动作在每次构建后重放，只保存 lambda，不保存 schema 实例。

## 3. 三种字段模式

三种模式共用同一张脚本表、同一套列结构，区别只在「业务字段里放什么」：

| 字段声明 | 模式 | 字段值 | 保存 | 删除业务对象 |
|---|---|---|---|---|
| `String` + `@GroovyScript` | KEY | 脚本 key | 不写脚本表；引用到的草稿就地晋升；`key-strict` 可校验存在性 | 不删除脚本（引用语义） |
| `String` + `mode = CONTENT` | CONTENT | 脚本正文 | 按主键回查历史 key，写脚本行并把 key 写回列 | 级联删除脚本 |
| `ScriptKeyRef` | REF | 正文 + key | 值对象自带 key，直接搬运并写脚本行 | 级联删除脚本 |

规则：

- `@GroovyScript` 的 `mode` 默认是 `KEY`，不存在自动推断模式；
- `ScriptKeyRef` 字段不写注解时按类型推断为 `REF`；
- `ScriptKeyRef` 字段一旦写了注解又省略 `mode`，默认 `KEY` 与类型冲突，启动失败；
- `KEY` / `CONTENT` 配值对象、`REF` 配 `String`、注解打在其它类型上，一律启动失败；
- 三种模式可在同一个聚合里混用，按表、按模块逐步迁移。

数据库列始终是存 key 的 `varchar`，所以 KEY / CONTENT / REF 之间是**字段声明迁移**，
不是数据迁移：不改表、不洗数据。

KEY 是引用：一个 key 可以被多个业务对象共享，因此框架不回填、不写正文、删除业务对象时也不级联删除。
CONTENT / REF 是聚合的一部分：删除业务对象时脚本一起删除。

### 3.1 执行入口

| 模式 | 入口 | 说明 |
|---|---|---|
| REF | `ScriptGateway#invoke(metaType, ScriptKeyRef, binds, args)` | 正文来自值对象 |
| CONTENT | `ScriptGateway#invoke(metaType, String, binds, args)` | 字段值就是正文 |
| KEY | `ScriptGateway#invokeKey(metaType, String, binds, args)` | 正文由框架按 key 取回 |

`String` 字段无法从值本身区分 CONTENT 与 KEY，`invokeField` 一律按 KEY 处理；
CONTENT 字段必须显式调用「按正文执行」的重载。
`invokeKey` 在 key 为空时返回 `null`（未配置脚本），key 非空但库里没有时抛异常（脚本丢失）。

## 4. 持久化与生命周期

### 4.1 挂载点

脚本行的写入挂在 Hibernate `Interceptor` 上，由
`codingapi.script.entity-interceptor=true`（默认）注册；实际写库走 JDBC
（`ScriptKeyRefRepositoryImpl`），使用同一个事务绑定的连接。

这条路径成立的原因是 Hibernate 的行为边界：

- flush 期间经 `EntityManager` 追加的写动作进入 `ActionQueue` 后不会被本次 flush 执行，
  还可能被清空；
- 运行期向 `EventListenerRegistry` 追加的事件监听器不会进入已构建的事件引擎；
- `Interceptor` 由 `SessionFactoryOptions` 持有，通过配置项注册后一定被调用，且能拿到
  save / update / delete 三个时机；JDBC 语句在同一事务连接上立即执行。

Hibernate 6 的 `Interceptor` 同时保留 `(Object, Object, ...)` 与
`(Object, Serializable, ...)` 两套签名，且默认实现互不委托。`ScriptEntityInterceptor`
两套都覆写，避免调用方绑到空实现上导致脚本回填静默失效。

### 4.2 生命周期

| 触发 | 行为 |
|---|---|
| `insert` | REF 写脚本行并回填 key；CONTENT 生成 key、写脚本行并把 key 写回列；KEY 把引用到的草稿晋升为正式脚本，并按需校验 |
| `update` | 同 insert；CONTENT 先按主键回查历史 key，有就覆盖，没有才新建 |
| `delete` | REF / CONTENT 级联删除脚本；KEY 不删 |
| `select` | REF / CONTENT 由 `AttributeConverter` 把列里的 key 读成正文（走 LRU 缓存） |

写入策略是「每次都写」：只要实体进入 `onFlushDirty`，脚本行就整行覆盖一次，不做脏检查。
脏检查依赖调用方在正确时机协作，漏一处就是静默丢数据；多一次 `update` 的代价对脚本这种
低频写、高频读的数据可以接受。

### 4.3 CONTENT 的读写

CONTENT 字段是 `String`，值必须是正文；业务表那一列物理上必须是 key。三个环节配合：

| 环节 | 做法 | 说明 |
|---|---|---|
| 读 | `ScriptContentConverter` 把 key 换成正文 | Hibernate 6 的 `Interceptor#onLoad` 没有调用点，读路径只能落在 `AttributeConverter` |
| 写 | 拦截器在 `onSave` / `onFlushDirty` 中把 key 写回 state 数组 | INSERT / UPDATE 使用该数组，列里落的是 key |
| 历史 key | `ScriptRowAccessor` 按主键回查 `select 脚本列 from 业务表 where 主键 = ?` | `previousState` 里是转换后的正文，不是列里的 key |

历史 key 失效（脚本行被删除）时按**原 key** 重建，业务侧持有的 key 不失效。
正文被清空视为解除绑定，脚本行一起删除。
保存 CONTENT 字段比 REF 多一次 `select`；两者最终落库结果一致。

`HibernateScriptRowAccessor` 使用 Hibernate 6 / 7 都保留的映射元模型入口定位表名、列名与主键列：

- `getMappedTableDetails().getTableName()`
- `findAttributeMapping(property)` → `BasicValuedModelPart#getSelectableName()`
- `getIdentifierColumnNames()`

只在「单表 + 单主键列 + 脚本列在主表 + 非公式列」时成立；不满足时返回 `null`，
按新脚本处理并打 WARN。历史 key 直接以业务行列值为准，不维护额外映射：
回查是确定性的，也避免自增主键在插入阶段尚不可用带来的时序问题。

### 4.4 非 JPA 路径

`ScriptRepositorySupport` 提供可选的仓储适配：

- KEY / REF：正常持久化与删除；
- CONTENT：拿不到业务行的旧列值，字段会被跳过并打 debug 日志，脚本行与列里的 key 都不维护。

使用 CONTENT 必须让实体走 Hibernate 拦截器。批量删除（`deleteAllInBatch`、JPQL 批量删除）
不触发拦截器，CONTENT / REF 脚本可能残留，需要业务侧巡检。

## 5. 草稿

草稿只是脚本行上的状态，与正式脚本共用同一张表、同一套列：

- `ScriptStatus.READY` / `ScriptStatus.DRAFT` 落库为枚举名，列类型 `varchar(16)`；
- 实体字段声明 `@Enumerated(EnumType.STRING)`，避免 Hibernate 默认按序号映射；
- 读取用 `ScriptStatus.of(value)`：`null` / 空串归为 `READY`，未知值抛异常；
- 草稿创建时就生成最终 key，编辑正文、晋升都不换 key；
- 业务对象引用该 key 时，框架在同一事务内把草稿晋升为正式脚本：

```sql
update t_script_key
   set status = 'READY'
 where id = ?
   and (status is null or status <> 'READY')
```

- 过期清理只删除「状态为 `DRAFT` 且 `update_time` 早于截止时刻」的行，正式脚本不受影响；
- 默认存活 24 小时、每 10 分钟清理一次，可通过 `codingapi.script.draft.*` 调整；
- 多实例部署时各实例扫描同一张表，条件更新幂等，不引入分布式锁。

草稿解决的是「新建业务对象时脚本需要先暂存，但业务对象最终可能不保存」的时序；
业务对象一旦真正引用 key，草稿就永久成为正式脚本，之后业务对象被删除也不会退回草稿态。

## 6. 缓存

- 正文按 key 做 LRU，默认 1000 条，`codingapi.script.cache-size` 可调；
- 写入 / 删除后**失效**而不是写缓存：写操作发生在事务提交前，回滚会让缓存留下库里不存在的正文；
- 多实例部署注册 `ScriptCacheSynchronizer`：本实例写后广播 key，其它实例收到后 `invalidate(key)`；
- 只广播 key，不广播正文；漏一条消息最多多读一次库，不会读到错误内容；广播失败只记 WARN；
- 裸 SQL 修改脚本表不会触发失效，这是缓存语义而不是缺陷；
- Hibernate 对 `@Convert` 属性做 deepCopy 时会走 `convertToEntityAttribute` → `load(key)`，
  保存过程本身可能回填一次缓存。

## 7. 对象图扫描与批量存储

### 7.1 扫描

`ScriptRefFieldScanner` 支持三种扫描视图：

| 方法 | 范围 | 空值字段 | 用途 |
|---|---|---|---|
| `scan(Object)` | 父类字段、子对象、`Iterable` / `Map` / 数组 | 跳过 | 常规持久化与删除 |
| `scanShallow(Object)` | 只扫描目标类型（含父类） | 跳过 | 只看当前层 |
| `scanIncludingEmpty(Object)` | 深度扫描 | 保留 | 批量存储前校验模式 |
| `declaredScriptFields(Class, ScriptMode)` | 按声明扫描，不读值 | 包含 | 拦截器识别「被清空」的 CONTENT 字段 |

对象图遍历规则：

- 按对象身份去重（`IdentityHashMap`），双向引用、自引用、环形聚合都能终止；
- 深度上限 8，超过的聚合会被截断；
- 不进入 Hibernate 延迟代理与持久化集合，避免扫描触发懒加载；
- 支持父类字段；普通字段继续向下遍历。

### 7.2 批量存储

文档型聚合（例如 `@Lob` JSON 一列装整个对象图）没有实体列挂载点，使用
`GroovyScriptBatchStore` 显式处理，**只接受 REF 模式**：

```java
Workflow saved = GroovyScriptBatchStore.on(workflow).save();        // upsert，回填 key
Workflow replaced = GroovyScriptBatchStore.on(workflow).replace();  // 严格覆盖，key 必须已存在
int deleted = GroovyScriptBatchStore.on(workflow).delete();         // 删除当前图引用的脚本
Workflow synced = GroovyScriptBatchStore.on(workflow).sync(old);    // 当前图 upsert + 删除旧图独有 key

Collection<Workflow> savedAll = GroovyScriptBatchStore.saveAll(workflows); // 批量图，等价逐个 save
int removed = GroovyScriptBatchStore.deleteByKeys(keys);                   // 按 key 显式批量删除
```

对象图里出现 KEY / CONTENT 字段（即使当前值为 `null`）会在写库前 fail-fast，
避免静默跳过或把正文当成 key。各操作语义：

| 操作 | 语义 | 新建 key | 删除行 | 状态 |
|---|---|---|---|---|
| `save` | upsert | 是 | 否 | 写为 `READY` |
| `replace` | 严格覆盖，key 必须已存在 | 否 | 否 | 保持原状态 |
| `delete` | 删除当前对象图引用的脚本 | — | 是 | — |
| `deleteByKeys` | 按 key 显式批量删除 | — | 是 | — |
| `sync(previous)` | 当前图 upsert + 旧图独有 key 删除 | 是 | 是 | 按 `save` |

批量事务规则：

- 所有操作使用调用方当前事务，不做独立事务；与 Hibernate 拦截器互斥使用；
- 仓储 SPI 提供 `saveAll` / `updateContentAll` / `findExistingKeys` / `deleteAll`，
  默认实现逐条委托，JDBC 实现使用 `batchUpdate` 与分片 `IN`（每批 500）；
- `replace` 先查存在性，任一 key 缺失整批失败；存在性判断不依赖 update 影响行数，
  因为部分数据库在值未变化时也返回 0；
- `saveAll` 对 update 返回 0 的记录再查存在性，确实缺失才 insert；
  insert 与并发写入撞主键时回退为逐条 upsert；
- 同一个 key 在批内出现多次时只写一次；携带不同正文直接失败；
- REF 语义是「脚本从属于聚合」，`delete` / `sync` 不做引用计数；共享 key 使用 KEY 模式。

## 8. 模块与装配

| 模块 | 内容 |
|---|---|
| `springboot-script-annotation` | 注解与编辑器 schema 模型；只依赖 `lombok:provided` |
| `springboot-script-framework` | 值对象、元数据上下文、schema 扫描、执行器、缓存、草稿清理、对象图扫描、批量存储；不含 JPA |
| `springboot-script-infra` | JPA 实体、JDBC 仓储、Hibernate 拦截器、`AttributeConverter`、元数据注册器、行读取口 |
| `springboot-script-interface` | 控制器、异常处理、请求/视图对象 |
| `springboot-script-starter` | 全部自动装配、`ScriptProperties`、`AutoConfiguration.imports`、集成测试 |
| `examples` | KEY / CONTENT / REF 三个可运行应用与共享脚本维护台 |

依赖方向始终 `starter → infra/interface → framework → annotation`，没有环。

装配只在 starter：

- `ScriptAutoConfiguration` 注册仓储、执行器、草稿清理器、元数据注册器，并把仓储、缓存大小、
  `key-strict` 注入 `ScriptKeyRefContext`；同时注册 Hibernate 拦截器；
- `ScriptMetadataRegistrar` 只接收 `ApplicationContext`、`boolean metadataStrict` 与
  `ObjectProvider<EntityManagerFactory>`，不反向依赖 starter 的 `ScriptProperties`；
- `ScriptJpaAutoConfiguration` 通过 `ScriptJpaPackageRegistrar` 把
  `com.codingapi.script.entity` 与 `com.codingapi.script.repository` 追加进
  `AutoConfigurationPackages`，业务方无需为框架实体写 `@EntityScan`；
- `ScriptWebAutoConfiguration` 逐个声明控制器与异常处理 Bean，使用
  `@ConditionalOnMissingBean` 允许业务方替换；不使用包扫描，避免整包接管与开关外溢；
- 接口层仅在 Servlet Web 应用、`ScriptExecutor` 就绪且
  `codingapi.script.web.enable=true` 时装配。

## 9. 接口层

### 9.1 路径

新接口 `/api/script`：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/script/metadata` | 全部脚本类型 |
| GET | `/api/script/metadata/{type}` | 单个类型的元数据 |
| GET | `/api/script/metadata/{type}/schema` | 编辑器 schema |
| GET | `/api/script/{key}` | 读脚本正文 |
| POST | `/api/script` | 保存：不带 key 新建，带 key 覆盖 |
| POST | `/api/script/draft` | 保存草稿 |
| POST | `/api/script/{key}/publish` | 立即发布草稿 |
| POST | `/api/script/compile` | 语法校验，不落库 |
| POST | `/api/script/execute` | 按元数据试运行 |

兼容接口 `/api/groovy-script` 默认开启：`compile` / `getScript` / `getMetadata` / `save`
保持既有 URL、请求字段、响应结构与错误码；`codingapi.script.web.legacy-api=false` 可关闭。
`/save` 只改已存在脚本的正文，保存前编译校验，不改变草稿状态。

### 9.2 响应信封

统一使用 `com.codingapi.springboot.framework.dto.response`，按返回体形态选型：

| 返回体 | 类 | JSON |
|---|---|---|
| 无 | `Response` | `{"success":...,"errCode":...,"errMessage":...}` |
| 单对象 | `SingleResponse<T>` | `data` 为对象 |
| 列表 | `MultiResponse<T>` | `data` 为 `{total, list}` |
| 一组平铺字段 | `MapResponse` | `data` 为键值对象 |

失败也是 **HTTP 200**：错误信息在 `success` / `errCode` / `errMessage` 中，前端按 `success` 分支。
错误码由 `ScriptErrorCodes` 集中定义，新旧接口共用：

| errCode | 场景 |
|---|---|
| `script.null` | 脚本不存在 |
| `script.key.null` | key 为空 |
| `script.compile.error` | 语法错误 |
| `script.metadata.null` | 元数据缺失 |
| `script.execute.error` | 执行失败 |
| `script.request.error` | 请求体解析失败或缺少必填参数 |

`ScriptExceptionHandler` 通过 `@RestControllerAdvice(assignableTypes = 三个脚本控制器)`
限定作用域，不接管使用方业务接口的异常。

## 10. 边界与约束

| 项 | 当前行为 |
|---|---|
| 批量删除 | `deleteAllInBatch` / JPQL 批量删除不触发拦截器，CONTENT / REF 脚本可能残留，需要巡检 |
| 共享 key | 只有 KEY 模式适合共享；CONTENT / REF 删除聚合时会删除共享脚本，框架不做引用计数 |
| CONTENT 行定位 | 只在单表、单主键列、脚本列在主表且非公式列时可用；不满足时按新 key 处理并打 WARN |
| 草稿清理 | 按 `status=DRAFT` + `update_time` 判定；多实例重复扫描是幂等的 |
| 容器元素类型 | `Map<String, OrderLine>` 只展开成 `Map`，泛型信息在反射层被擦除 |
| schema 运行期定制 | 补丁只存 lambda，应用重启后需重新登记 |
| 拦截器 | 全局单例；业务方已有 `hibernate.session_factory.interceptor` 时会被替换并打 WARN |
| 显式 `@EntityScan` | 一旦存在，`AutoConfigurationPackages` 不再参与默认基包，需要自行补框架包 |
| CONTENT 与 `ScriptRepositorySupport` | 非 JPA 路径拿不到历史 key，CONTENT 字段被跳过 |
| 接口错误状态码 | 失败统一 HTTP 200，按状态码统计错误率的网关/APM 看不到失败 |