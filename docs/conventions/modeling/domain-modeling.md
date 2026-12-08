# 模型设计规范（全工程）

> 来源：改编自 `hr-domain` 的领域建模规范（`docs/conventions/modeling/domain-modeling.md`，issue #27 裁决结论），按 `springboot-script` 的框架库形态适配。
> 适用范围：`springboot-script-annotation` / `springboot-script-framework` / `springboot-script-infra` / `springboot-script-interface` / `springboot-script-starter` / `examples` 全部模块。
> 本文件只回答「对象应该怎么建模」，不写脚本能力的业务口径（能力细节见根 `README.md` 与 `docs/design.md`）。

优先级：**P0** 违反即埋 bug，新增代码必须遵守　**P1** 应当遵守，存量逐步还债　**P2** 建议

本项目是**框架库**而非纯领域仓库：没有聚合根与领域事件的业务建模诉求，但「分层依赖、值对象不可变、构造即合法、状态枚举化、不静默降级、端口隔离」这些规则同样适用，且因为下游是业务方，违反的代价被放大到所有使用方。

## 一、分层与依赖（P0）

### 1.1 模块依赖单向，禁止环

依赖方向永远是 `starter → infra/interface → framework → annotation`，只向下；出现环就是边界错了。

- `annotation`：只有注解与 schema 模型，唯一依赖 `lombok:provided`，零运行时依赖；
- `framework`：纯能力层（值对象、schema 生成、上下文、执行器、缓存），**不含 JPA、不依赖自动装配**；
- `infra`：JPA 实体、JDBC 仓储、Hibernate 拦截器、属性转换器、元数据注册器，`jakarta.persistence` **只出现在这一层**；
- `interface`：REST 控制器与响应 pojo；
- `starter`：**全部自动装配**（`@AutoConfiguration`、`@ConfigurationProperties`、`AutoConfiguration.imports`）。

**反例**：`infra` 反向引用 starter 的 `ScriptProperties`，形成 `starter → infra → starter` 环。现状正例：`ScriptMetadataRegistrar` 只接收 `ApplicationContext`、`boolean metadataStrict` 与 `ObjectProvider<EntityManagerFactory>`。

### 1.2 装配只在 starter，能力模块「引入不自动生效」

`infra` 与 `interface` 只提供 Bean 的**实现**，不提供 `@AutoConfiguration`、`@ConfigurationProperties` 和 `META-INF/spring/...imports`。需要单独用 `infra` 时，业务方显式 `@Import` 或自己声明 Bean。

**理由**：「引入哪个模块就自动生效」这类隐式行为会把装配边界从「一份清单」退化成「这个包里的所有东西」。

**正例**：`ScriptWebAutoConfiguration` 逐个声明四个 `@Bean`（三个控制器 + 异常处理），`@ConditionalOnMissingBean` 允许业务方替换；不用 `@ComponentScan` 整包接管。

### 1.3 外部能力一律走端口

仓储、key 生成、缓存同步、脚本引擎，能力侧只定义接口（端口），实现由装配或调用方注册：

- `ScriptKeyRefRepository`（脚本行读写，八个抽象方法 + 四个默认批量方法）；
- `ScriptKeyGenerator`（key 发号）；
- `ScriptCacheSynchronizer`（多实例失效广播）；
- `ScriptMetadataProvider`（元数据由业务方显式定义）。

**端口入参是数据快照，不传业务聚合**：仓储端口收 `ScriptRecord` / `ScriptKeyRef`，不收业务实体，避免基础设施反向改业务状态。

**未注册实现时显式失败**，不允许返回空实现让下游误判（正例：拦截器读取口未注册时 fail-fast）。

### 1.4 上下文单例持有可替换实现

`ScriptKeyRefContext` / `ScriptMetadataContext` / `ScriptKeyGeneratorContext` / `GroovyScriptEngineContext` 是注册表：生产由 starter 装配注册，测试里 `register(...)` 注入。`private static` 可变状态必须收敛到 `XxxContext` / `XxxCache`，不散落在业务类里。

### 1.5 共享能力下沉，不在模块内复制

两个以上模块都要用的模型/算法放在最底层的合适模块（注解与 schema 模型在 `annotation`，值对象与执行器在 `framework`），使用方只依赖接口；禁止同一实现复制到各模块。

**反例**：`infra` 与 `interface` 各写一套 `ScriptStatus` 归一逻辑——口径升级要改两处，行为迟早分叉。

## 二、值对象与实体（P0）

### 2.1 先分清实体与值对象

- **实体**：有生命周期、有 id、状态会变、相等性看 id（本项目的 JPA 实体在 `infra`）；
- **值对象**：无 id、不可变、整体替换、相等性看值、构造即合法（`ScriptKeyRef` / `ScriptMetadata` / schema 模型）。

**判据**：换个实例但「还是同一个东西」→ 实体；换个实例就「不是那个东西」→ 值对象。

**正例**：`ScriptKeyRef` 正文不可变，修改走 `change(content)` 返回**新实例**，key 跟随搬运；业务对象 `setScript(loaded.getScript().change(...))` 整体替换。
**反例**：值对象开 `@Setter`——一旦可变，`equals/hashCode` 与哈希容器全部失效，「key 跟着正文走」的不变量也无法保证。

### 2.2 值对象构造即合法

不变量在构造器/工厂里强制（fail-fast），不提供「先建空对象再填字段」的路径。

**正例**：`ScriptKeyRef.of(content)` 构造期校验；`ScriptMetadata.builder(type)` 必填项缺失即失败。
**反例**：`@NoArgsConstructor` + `@Setter` 的「先 new 再填」双轨制——同一类型既有合法对象也有半成品对象，下游只能到处判空。

### 2.3 实体的同一性单独命名，不覆盖 `equals`

实体相等性用 `isSameAs`（同引用，或同类 + id 非瞬态且相等）；**不覆盖 `equals`**、不挂 `@Data`。

**理由**：id 会从瞬态变成持久化值，`equals` 语义随生命周期漂移；放进 `Set`/`Map` 后哈希桶位置失效。

### 2.4 集合出口只读，且收到内层

getter 返回 `List.copyOf(...)` / `Map.copyOf(...)`；只收外层不算收口，内层对象自己的集合也要收。对象图扫描（`ScriptRefFieldScanner`）拿到的字段集合同理。

### 2.5 落库形态显式声明，不依赖默认映射

枚举落库一律 `@Enumerated(EnumType.STRING)`：Hibernate 默认按序号映射，枚举增删值会让历史行语义全错。

**正例**：`ScriptStatus` 落库值是枚举名（`READY` / `DRAFT`），读取用 `ScriptStatus.of(value)` 统一归一。

## 三、构造与工厂（P0）

### 3.1 每个对象只有「新建」「全参」两条正规入口

- **新建**：最小启动参数、无 id / 无 key；
- **全参 / 重建**：从存储重建，id、key 由存储给出，并在 javadoc 注明「从存储重建时使用」。

**正例**：`ScriptKeyRef.of(content)`（新建，key 待回填）与 `ScriptKeyRef.of(key, content)`（重建，key 已存在）。
**反例**：一个类 4~5 个构造，读代码的人判断不出正规入口；每多一个构造，调用方就多一次「这个是不是有特殊语义」的犹豫。

### 3.2 少传参数用 `null` 表达，不开少参重载

可为空的字段显式传 `null`，不为「少传几个」另开构造。两个签名会让调用方以为少参那个有特殊语义，实际只是省了两次 `null`。

### 3.3 特殊口径才用静态工厂

确实是另一种口径才开静态工厂（`of` / `builder`），工厂内部仍走基础构造；不要把所有权构造都改成 `of`。

### 3.4 有约束的值不进构造器

带取值范围/格式要求的值只走领域动作，构造器只给合法初值。多一条直接赋值路径，校验就形同虚设。

**正例**：脚本正文修改只能走 `ScriptKeyRef.change(...)`；元数据运行期修改走 `ScriptMetadataContext.extend(type, consumer)`，不给 `ScriptMetadata` 开任意 setter。

### 3.5 key / id 不允许外部随手改

key 由框架生成器（`ScriptKeyGenerator` 端口）产生、由仓储回填，回填入口只对框架内部可见，不给业务代码开 `setKey`。

**草稿是状态，不是另一种 key**：创建草稿时就生成最终 key，编辑正文、晋升都不换 key——业务对象里存下的 key 永远不会失效。

### 3.6 不为测试加构造

测试需要 key 就先走 `save`/`saveDraft` 拿到，或走重建工厂表达「这是已存在的数据」；构造签名不因测试便利放宽。

## 四、行为与状态（P0）

### 4.1 行为写在对象上，Service / Registrar 只做编排

**判据**：这个方法如果只有一个对象的字段参与，它就该在这个对象上。装配类、注册器、控制器负责取数据、调对象、做映射。

**正例**：正文替换在 `ScriptKeyRef.change`；schema 展开在 `ScriptMetadataContext#schema`。
**反例**：把「key 是否合法」的校验散落在控制器与拦截器两处，被校验对象自己不知道什么叫合法。

### 4.2 状态用枚举，不用 int / 字符串常量

状态是一等概念：`enum`，转换集中一处，非法转换显式抛错。

**正例**：`ScriptStatus.of(value)` 把 `null` 与空串归为 `READY`（这是**显式声明的兼容口径**：老库加列不洗数据），遇到未知值直接抛异常。
**反例**：各处手写 `"DRAFT".equals(status)`——归一口径失去唯一真源。

### 4.3 状态推进要幂等或显式拒绝

要么幂等（重复调用同结果），要么明确抛「状态不对」，不允许「第二次调用静默改一半」。

**正例**：草稿晋升只改状态、不换 key，重复晋升幂等；`replace` 任一 key 缺行整批失败且保留原状态。

### 4.4 模式与类型冲突一律 fail-fast，且发生在启动期

校验发生在应用启动阶段（`ScriptMetadataRegistrar` 遍历 JPA 元模型），不等到运行时第一次保存。

**正例**：`mode = KEY/CONTENT` 打在 `ScriptKeyRef` 上、`mode = REF` 打在 `String` 上、同一 `type` 被两个 provider 定义——都启动失败。
**反例**：把冲突留到运行期第一次 flush 才暴露，业务方在测试环境永远发现不了。

### 4.5 拒绝要带对象、动作、期望

异常信息包含「谁 + 想做什么 + 为什么不行」，供现场直接转述；不用 JVM 原文（`NullPointerException` / `ClassCastException`）。

**正例**：「脚本元数据未注册, type:null」直接指向漏写 `type` 的字段。

### 4.6 不静默降级

算不出来、取不到、没配置，三者语义不同，不能都退化成同一个默认值。

**正例**：`invokeKey` 对「key 为空」返回 `null`（没配脚本），对「key 非空但库里没有」抛异常（脚本丢了）——两种情况语义不同，不混在一起。
**反例**：把「脚本丢了」也返回 `null`，业务方以为没配脚本，实际是数据丢失。

**已知边界的例外必须写进文档**：如 `ScriptContentConverter` 读方向缺失降级、非 strict 模式跳过空 `type` 字段——这些是刻意兼容口径，须在 README「已知边界」登记，不允许新增未登记的静默降级。

## 五、查询、命名与职责归属（P1）

### 5.1 `get` / `find` / `require` 按返回数量定

- 返回一条 → `getXxx`（返回对象或 `Optional` 都叫 get）；
- 返回多条 → `findXxx`（如 `findExistingKeys`）；
- 必须存在否则报错 → `requireXxx`。

**反例**：「可能为空所以叫 find」——判据错了，`get` 返回 `Optional` 已完全表达「可能没有」。

### 5.2 `get` 是纯查询

不校验、不抛业务异常、不改状态；「找不到」由返回值表达。

### 5.3 名字必须体现模式与语义

契约类统一后缀，命名体现所用模式：`*Context`（注册表）/ `*Cache`（缓存）/ `*Gateway`（执行入口）/ `*Repository`（端口）/ `*Converter`（属性转换）/ `*Registrar`（启动注册）/ `*Provider`（业务方扩展点）/ `*Scanner`（对象图/注解扫描）。

**反例**：实现期临时词（`Util2` / `Helper` / `Manager` 一把梭）；名字与职责对不上，评审无法从名字反推边界。

### 5.4 静态函数的归属判据

- ❌ 承载**单个对象**的判断 → 必须是实例方法；
- ✅ 允许：常量、值对象静态工厂、内部静态类、作用在**集合整体**上的规则执行（如 `GroovyScriptBatchStore.saveAll`）。

**口诀**：第一个参数是「某个对象」，它就该是那个对象的实例方法。

### 5.5 禁止「空私有构造 + 公有静态方法」的工具类

上下文一律构造注入或 Context 注册；一个对象一个公有入口；静态方法只允许无状态纯计算与类型自身语义。

### 5.6 规则外置到策略/端口，而不是 if-else 堆在方法里

**判据**：这条规则会不会因为「某个使用方要求不一样」而改？会 → 外置成端口或可替换 Bean。

**正例**：key 发号走 `ScriptKeyGenerator`；多实例缓存同步走 `ScriptCacheSynchronizer`；旧表兼容走业务方自定义 `ScriptKeyRefRepository` Bean。

## 六、脚本与强类型契约（P1）

本项目自身就是脚本框架，这一节同时约束「框架怎么暴露契约」与「示例/测试怎么用脚本」。

### 6.1 元数据由代码显式定义，是唯一事实源

`ScriptMetadataProvider` 按 `type` 给出完整 `ScriptMetadata`（method / returnType / binds / requests），纯内存不落库。框架不扫描声明类、不提供扫描期扩展点。

**理由**：落库换不来内存收益，却引入「删除不同步」——多一份副本就多一处漂移。

### 6.2 执行必须走统一网关

业务与示例一律 `ScriptGateway.invoke / invokeKey / invokeField`；需要显式事务模式时注入 `ScriptExecutor`。**不在业务类里 `new GroovyShell()`**。执行环境、编译缓存（按正文 SHA256）、错误上下文只有一处能统一维护。

### 6.3 schema 是派生物，按需现算不常驻

schema 只在编辑期被读取，每次请求由 `ScriptMetadataContext#schema(type)` 反射展开；运行期补丁走 `extendSchema`（只存动作、不存 schema 本身）。改元数据后 schema 自动跟随，不允许出现「编辑器能选到字段、执行时没注入」的裂缝。

### 6.4 展开规则有硬边界

深度上限 3 层、环形引用按类型去重；JDK 类型（含 `Map` / `List` / `Set`）不展开内部结构——容器只表达「形状确定、key 运行时定」，不假装知道 key 列表。

### 6.5 校验与试运行不落库

`compile` 只做语法校验；`execute` 试运行按元数据声明的类型反序列化 `binds`。配置期能力失败返回原因（响应信封 `success=false` + 稳定 `errCode`），不抛裸异常给前端。

## 七、时间、标识与副作用（P0）

### 7.1 时间二分法：输入参数 或 对象自取，不注入 `Clock`

1. 业务需要知道「这次操作发生在几点」→ 作为**输入参数**传入（正例：草稿清理判定收截止时刻）；
2. 业务只需记录「何时更新」→ 对象**自取**系统时间（正例：`update_time`）；
3. 测试想控制「现在几点」→ 测试诉求，不进模型，用区间断言或替换端口。

### 7.2 key 由框架端口生成，业务不发号

key 走 `ScriptKeyGeneratorContext` → `ScriptKeyGenerator`；业务代码不出现自行拼 key / UUID 当 key 的路径，否则「草稿即最终 key」「更新不换 key」两条不变量无法保证。

### 7.3 副作用与事务边界对齐

- 写操作在事务提交前，缓存**失效**而不是**写缓存**——回滚会让缓存留下库里不存在的正文；
- 多实例广播只发 key 不发正文，漏一条消息最多多读一次库，不会读到错误内容；
- 拦截器在 flush 期间追加写动作会被 `ActionQueue` 丢弃，所以脚本行写入走 Hibernate `Interceptor`，不走实体监听器、不在 `AttributeConverter` 里写库；
- 批量操作（`GroovyScriptBatchStore`）使用调用方事务，批量写失败整体回滚。

### 7.4 外部数据以快照进入

框架需要业务侧数据时（如 CONTENT 模式回查历史 key），通过映射元模型定位「表 + 主键列 + 脚本列」后 JDBC 回查，不持有业务实体引用。

## 八、可测性（P1）

核心一条：**测试不得改模型**。

- 不加测试后门（跳过校验开关、`@VisibleForTesting`、摆状态的 setter）；判据是「这个能力离开测试是否仍成立」；
- 缺陷修复先写失败用例（红灯），再实现（绿灯），重构后全量回归；
- `examples` 兼作 **API 契约测试**：断言「照抄这个工程的写法能不能跑通」，框架改签名它们必须先红；示例不参与覆盖率分母（`jacoco.skip=true`）；
- 覆盖率门槛见根 `README.md` 第十节：模块 `jacoco:check` 与 Codecov 聚合两道闸门，新增代码 ≥ 70%。

## 九、文档与演进（P2）

核心一条：**文档只写现状，且与代码同一次交付**。

- 模型/接口/配置变更同步更新根 `README.md` 与 `docs/design.md`，过程记录不入 `conventions/`；
- 刻意兼容口径与已知边界必须登记（README「已知边界」），未登记的静默降级视为缺陷；
- 未定口径追加编号讨论，不复用旧编号；定案前不当作硬规范执行。

## 判据口诀速查

1. 换个实例还是「同一个东西」？→ 实体；不是 → 值对象。
2. 这个方法只有一个对象的字段参与？→ 写成它的实例方法。
3. 第一个参数是某个对象？→ 它就该是那个对象的实例方法。
4. 这个能力离开测试还成立吗？→ 成立是能力，不成立是脚手架。
5. 这条规则会不会因为「某使用方不一样」而改？→ 会，就外置成端口/可替换 Bean。
6. 这个方法返回一条还是多条？→ get / find；必须存在 → require。
7. 算不出来、取不到、没配置，是同一种情况吗？→ 不是，不许合并成一个默认值。
8. 冲突在启动期能发现吗？→ 能就不要留到运行期第一次保存。
9. 多一份副本会不会多一处漂移？→ 会，就收敛到唯一真源。
10. 这个类挂 `@Data` 了吗？→ 值对象必须不可变，实体不覆盖 `equals`。
