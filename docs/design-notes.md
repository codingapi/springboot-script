# 设计决策

记录关键设计决策、背后的理由、必须遵守的约束，以及支撑判断的实测数据。
这里是「为什么这么写」的答案，使用方式见 [README](../README.md)。

## 1. 元数据必须能独立于脚本存在

**问题**：旧框架 `new GroovyScript(key, type, method, returnType)` —— 类型约束寄生在脚本实例上。
后果是「没建脚本就拿不到方法名」，业务对象想执行脚本必须先建一个脚本，而脚本建了业务对象没建，
就留下永远没人用的孤儿行。

**决策**：`ScriptMetadata` 以 `type` 为主键，由业务方通过 `ScriptMetadataProvider` 在代码里显式定义，
启动时收集进内存上下文（纯内存，不落库）。
`@GroovyScript(type = "order")` 只是**引用**，缺 type 的脚本照样落库执行（整体运行）。

**收益**：

- 新增业务对象不需要先造空脚本；
- 一个脚本都没建时，前端编辑器也能拿到完整类型约束（`GET /api/script/metadata/{type}/schema`）；
- 所有类型定义聚合在 provider 里，改方法名不用去改一堆脚本行。

**代价**：

- 类型必须写代码定义，不能靠外部配置注入（需要运营配置时，在 `provide()` 里查库再拼 `ScriptMetadata`）；
- 启动期用 JPA 元模型反查字段引用，type 拼错在启动阶段告警（`metadata-strict=true` 直接失败），
  不等到第一次执行。

## 2. key 必须跟着正文回读

**问题**：领域对象只保留正文、丢掉 key 时，保存阶段面对一个裸 `String`，除了新生成一个 key 别无选择。
转换器拿到的其实是 key，但领域对象只保留了 `getContent()`，身份信息在这一行被丢弃：

```java
order.setScript(entity.getScript().getContent());   // key 没了
```

**决策**：领域字段用值对象 `ScriptKeyRef`，同时携带 `content` 与 `key`，
load 时 key 天然回到领域，save 时直接搬运。

**CONTENT 模式是另一条路**：字段仍是 `String`（值是正文），key 不进对象，
保存时按主键回查这一行的旧列值得到历史 key（见第 16 节）。它牺牲一次查询换「字段类型不变」，
两条路都成立，选哪条看约束而不是看偏好。

**约束（不是风格问题，是正确性问题）**：

- `content` 不可变，`change(String)` 返回新实例 —— Hibernate 对带 converter 的属性做脏检查用 `equals`，
  原地改会让 loadedState 与当前值同引用，被判定「未变更」→ 不发 UPDATE → 静默丢改动；
- `equals/hashCode` 基于 `(key, content)`；
- `bindKey` 只允许 `null → 值`，且幂等（同一对象多次 flush 只能产出一个 key），
  所以回填修改本实例、不产生新对象。

## 3. 写脚本只能走 Hibernate Interceptor + JDBC

**决策**：脚本行的写入挂在 Hibernate `Interceptor` 上（`hibernate.session_factory.interceptor`），
实际写库走 JDBC（`ScriptKeyRefRepositoryImpl`）。

**约束**：脚本写入发生在 ORM flush 期间，因此

- 不能通过 `EntityManager` 追加写动作：`ActionQueue` 按进入时的长度快照遍历，
  flush 期间追加的动作不会被执行、还会被清空 —— 表现是「业务行有 key、脚本行不存在」；
- 不能用 `EventListenerRegistry.appendListeners` 运行期注册事件监听器：
  运行时用的是 SessionFactory 构建期的分组快照，registry 里能看到监听器但事件永不触发；
- `Interceptor` 由 `SessionFactoryOptions` 持有，通过配置项注册后一定被调用，
  且能拿到 save / update / delete 三个时机；JDBC 拿的是同一个事务绑定的连接，语句立即执行。

**实测 SQL 轨迹**：

```
新建： update t_script_key set content=?, meta_type=coalesce(?, meta_type), update_time=?, status=? where id=?
       → 0 行
       insert into t_script_key (id, meta_type, content, update_time, status) values (?,?,?,?,?)
更新： update t_script_key set content=?, meta_type=coalesce(?, meta_type), update_time=?, status=? where id=?
       行数不变，无 insert
晋升： update t_script_key set status=? where id=? and (status is null or status <> ?)
删除： delete from t_script_key where id=?
清理： delete from t_script_key where status=? and update_time < ?
```

**代价**：拦截器是 Hibernate 专有 API，且是全局单例（应用自己配的会被替换，已打 WARN）。
非 Hibernate 场景走 `ScriptRepositorySupport`（可选基类）或直接调上下文。

**两套重载都要覆写**：Hibernate 6 的 `Interceptor` 同时保留 `(Object, Object, ...)` 与
`(Object, Serializable, ...)` 两个签名，且两者的默认实现互不委托（`Serializable` 那套是空实现）。
框架内部走 `onPersist` / `onRemove` 委托到 `Object` 那套；`ScriptEntityInterceptor` 把两套都覆写，
避免调用方绑到空实现上导致脚本回填静默失效。

## 4. 宁可每次都写，也不做脏检查

**决策**：key 存在就整行覆盖，`onFlushDirty` 只要触发就写一次。

**理由**：脏检查需要调用方（转换器/监听器/仓储）在正确时机协作，漏一处就是静默丢数据；
多一次 `update` 的代价相对于「脚本内容丢了」可以忽略。这也是业务侧「零改动」的前提
—— 仓储里不写任何脚本代码，框架照样知道该写。

**代价**：实体任意字段变更都会带一次脚本 `update`。对脚本这种低频写、高频读的数据可以接受。

## 5. 三种模式以「字段值语义」为界，数据库列保持同构

**问题**：存量系统的字段是 `@GroovyScript String`（值 = key）。如果新框架只支持
`ScriptKeyRef`，所有存量字段都要改类型，而改类型在很多人印象里意味着改表 + 洗数据。
反过来，如果只提供「值 = key」这一种形态，业务侧就永远拿不到正文，每次读都要自己回表。

**决策**：同一张表、同一套列（都是存 key 的 `varchar`），用字段「放什么」区分三种语义：

| 字段声明 | 模式 | 字段值 | key 由谁持有 |
|---|---|---|---|
| `String` + `@GroovyScript` | KEY | key | 业务自己（引用语义，不写不删） |
| `String` + `mode = CONTENT` | CONTENT | 正文 | 框架写回列，保存时先查历史 |
| `ScriptKeyRef` | REF | 正文 + key | 值对象自带 |

**关键性质**：迁移不是数据迁移，只是字段声明迁移，三个方向互相转换都不动库：

- KEY → REF：类型改 `ScriptKeyRef` + `@Convert`，列里本来就是 key；
- KEY → CONTENT：加 `@Convert(ScriptContentConverter)` + `mode = CONTENT`；
- REF → KEY / CONTENT → REF：同理，只是声明改动。

**为什么模式逐字段声明而不是配置全局开关**：全局开关会让「一半表已迁移」的状态无法表达；
逐字段声明允许按模块推进，同一个聚合里也能混用。

**为什么没有 `AUTO`（自动推断模式）**：`String` 上 KEY 与 CONTENT 类型完全一致，
能推断出的只有「这是 String」，推不出作者想要 key 还是正文，猜错就是把正文当 key 存进库。
所以注解的 `mode` 默认值是 `KEY`（给存量让路：升级框架不会改变任何既有字段的语义），
CONTENT 必须显式声明；`ScriptKeyRef` 字段在**完全不写注解**时仍按类型推出 `REF`，
但一旦写了注解又想省掉 `mode`，就会因为默认 `KEY` 与类型冲突而在启动期失败 ——
这是刻意的：把「以为在写正文、其实是 key 引用」变成编译后立刻能看见的错误。

**冲突处理**：`KEY` / `CONTENT` 配值对象、`REF` 配 String、注解打在其它类型上，一律启动失败。
放在启动期而不是运行期，是因为这类错误与数据无关，越早暴露越好。

## 6. KEY 模式不级联删除、不写库

**决策**：

- KEY 字段保存时**不**碰脚本表（不回填、不写正文、不补 `meta_type`）；
- 删除业务对象时**不**删除脚本。

**理由**：KEY 是「引用」，同一个 key 可能被多个业务对象复用（旧框架里这是常见做法）。
如果按 CONTENT 的语义级联删除，删一个业务对象会把别人的脚本一起删掉。

CONTENT / REF 的语义才是「脚本从属于聚合」，所以只有它们级联。

**可选严格校验**：`key-strict=true` 时，保存前校验 key 是否存在，缺失直接失败。
默认关闭是因为存量场景里业务行可能先落库、脚本后补，强制校验会挡住正常流程。

## 7. 缓存只失效，不写入

**决策**：写入/删除后 `evict(key)` 并广播，而不是把新正文塞进缓存。

**理由**：写操作发生在事务提交前。如果此时写缓存而事务回滚，缓存里就留下了一个
库里不存在的正文 —— 之后所有读都会拿到错误内容，且很难排查。
失效最多多一次库查询，不会返回错误内容。

**跨实例**：只广播 key（`ScriptCacheSynchronizer#publish`），不广播正文。
正文可能很大；而且漏掉一条消息的后果是「多读一次库」，不是「读到错误内容」。
广播失败只记 WARN，不影响本次写入。

**已知副作用**：Hibernate 对 `@Convert` 属性做 deepCopy 时会走 `convertToEntityAttribute` → `load(key)`，
所以保存过程本身会回填一次缓存。裸 SQL 改脚本表不会让缓存失效，这属于缓存语义。

## 8. 对象图扫描：按身份去重 + 深度上限

**决策**：`ScriptRefFieldScanner` 遍历父类字段、子对象、`Iterable`/`Map`/数组，
用 `IdentityHashMap` 记录已访问对象，深度上限 8；不进入 Hibernate 代理与持久化集合。

**理由**：聚合里双向引用（`Order ↔ OrderLine`）很常见，按类型去重会漏掉同类型的多个子对象，
按身份去重才能既终止环、又不丢字段。跳过代理是为了避免扫描动作触发懒加载
（`$HibernateProxy`、`org.hibernate.*`、持久化集合）。

**代价**：深度上限 8 是经验值，超过的聚合会被截断（日志不报错）。正常聚合 3~4 层足够。

## 9. 草稿：用状态而不是用另一套 key

**问题**：新建业务对象时脚本就要初始化，但用户可能最终点取消。KEY 模式下字段是 `String`，
正文没有地方待 —— 要么先落脚本（对象没建成就成了无主数据），要么放弃在对象上挂脚本。

**决策**：草稿只是脚本行上的一个状态，与正式脚本共用同一张表、同一套列。

- 草稿创建时就用正式规则生成 key，**晋升只做 `update ... set status='READY'`**，key、正文都不动；
- 晋升时机是「业务对象真正引用它」—— KEY 模式在实体 flush 时由拦截器条件更新
  （`where id=? and (status is null or status <> 'READY')`，正常情况下匹配 0 行）；
- 兜底清理是 `delete from t_script_key where status='DRAFT' and update_time < ?`，
  正式脚本不在扫描范围内；
- 历史行没有 `status` 列，值为 `null`，语义等同正式，**升级不需要洗数据、也不需要非空列**。

**为什么用枚举而不是字符串常量**：状态只有两个且语义固定，用类型收口能避免常量到处飘、拼错不报错。

- 状态由 `ScriptStatus` 定义（`READY` / `DRAFT`），落库值是枚举名，列类型仍是 `varchar(16)`；
- 实体字段必须声明 `@Enumerated(EnumType.STRING)`：Hibernate 对枚举默认按序号映射，
  枚举增删值会让历史行语义全错；
- 读取统一走 `ScriptStatus.of(value)`：它把 `null` / 空串归为 `READY`，
  未知值抛异常而不是静默降级成正式脚本。

**收益**：业务对象「要么连同脚本一起成功，要么库里不留痕迹」，而业务侧的 key 始终稳定。

**代价**：KEY 模式每次 flush 多一条通常匹配 0 行的 `update`；草稿被引用后永久是正式脚本，
业务对象之后被删除也不会退回草稿态（KEY 不做引用计数，需要业务侧巡检）。

## 10. 接口层：先兼容、再扩展，不重造规范

**问题**：新设计需要按 `type` 取元数据、需要草稿、需要按字段值执行，旧接口只有
`/api/groovy-script/{compile,getScript,getMetadata,save}` 且元数据寄生在脚本对象上。
如果只提供新接口，所有旧前端都要同时改 URL、改请求字段、改响应解析 —— 迁移成本被压在一次性上线里。

**决策**：`/api/groovy-script/*` 原样保留（兼容层），`/api/script/*` 作为新接口并存，
两边共用同一套存储、缓存与执行器。

三条兼容细节值得记下来：

- **响应信封不变**：`{success, errCode, errMessage, data}`，错误也返回 **HTTP 200**。
  旧框架的 `ServletExceptionHandler` 用 `ModelAndView(MappingJackson2JsonView)` 把异常渲染成 JSON，
  不改 status，前端靠 `success` 判断。所以兼容层不能用 `ResponseStatusException`；
- **`/save` 语义不变**：只改已存在脚本的正文、保存前编译校验。为此仓储多了一个
  `updateContent`（命中才改，不命中返回 false），而不是复用 upsert；
- **`getMetadata` 要反查**：旧结构是脚本自带 method/returnType，新结构在独立的元数据里，
  所以先取 `t_script_key.meta_type` 再查元数据；返回结构仍是旧的 `GroovyMetadata`。

**收益**：前端可以「先换依赖、再换地址、最后换字段」，每一步都能独立验证。
新接口的请求体同时用 `@JsonAlias("script")` 接受旧字段名，改地址不改字段也能跑。

**代价**：接口层多一个 `@Deprecated` 控制器和一个只在迁移期用到的 `getMetaType` 查询。

### 10.1 响应信封按语义选，而不是全部套 `Response`

**问题**：既然要兼容旧规范，最省事的做法是让所有接口都返回 `Response`，
列表塞进 `MapResponse.add("list", ...)`、单值塞进 `MapResponse.add("data", ...)`。
但那样前端要按「这个接口当初是怎么塞的」逐个解析，信封等于失效。

**决策**：严格用旧框架已有的四个类，按返回体形态选：

| 返回体 | 类 | 理由 |
|---|---|---|
| 无 | `Response` | 编译校验通过/不通过，靠 `success` 就够了。塞一个空 `data` 反而让前端多一层判空 |
| 单对象 | `SingleResponse<T>` | `data` 直接是对象，前端 `res.data.key` |
| 列表 | `MultiResponse<T>` | `data` 固定为 `{total, list}`，分页与不分页同构，前端一套渲染逻辑 |
| 一组平铺字段 | `MapResponse` | 字段数不固定的场景（框架自身没用，留给使用方扩展） |

判据是「前端拿到 `data` 之后要不要先猜它的形状」。要猜，就说明信封用错了。

**由此带来的两处约定**：

- 编译校验不返回自定义 VO：失败走 `Response.buildFailure("script.compile.error", ...)`、
  成功走 `Response.buildSuccess()` —— 信封里已经有 `success`/`errMessage`，再套一层就是重复建模；
- 「脚本不存在」返回 `HTTP 200 + success=false + errCode=script.null`。这不是忽略 REST 语义，
  而是这套接口的生命周期里「脚本不存在」是**业务可预期结果**（编辑器打开一个已被删的 key），
  前端需要拿到 `errCode` 做分支，而不是吞掉响应体只看状态码。

**错误码收敛**：`ScriptErrorCodes` 集中定义，新旧接口共用同一份，
避免「同一语义两个码」导致前端要维护两套分支。旧码一个都没改名。

**异常处理的边界**：`@RestControllerAdvice(assignableTypes = 三个脚本控制器)`，
不用全局 advice。否则使用方的业务接口抛 `IllegalArgumentException` 也会被翻成
`script.execute.error`，属于污染别人的错误语义。

## 11. 元数据由 Provider 显式定义，且不落库

**决策**：

| 项 | 结论 |
|---|---|
| 注册入口 | `ScriptMetadataProvider` 是唯一入口，`ScriptMetadataRegistrar` 启动时收集（`ApplicationRunner`） |
| 类型定义 | 业务方在 `provide()` 里按 type 给出完整的 `ScriptMetadata`，框架不扫描声明类 |
| 扩展点 | 不提供扫描期扩展点：手动定义元数据时业务方直接写目标类型与字段，不需要换类或补字段 |
| 持久化 | 元数据纯内存，框架只有 `t_script_key` 一张表 |
| 冲突策略 | 同一个 type 被两个 provider 定义直接启动失败（配置歧义，不做静默覆盖） |
| 保留的反射 | `GroovyMetadataScanner.scan(ScriptMetadata)` —— 只负责把 `returnType` / `binds` / `requests` 里的 `Class` 展开成 schema，且按需调用（见第 12 节） |
| 字段标注 | 仍是 `@ScriptField` / `@ScriptFunction` / `@ScriptParameter`，嵌套展开、深度 3、环形去重不变 |

**为什么落库是净损失**：

- 落库换不来内存收益 —— 元数据本身只持有 `Class` 引用，类元信息已在 JVM 里；占内存的 schema 是派生物，按需现算、不常驻；
- 换来的却是「删除不同步」：类型从 provider 里删掉后，库里的残留行会让 `getByType`
  回源出过期元数据，也会让启动期的字段引用校验被绕过。启动时内存里已经全量载入，数据库那份只在「代码改了、库没同步」时生效，
  而那正是它出错的场景；
- 多一张表还意味着多一套迁移脚本与多一处 schema 漂移。

**容器只表达形状**：`Map` / `List` / `Set` 与其他 JDK 类型一律不展开内部结构。
配置期只需要提示「这里是个动态形状」，具体 key 只能运行时决定 —— 假装知道 key 列表反而会误导编辑器。
代价是 `Map<String, OrderLine>` 的元素类型因泛型擦除拿不到，属于 P1，需要 `getGenericType()` 才能补。

**运行期仍然可改**：`ScriptMetadataContext#extend` 改元数据，`extendSchema` 给 schema 追加反射拿不到的字段
（详见第 12 节）。多实例部署时各实例各自注入。

## 12. schema 不常驻：按需构建

**问题**：编辑器 schema（`GroovyMetadata`）如果启动时构建一次、常驻内存，这个设计站不住：

- **运行时零引用**。执行路径走 `ScriptMetadataContext.requireByType(type)` → `ScriptMetadata`，
  `GroovyMetadata` 在整条执行链上一次都没出现。它的生产读点只有两个 HTTP 接口：
  `GET /api/script/metadata/{type}/schema` 与旧接口 `getMetadata`。
- **它是纯派生物**。`GroovyMetadata` 是 DTO，100% 由 `scan(ScriptMetadata)` 从 `Class` 反射得出，
  没有任何外部输入 —— 也就是说它完全可以随时重算。
- **来源已在内存里**。`ScriptMetadata` 持有的是 `Class` 引用，类元信息本来就在 JVM 中；
  真正需要额外内存的是展开后的 schema，而它只在编辑期被读。

**决策**：schema 不常驻 —— `ScriptMetadataContext#schema(type)` 现场 `scan` 一次、用完即弃。

**代价核算**（实测，4 个类型 / 33 个对象的中等 schema，嵌套到第 3 层）：

| 项 | 数值 |
|---|---|
| 热态单次 `scan` | 13.6 µs |
| 冷 `scan`（首次，含类加载与反射元数据初始化） | 19 ms，一次性 |
| 单份 schema 常驻 | ≈2.3 KB |
| 100 个 type 常驻 | ≈229 KB |

schema 接口是编辑器打开时拉一次的低频调用，即使 1000 QPS 也只占单核约 1.4%。

**`extendSchema` 是补丁重放**：租户自定义字段、配置中心下发的类型**不在任何 `Class` 上**，反射永远看不到，
而 schema 不常驻后也没有实例可改。于是 `ScriptMetadataContext#extendSchema(type, Consumer<GroovyMetadata>)`
只登记动作（`Map<String, List<Consumer<GroovyMetadata>>>`），每次 `schema(type)` 构建完重放。内存里只存 lambda。

**收益**：`ScriptMetadataContext#extend` 改了 `binds` / `method` 之后，schema 自动跟着变 ——
不会出现「编辑器能选到字段、执行时却没注入」的裂缝。

**遗留**：`ScriptMetadataContext` 因此同时承担执行元数据与 schema 补丁两件事。
补丁本身很薄（只存 lambda），但如果将来 schema 的运行期定制能力变复杂（例如按上下文解析），
应当拆出独立的 `ScriptMetadataResolver`，而不是把补丁表继续堆在这里。

## 13. 装配只在 starter，能力模块不装配

**问题**：`ScriptAutoConfiguration` 在 infra、`ScriptWebAutoConfiguration` 在 interface、
starter 只是四个模块的依赖集合时，装配逻辑散落，starter 这个本该是唯一入口的模块反而是空的，
而且会出现「引了 infra 就自动装配」的隐式行为。

**现在的分工**：

| 模块 | 内容 |
|---|---|
| starter | 全部 `@AutoConfiguration`、`ScriptProperties`、`AutoConfiguration.imports`、集成测试 |
| infra | 实体、仓储、拦截器、属性转换器、元数据注册器（只提供实现） |
| interface | 控制器、异常处理、VO（只提供实现） |

依赖方向始终 `starter → infra/interface → framework → annotation`，没有环。

**唯一的阻碍是 `ScriptProperties`**：它放在 starter，被 `ScriptMetadataRegistrar` 直接依赖就会形成
`starter → infra → starter` 的环。解法是依赖倒置 —— 注册器只收解析好的参数：

```java
new ScriptMetadataRegistrar(applicationContext,
        scriptProperties.isMetadataStrict(), entityManagerFactoryProvider);
```

registrar 因此只依赖 `ApplicationContext`、`boolean` 与 `ObjectProvider<EntityManagerFactory>`，
配置类的形状变化传不进来。

**接口层逐个声明 Bean，不扫包**：`ScriptWebAutoConfiguration` 里四个 `@Bean`
（三个控制器 + 异常处理）就是这份装配清单，`@ConditionalOnMissingBean` 让业务方声明同名 Bean 即可替换。
不用 `@ComponentScan` 的三个理由：

| 问题 | 说明 |
|---|---|
| 整包接管 | 装配边界从「四个 Bean」变成「这个包里的所有东西」。接口层将来多一个拦截器、切面、内部协作类，都会被顺带拉进容器 —— 而这类东西往往需要自己的条件与顺序 |
| 丢 `@ConditionalOnMissingBean` | 包扫描与它不能叠加，控制器不再「业务方声明同名 Bean 即可替换」。这条恰恰是显式声明才有的能力，用例 `businessBean_shouldTakePrecedence` 守着它 |
| 开关外溢 | `legacy-api` 没法落在 `@Bean` 方法上，只能把 `@ConditionalOnProperty` 塞进 interface 模块的控制器类上，能力模块因此开始携带装配语义 |

**测试跟着装配走**：集成测试（实体、仓储、端到端、元数据注册、Web 装配）都在 starter。
理由不是整齐，而是这些用例要验证的正是「只引 starter 就能用」这个承诺 ——
它们靠 `AutoConfiguration.imports` 才会装配，而 infra 又不能依赖 starter（会成环）。

**代价**：单独引 infra（不用 starter）的人需要自己 `@Import(ScriptAutoConfiguration.class)`、
自建 `ScriptProperties` 或直接 `new` 各组件；单独引 interface 同理。这是刻意的——不提供隐式生效。
接口层新增控制器要回 `ScriptWebAutoConfiguration` 加一行，控制器数量稳定，接受这个代价。

## 14. 框架包注册：别把「配扫描路径」留给业务方

**问题**：`ScriptKeyRefEntity` 在 `com.codingapi.script.entity`，
而 Spring Boot 扫实体只扫 `@SpringBootApplication` 所在的包。两边不相交时：

- 表不会被建（`ddl-auto` 只在持久化单元内的实体上生效）；
- 实体不进 JPA 元模型，`ScriptMetadataRegistrar` 的字段引用校验也就看不到这些字段。

用业务方视角实测（基包 `com.acme.demo`，不写任何扫描注解，`ddl-auto=create-drop`）：
启动直接失败在 `ScriptMetadataRegistrar.validateEntityReferences` 上，报「表不存在」。

**做法**：`ImportBeanDefinitionRegistrar` + `AutoConfigurationPackages.register`。

```java
public class ScriptJpaPackageRegistrar implements ImportBeanDefinitionRegistrar {
    @Override
    public void registerBeanDefinitions(AnnotationMetadata metadata, BeanDefinitionRegistry registry) {
        AutoConfigurationPackages.register(registry,
                ScriptKeyRefEntity.class.getPackageName(),
                ScriptKeyRefRepositoryImpl.class.getPackageName());
    }
}
```

注册进 `AutoConfigurationPackages` 后，`JpaBaseConfiguration#getPackagesToScan()` 拿到的是
「业务包 + 框架包」的并集（Spring Boot 自己的 starter 也是这条路），Spring Data 的仓储扫描
同样以它为默认基包。

**几个刻意的选择**：

| 选择 | 理由 |
|---|---|
| 放 starter，不放 infra | `AutoConfigurationPackages` 是装配层 API；infra 不引 autoconfigure，「引入即生效」那一半归 starter |
| 包名从 `Class#getPackageName()` 取，不写字符串 | infra 挪包时注册自动跟着走，不会静默失效 |
| 只注册 `entity` 与 `repository` 两个包 | 注册面越小越好；仓储包是为将来加 Spring Data 接口留的口子，当前框架仓储仍是 JDBC |
| 与 `ScriptAutoConfiguration` 拆开 | 条件不同：那边要 DataSource + Hibernate，这边只要 Spring Data JPA 在场 |
| `@ConditionalOnClass(name = ...)` 用字符串 | 业务方排除 JPA 时整段装配静默跳过，不因类缺失抛错 |

**为什么不能直接 `EntityScanPackages.register`**：`@EntityScan` 一旦存在，
`getPackagesToScan()` 就只看 `EntityScanPackages`，忽略 `AutoConfigurationPackages`。
反过来在业务方**没有** `@EntityScan` 时抢先注册 `EntityScanPackages`，会让基包只剩框架包，
业务实体全丢 —— 两种方向都是坑。所以只走 `AutoConfigurationPackages`（合并语义，安全），
把 `@EntityScan` 的边界写进 README「已知边界」，让显式声明扫描路径的人自己补包。

**代价**：框架包进了业务应用的扫描面。Spring Data 会多扫两个包（当前 0 个候选），
Hibernate 会多注册两个实体（不多建表，反正是自己的表）。
换掉的是「每个接入方都要抄一遍 `@EntityScan`，漏抄就在启动或首次写脚本时炸」。

## 15. 还没收敛的部分

| 项 | 现状 | 建议 |
|---|---|---|
| annotation 模块依赖 | 只声明 `lombok:provided`，零运行时依赖 | 保持；如需防回归可加 enforcer `bannedDependencies` |
| 批量删除 | `deleteAllInBatch` / JPQL 批量删除不触发拦截器，CONTENT / REF 脚本残留 | 补巡检 SQL（README 已给），或提供显式批量清理接口 |
| 共享 key | CONTENT / REF 语义下删一个聚合会删掉共享脚本 | 文档已声明「共享请用 KEY 模式」，未做引用计数 |
| CONTENT 的行定位 | 依赖映射元模型定位「表 + 主键列 + 脚本列」，只在单表 / 单主键列 / 非公式列时成立；联表继承、组合主键、`@Formula` 时退化（拿不到历史 key 就新建，打 WARN） | 需要覆盖这些映射时改用 REF，或把主键列/表名做成可配置 |
| 草稿清理 | `status=DRAFT` + `update_time` 双条件，默认 24h / 每 10 分钟 | 多实例部署时各实例都会扫同一张表，条件更新是幂等的，暂不加分布式锁 |
| 容器元素类型 | `Map<String, OrderLine>` 只展开成 `Map`，泛型在反射层被擦除 | 容器只表达形状是刻意选择；若要补元素类型提示，得改用 `getGenericType()` 解析 `ParameterizedType`，属 P1 |
| schema 运行期定制 | `ScriptMetadataContext` 同时持有执行元数据与 schema 补丁 | 定制能力变复杂时拆出独立的 `ScriptMetadataResolver` |

## 16. CONTENT 模式：字段是 String 正文，key 靠「回查这一行」拿回来

**问题**：CONTENT 的诉求是「字段类型必须是 `String`，值是正文」。但业务表那一列物理上必须是 key
（三种模式共用列结构，编辑器、执行、缓存、跨对象共享都按 key 走）。于是产生两个缺口：

1. **读方向**：列里是 key，实体上要看到正文；
2. **写方向**：实体上是正文，列里要写回 key；而且更新时不能每次都生成新 key，
   否则「同一条业务数据对应一串脚本行」，旧 key 全部悬空。

**两个用不上的入口**（是 Hibernate 的行为边界，不是实现偏好）：

- `Interceptor#onLoad` 没有调用点 —— Hibernate 6 的接口里保留了这个方法，但全库字节码里**找不到任何调用点**，
  覆写了也不会被调用，所以读方向不能放这里；
- `previousState` 里不是列值 —— 拦截器的 `onFlushDirty` 能拿到「这一行原来的 state」，
  但里面是**转换后**的值（正文），不是列里的 key。历史 key 只能回查那一行。

**实现（三处配合）**：

| 环节 | 做法 | 原因 |
|---|---|---|
| 读 | `ScriptContentConverter`（`AttributeConverter<String,String>`）把 key 换成正文 | Hibernate 6 唯一还能介入读路径的地方 |
| 写 | 拦截器在 `onSave` / `onFlushDirty` 里改写 `state[i] = key`，并写脚本行 | state 允许被拦截器改写，INSERT / UPDATE 用的就是这个数组；实测列里确实落的是 key |
| 历史 key | `ScriptRowAccessor` 按主键回查：`select <脚本列> from <业务表> where <主键> = ?` | 列里那句 key 是唯一权威来源；映射元模型负责解析表名/列名，命名策略与 `@Column` 都已处理过 |

**表名与列名只走映射元模型**：`Joinable` / `OuterJoinLoadable` 上的 `getTableName()` /
`getPropertyColumnNames(String)` 是最顺手的入口，但 Hibernate 7 已把它们并进 `EntityPersister`
（`OuterJoinLoadable` 删除），依赖它们会在升级时编译失败。
这里用三个跨版本稳定的入口：`getMappedTableDetails().getTableName()`、
`findAttributeMapping(属性)` 得到的 `BasicValuedModelPart#getSelectableName()`、
`getIdentifierColumnNames()` —— 同一段实现在 6.5.3 与 7.4.5 的 jar 上分别实测编译通过。

**为什么不用 owner 映射表**：看起来更「正规」，但有一个绕不过去的时序问题 ——
自增主键（IDENTITY）在 `onSave` 阶段还是 `null`，映射行没法在插入时写；
要补就得挂 `postFlush` 再回读主键，等于「为了省一次 select，换来一条延迟写入 + 一个窗口期」。
而这一行的列里本来就有 key，回查是确定性的。**用一次 select 换掉一张表与一个时序漏洞。**

**行为边界**：

- 插入没有行、也没有历史 key → 一律新建，这是正确行为，不是缺陷；
- 历史 key 对应的脚本行被删掉（巡检、人工清理）→ 按**原 key** 重建，业务侧持有的 key 不失效；
- 正文被清空 → 视为解除绑定，脚本行一起删；
- 保存多一次 `select`；`REF` 模式没有这一步，两者落库结果完全一致；
- `ScriptRepositorySupport`（非 JPA 路径）**不处理 CONTENT**：它拿不到「这一行的旧列值」，
  这类字段会被跳过（只打 debug 日志），脚本行与列里的 key 都不会被维护 —— 用 CONTENT 就必须走
  实体拦截器；KEY / REF 在该路径下正常工作。

## 17. 文档型聚合：只保留 REF 批量存储，不做模式转换器

**背景**：`@Lob` 一列装整个聚合（`nodes` + `strategies` 的 JSON）时，脚本字段不是实体属性，
KEY / CONTENT / REF 三套 JPA 挂载点（converter、拦截器 state、主键回查）全部失效。
最初考虑过 `GroovyScriptTransformer`（传入对象 + 目标模式，返回同一对象），最终放弃。

**为什么不做转换器**：

- `ScriptMode` 决定 Java 字段类型：KEY / CONTENT 是 `String`，REF 是 `ScriptKeyRef`。
  目标模式跨类型时，同一个字段装不下目标结构；返回新对象则要通用克隆/换类，框架无法可靠做到。
- KEY ↔ CONTENT 同为 `String`，看似可原地转换，但 CONTENT → KEY 必须先落库才有 key，
  纯转换只能产出悬空 key；转换后注解仍是 CONTENT，二次扫描会把 key 当正文。
- 因此“instance + mode → instance”没有通用合法语义，转换能力取消。

**唯一入口：`GroovyScriptBatchStore`（REF-only）**

REF 是唯一同时携带正文与 key 的形态：保存不需要历史 key 回查、不需要模式参数、
对象里放的就是最终要写入的两样东西。对象图出现 KEY / CONTENT 字段时，
用 `ScriptRefFieldScanner#scanIncludingEmpty` 连空值字段一起看见并 fail-fast。

| 操作 | 语义 | 新建 key | 删除行 | 状态 |
|---|---|---|---|---|
| `save` | upsert | 是 | 否 | READY |
| `replace` | 严格覆盖，key 必须已存在 | 否 | 否 | 保持原状态 |
| `delete` | 删除当前对象图引用的脚本 | - | 是 | - |
| `deleteByKeys` | 按 key 显式批量删除 | - | 是 | - |
| `sync(previous)` | 当前图 upsert + 旧图独有 key 删除 | 是 | 是 | 按 save |

**批量与事务**：

- 仓储 SPI 增加 `saveAll` / `updateContentAll` / `findExistingKeys` / `deleteAll`；
  默认实现逐条委托，JDBC 实现用 `batchUpdate` + 分片 IN（默认 500）。
- `replace` 的存在性校验独立于 update 影响行数：部分数据库在值未变化时也返回 0，
  不能据此判定「行不存在」。
- `saveAll` 对 update 返回 0 的记录再查存在性，确实缺失才 insert；
  insert 与并发写入撞主键时回退为逐条 upsert。
- 所有写入使用调用方事务，不做独立事务；与 Hibernate 拦截器互斥使用。
- REF 语义是「脚本从属于聚合」，`delete` 不做引用计数；共享 key 仍应使用 KEY 模式。
