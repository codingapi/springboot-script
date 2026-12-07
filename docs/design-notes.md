# 设计决策记录

记录关键取舍、被否掉的方案，以及支撑判断的实测结果。
这里是「为什么这么写」的答案，使用方式见 [README](../README.md)。

## 1. 元数据必须能独立于脚本存在

**问题**：旧框架 `new GroovyScript(key, type, method, returnType)` —— 类型约束寄生在脚本实例上。
后果是「没建脚本就拿不到方法名」，业务对象想执行脚本必须先建一个脚本，而脚本建了业务对象没建，
就留下永远没人用的孤儿行。

**决策**：`ScriptMetadata` 以 `type` 为主键，由 `@ScriptType` 声明类在启动时产生。
`@GroovyScript(type = "order")` 只是**引用**，缺 type 的脚本照样落库执行（整体运行）。

**收益**：

- 新增业务对象不需要先造空脚本；
- 一个脚本都没建时，前端编辑器也能拿到完整类型约束（`GET /api/script/metadata/{type}/schema`）；
- 元数据集中在声明类，改方法名不用去改一堆脚本行。

**代价**：多一张表、启动时多一次扫描。启动期用 JPA 元模型反查字段引用，
type 拼错在启动阶段告警（`metadata-strict=true` 直接失败），不等到第一次执行。

## 2. key 必须跟着正文回读

**问题**：早期实现里转换器拿到的其实是 key：

```java
public String convertToDatabaseColumn(ScriptKeyRef ref)  // 出：key
public ScriptKeyRef convertToEntityAttribute(String key) // 入：key
```

但领域对象只保留了 `getContent()`，**身份信息在这一行被丢弃**：

```java
order.setScript(entity.getScript().getContent());   // key 没了
```

到保存时，`ScriptKeyRefParser` 面对一个裸 `String`，除了新生成一个 key 别无选择。
它不是 bug 的源头，只是「信息已丢」的症状。

**决策**：领域字段用值对象 `ScriptKeyRef`，同时携带 `content` 与 `key`，
load 时 key 天然回到领域，save 时直接搬运。

**约束（不是风格问题，是正确性问题）**：

- `content` 不可变，`change(String)` 返回新实例 —— Hibernate 对带 converter 的属性做脏检查用 `equals`，
  原地改会让 loadedState 与当前值同引用，被判定「未变更」→ 不发 UPDATE → 静默丢改动；
- `equals/hashCode` 基于 `(key, content)`；
- `bindKey` 只允许 `null → 值`，且幂等（同一对象多次 flush 只能产出一个 key），
  所以回填修改本实例、不产生新对象。

## 3. 写脚本只能走 Hibernate Interceptor + JDBC

这是本项目踩得最深的一处。四个方案，前三个都实测失败：

| 方案 | 结果 |
|---|---|
| `AttributeConverter#convertToDatabaseColumn` 里 `repository.put()` | ❌ `merge` 路径下写入被丢弃，业务表留下悬空 key、正文永久丢失；首次 `persist` 恰好能跑通，所以只测新增的 e2e 是绿的 |
| `Integrator` + `EventListenerRegistry.appendListeners` | ❌ registry 里能看到监听器（`preInsert listeners=[ScriptEntityEventListener@...]`），但事件永不触发 —— 运行时用的是 SessionFactory 构建期的分组快照 |
| JPA 实体监听器里用 `EntityManager` 写脚本 | ❌ 与第一条同因：`ActionQueue` 按进入时长度遍历，flush 期间追加的写被丢弃 |
| `Interceptor` + JDBC upsert | ✅ 立即执行、同事务、拿到同一个连接 |

**实测轨迹（修复后）**：

```
新建： update t_script_key set ... where id=?   → 0 行
       insert into t_script_key (id, meta_type, content, update_time) values (?,?,?,?)
更新： update t_script_key set content=?, meta_type=coalesce(?, meta_type), update_time=? where id=?
       行数不变，无 insert
删除： delete from t_script_key where id=?
```

**代价**：拦截器是 Hibernate 专有 API，且是全局单例（应用自己配的会被替换，已打 WARN）。
非 Hibernate 场景走 `ScriptRepositorySupport`（可选基类）或直接调上下文。

## 4. 宁可每次都写，也不做脏检查

**决策**：key 存在就整行覆盖，`onFlushDirty` 只要触发就写一次。

**理由**：脏检查需要调用方（转换器/监听器/仓储）在正确时机协作，漏一处就是静默丢数据；
多一次 `update` 的代价相对于「脚本内容丢了」可以忽略。这也是业务侧「零改动」的前提
—— 仓储里不写任何脚本代码，框架照样知道该写。

**代价**：实体任意字段变更都会带一次脚本 `update`。对脚本这种低频写、高频读的数据可以接受。

## 5. 双模以「字段类型」为界，数据库列保持同构

**问题**：存量系统的字段是 `@GroovyScript String`（值 = key）。如果新框架只支持
`ScriptKeyRef`，所有存量字段都要改类型，而改类型在很多人印象里意味着改表 + 洗数据。

**决策**：同一张表、同一套列（都是存 key 的 `varchar`），用字段类型区分语义：

| 字段类型 | 模式 | 字段值 |
|---|---|---|
| `ScriptKeyRef` | CONTENT | 正文 |
| `String` + `@GroovyScript` | KEY | key |

**关键性质**：迁移不是数据迁移，只是字段声明迁移。

- KEY → CONTENT：改类型 + 加 `@Convert`。列里本来就是 key，读出来 `load(key)` 得到正文；
- CONTENT → KEY：去掉 `@Convert`，类型改 `String`。业务侧直接拿到 key。

两种方向都不需要动库、不需要双写、不需要停机。

**为什么 `AUTO` 以类型推断而不是配置全局开关**：全局开关会让「一半表已迁移」的状态无法表达；
逐字段声明允许按模块推进，同一个聚合里也能混用。显式 `mode` 只在「想提前失败」时才需要。

**冲突处理**：`KEY` 配值对象、`CONTENT` 配 String、注解打在其它类型上，一律启动失败。
放在启动期而不是运行期，是因为这类错误与数据无关，越早暴露越好。

## 6. KEY 模式不级联删除、不写库

**决策**：

- KEY 字段保存时**不**碰脚本表（不回填、不写正文、不补 `meta_type`）；
- 删除业务对象时**不**删除脚本。

**理由**：KEY 是「引用」，同一个 key 可能被多个业务对象复用（旧框架里这是常见做法）。
如果按 CONTENT 的语义级联删除，删一个业务对象会把别人的脚本一起删掉。

CONTENT 的语义才是「脚本从属于聚合」，所以只有它级联。

**可选严格校验**：`key-strict=true` 时，保存前校验 key 是否存在，缺失直接失败。
默认关闭是因为存量场景里业务行可能先落库、脚本后补，强制校验会挡住正常流程。

## 7. 缓存只失效，不写入

**决策**：写入/删除后 `evict(key)` 并广播，而不是把新正文塞进缓存。

**理由**：写操作发生在事务提交前。如果此时写缓存而事务回滚，缓存里就留下了一个
库里不存在的正文 —— 之后所有读都会拿到错误内容，且很难排查。
失效最多多一次库查询，不会返回错误内容。

**跨实例**：只广播 key（`ScriptCacheSynchronizer#publish`），不广播正文。
正文可能很大；而且漏掉一条消息的后果是「多读一次库」，不是「读到错误内容」。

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

**被否掉的方案**：`draft:` 前缀的临时 key + 独立草稿表，保存业务对象时把临时 key 换成正式 key。
否掉的原因有两个：

- 晋升要换 key，业务对象里存下的旧 key 立刻失效，拦截器必须回写实体 `state` 数组，
  「key 一生不变」这条最省心的性质就没了；
- 需要维护 `临时 key → 正式 key` 的映射，以及映射本身的过期清理，等于多一个状态机。

**决策**：草稿只是脚本行上的一个状态，与正式脚本共用同一张表、同一套列。

- 草稿创建时就用正式规则生成 key，**晋升只做 `update ... set status='READY'`**，key、正文都不动；
- 晋升时机是「业务对象真正引用它」—— KEY 模式在实体 flush 时由拦截器条件更新
  （`where id=? and status<>'READY'`，正常情况下匹配 0 行）；
- 兜底清理是 `delete from t_script_key where status='DRAFT' and update_time < ?`，
  正式脚本不在扫描范围内；
- 历史行没有 `status` 列，值为 `null`，语义等同正式，**升级不需要洗数据、也不需要非空列**。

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
- **`getMetadata` 要反查**：旧结构是脚本自带 method/returnType，新结构在 `@ScriptType` 声明类上，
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

**由此带来的两处改动**：

- 编译校验原本返回 `{success, message}` 的自定义 VO，现在失败走
  `Response.buildFailure("script.compile.error", ...)`、成功走 `Response.buildSuccess()`，
  VO 直接删掉 —— 信封里已经有 `success`/`errMessage`，再套一层就是重复建模；
- 404 全部改成 `HTTP 200 + success=false + errCode=script.null`。这不是忽略 REST 语义，
  而是这套接口的生命周期里「脚本不存在」是**业务可预期结果**（编辑器打开一个已被删的 key），
  前端需要拿到 `errCode` 做分支，而不是吞掉响应体只看状态码。

**错误码收敛**：旧框架只用字符串字面量（`script.null`、`script.compile.error`…），
散落在各个 catch 里。新增 `ScriptErrorCodes` 集中定义，新旧接口共用同一份，
避免「同一语义两个码」导致前端要维护两套分支。旧码一个都没改名。

**异常处理的边界**：`@RestControllerAdvice(assignableTypes = 三个脚本控制器)`，
不用全局 advice。否则使用方的业务接口抛 `IllegalArgumentException` 也会被翻成
`script.execute.error`，属于污染别人的错误语义。

## 11. 元数据动态扩展：保留旧 SPI，换掉入参

**问题**：旧框架的 `strategy` 包提供三种动态扩展，新框架第一版只做了注解扫描，等于把这些能力丢了：

| 旧 SPI | 作用 | 典型用途 |
|---|---|---|
| `GroovyMetadataGenerateStrategy` | 整体接管元数据构建 | 类型不来自 Java 类（配置中心、租户自定义字段） |
| `ScriptTypeMapping` | 扫描时把 Class 换成另一个 Class | 声明接口、实现类才是真实结构；泛型擦除 |
| `GroovyTypeFixStrategy` | 扫描后修正 `GroovyType` | Map 承载的动态属性补字段提示；只暴露白名单字段 |

**决策**：接口名与语义原样保留（`com.codingapi.script.strategy`），只换入参。

旧框架的入参是 `GroovyScript`（必须持有一个脚本实例），因为元数据寄生在脚本对象上；
新框架把元数据与实例解耦后，入参变成 `type + 声明类`：
`support(String type, Class<?> declaration)` / `generate(String type, Class<?> declaration)`。
`GroovyTypeFixStrategy` 干脆去掉 `GroovyScript`，只留 `fix(Class<?>, GroovyType)`。

这样「一个脚本都没建」时也能生成 schema —— 这恰好是旧框架做不到的。

**执行顺序**（与旧框架一致）：`generate`（命中即返回）→ 逐个类型 `mapping` → 扫描 → `fix`。

三个细节：

- **`generate` 返回 null 视为不接管**：旧框架只判断 `support`，返回 null 会直接让 `scanner` 返回 null，
  上层拿到空元数据。新框架允许「support 但这次不接管」，多策略链式回退更稳；
- **`mapping` 必须幂等**：子类型展开时会再次经过映射，非幂等策略会让类型反复替换；
- **`fix` 要放在判空之前**：`GroovyType` 本来可能一个注解字段都没有（纯动态属性），
  如果先 `isEmpty()` 再 `fix`，补出来的字段会被丢掉。

**桥接**：三个上下文是静态单例（framework 不依赖 Spring，扫描器是静态方法），
`ScriptStrategyRegistrar` 在 `InitializingBean` 阶段把容器里的策略 Bean 收进来，
用 `orderedStream()` 保证 `@Order` 生效 —— 「第一个命中的策略生效」这个语义依赖注册顺序。
时机早于 `ScriptMetadataRegistrar`（`ApplicationRunner`），所以启动扫描时策略已就绪。

**运行期增量**：另加了 `GroovyMetadataContext#extend` / `ScriptMetadataContext#extend`，
作用于「已生成的实例」而不是「扫描过程」，用于运行期才拿到的信息。
两层要一起改：只改 schema 不改执行元数据，会出现「编辑器能选到字段、执行时没注入」的裂缝。
`extend` 不触发持久化，外部来源的数据在应用启动时重新注入。

**代价**：`ScriptTypeMapping` 与 `GroovyTypeFixStrategy` 都持有静态状态，测试之间需要 `clear()`；
多实例部署时各实例各自注册，如果策略依赖外部配置，需要业务侧保证注入一致。

## 12. 装配只在 starter，能力模块不装配

**问题**：最初 `ScriptAutoConfiguration` 在 infra、`ScriptWebAutoConfiguration` 在 interface，
starter 只是四个模块的依赖集合。结果是「引了 infra 就自动装配」，装配逻辑散落，
starter 这个本该是唯一入口的模块反而是空的。

**现在的分工**：

| 模块 | 内容 |
|---|---|
| starter | 全部 `@AutoConfiguration`、`ScriptProperties`、`AutoConfiguration.imports`、集成测试 |
| infra | 实体、仓储、拦截器、元数据注册器（只提供实现） |
| interface | 控制器、异常处理、VO（只提供实现） |

依赖方向始终 `starter → infra/interface → framework → annotation`，没有环。

**唯一的阻碍是 `ScriptProperties`**：它原来在 infra 的 `autoconfigure` 包，被
`ScriptMetadataRegistrar` 直接依赖。搬到 starter 后，infra 再引用就形成
`starter → infra → starter` 的环。解法是依赖倒置 —— 注册器只收解析好的参数：

```java
new ScriptMetadataRegistrar(ctx, repository,
        props.isMetadataStrict(), props.getMetadataScanPackages(), entityManagerFactory);
```

registrar 因此只依赖 `boolean` 与 `List<String>`，配置类的形状变化传不进来。

**测试跟着装配走**：infra 原有的集成测试（实体、仓储、E2E、声明类、策略桥接）整体搬到 starter。
理由不是整齐，而是原路径已经跑不起来 —— 这些用例靠 `AutoConfiguration.imports` 才会装配，
imports 移到 starter 后 infra 的测试类路径上根本没有它，而 infra 又不能依赖 starter（会成环）。
搬过去反而让这批用例真正验证了「只引 starter 就能用」这个承诺。

**代价**：单独引 infra（不用 starter）的人需要自己 `@Import(ScriptAutoConfiguration.class)`、
自建 `ScriptProperties` 或直接 `new` 各组件；单独引 interface 同理。这是刻意的——不提供隐式生效。

**补记：接口层改用包扫描注册**。第一版是逐个 `@Bean` 声明三个控制器加一个异常处理，
加一个接口就要回来改一次装配类；而 `@ConditionalOnMissingBean` 让「业务方声明同名 Bean」
能静默替换控制器 —— 控制器是框架自己的端点，这个替换语义没有实际价值。现在改成：

```java
@AutoConfiguration(after = ScriptAutoConfiguration.class)
@ConditionalOnWebApplication(type = SERVLET)
@ConditionalOnClass(name = "org.springframework.web.servlet.DispatcherServlet")
@ConditionalOnBean(ScriptExecutor.class)
@ConditionalOnProperty(prefix = "codingapi.script.web", name = "enable", havingValue = "true", matchIfMissing = true)
@ComponentScan(basePackageClasses = ScriptController.class)
public class ScriptWebAutoConfiguration {
}
```

几个细节：

| 细节 | 说明 |
|---|---|
| `basePackageClasses` 而不是字符串 | 接口层挪包时扫描范围跟着走；顺带扫 `pojo` 子包（无组件注解，不产生 Bean） |
| 类级条件仍留在装配层 | 非 Web、没有 `ScriptExecutor`、`web.enable=false` 时整段不生效，扫描根本不会发生 |
| `legacy-api` 开关挪到控制器类上 | 包扫描没法按属性摘掉单个组件，只能给 `GroovyScriptCompatController` 自己加 `@ConditionalOnProperty`；`@Conditional` 对扫描到的组件同样生效 |
| 构造器注入靠单构造器 | 控制器都是 `@AllArgsConstructor`，Spring 4.3+ 单构造器隐式注入，不需要 `@Autowired` |

**代价**：控制器不再可被业务方 Bean 覆盖（`@ComponentScan` 与 `@ConditionalOnMissingBean` 不叠加），
要换就关掉 web 装配自己写。用例（`ScriptWebAutoConfigurationTest`）守着「扫到了」这件事 ——
扫描失效的症状是接口 404 而不是启动报错，这类错误最难在测试里被发现。

## 13. 框架包注册：别把 「配扫描路径」 留给业务方

**问题**：`ScriptKeyRefEntity` / `ScriptMetadataEntity` 在 `com.codingapi.script.entity`，
而 Spring Boot 扫实体只扫 `@SpringBootApplication` 所在的包。两边不相交时：

- 表不会被建（`ddl-auto` 只在持久化单元内的实体上生效）；
- `ScriptMetadataRegistrar` 启动末尾读 `t_script_metadata` 做引用校验 → 直接启动失败。

用业务方视角实测（基包 `com.acme.demo`，不写任何扫描注解，`ddl-auto=create-drop`）：

```
Caused by: org.h2.jdbc.JdbcSQLSyntaxErrorException: Table "T_SCRIPT_METADATA" not found
    at com.codingapi.script.metadata.ScriptMetadataRegistrar.validateEntityReferences
```

也就是说，第一版「引入 starter 就能用」这个承诺只在自己的测试工程里成立 —— 因为测试基包恰好是
`com.codingapi.script`，把 infra 包顺带扫进去了，问题被掩盖。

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

## 14. 还没收敛的部分

| 项 | 现状 | 建议 |
|---|---|---|
| `ScriptKeyRefConverter` 在 framework | framework 依赖 `jakarta.persistence-api`（`optional`，不传递） | 下沉到 infra，framework 只留纯值对象与 SPI |
| annotation 模块依赖 | **已收敛**：父 pom 不再注入依赖，annotation 只声明 `lombok:provided` | 保持；如需防回归可加 enforcer `bannedDependencies` |
| 批量删除 | `deleteAllInBatch` / JPQL 批量删除不触发拦截器，CONTENT 脚本残留 | 补巡检 SQL（README 已给），或提供显式批量清理接口 |
| 共享 key | CONTENT 语义下删一个聚合会删掉共享脚本 | 文档已声明「共享请用 KEY 模式」，未做引用计数 |
| 草稿清理 | **已实现**：`status=DRAFT` + `update_time` 双条件，默认 24h / 每 10 分钟 | 多实例部署时各实例都会扫同一张表，条件更新是幂等的，暂不加分布式锁 |
