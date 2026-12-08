# springboot-script

[![CI](https://github.com/codingapi/springboot-script/actions/workflows/ci.yml/badge.svg)](https://github.com/codingapi/springboot-script/actions/workflows/ci.yml)
[![codecov](https://codecov.io/gh/codingapi/springboot-script/branch/main/graph/badge.svg)](https://codecov.io/gh/codingapi/springboot-script)
[![Maven Central](https://img.shields.io/maven-central/v/com.codingapi.script/springboot-script-starter.svg?label=Maven%20Central)](https://central.sonatype.com/artifact/com.codingapi.script/springboot-script-starter)

面向企业应用的 Groovy 脚本能力：脚本正文、类型元数据、业务字段三者解耦。
脚本字段有三种模式：值是 key（`KEY`）、值是正文（`CONTENT`）、值对象同时携带正文与 key（`REF`）——
逐字段声明、可在同一聚合里混用，数据库列始终存 key，模式之间互换不改表、不洗数据；
存量代码用 `KEY` 即可零改动接入。

## 版本说明

| 版本线 | 最低 JDK 要求 | Spring Boot 版本 | 开发版本号 |
|---|---|---|---|
| 1.x | JDK 17 | Spring Boot 3.3.x | `1.0-SNAPSHOT` |

项目使用 Maven `${revision}` CI-Friendly 版本机制，正式发布时通过 `-Drevision=x.y.z` 指定版本号，
无需修改 pom；最新发布版本见顶部 Maven Central 徽章。

## 一、设计模型

脚本能力由三个对象协作：

| 模型 | 标识 | 职责 |
|---|---|---|
| `ScriptMetadata` | `type` | 描述脚本怎么被调用：方法名、返回类型、`binds`、`requests`、描述与标记 |
| `ScriptKeyRef` | `key` | 脚本值对象：不可变正文 + 持久化时回填的 key |
| `t_script_key` | 脚本 key | 脚本行：`meta_type`、`content`、`update_time`、`status` |

三条数据不变量：

1. 业务表的脚本列**始终存 key**，与字段模式无关；
2. 脚本正文只存在 `t_script_key`，业务字段按模式持有 key、正文或二者；
3. 脚本元数据只存在内存，不落库。

因此没有脚本行也能拿到完整类型约束，业务对象也不需要为了拿到方法名而先创建脚本。
既有接口 `/api/groovy-script/*` 由兼容层继续提供（见第六节），新功能统一走 `/api/script/*`。

## 二、模块

| 模块 | 职责 | 说明 |
|---|---|---|
| `springboot-script-annotation` | 注解与编辑器 schema 模型 | 业务代码基本只需要用到这里的注解 |
| `springboot-script-framework` | 值对象、schema 生成器、上下文、执行器、缓存 | 纯能力层，不含 JPA，不依赖自动装配 |
| `springboot-script-infra` | JPA 实体、JDBC 仓储、Hibernate 拦截器、属性转换器、元数据注册器 | 持久化与生命周期挂载，不参与装配 |
| `springboot-script-interface` | REST 接口（元数据、正文读写、校验、试运行） | 仅 Web 应用生效，可关闭 |
| `springboot-script-starter` | **全部自动装配**：`@AutoConfiguration`、`@ConfigurationProperties`、`AutoConfiguration.imports` | 业务引入这一个即可 |
| `examples` | 三个可运行示例（KEY / CONTENT / REF，各一个应用）+ 一套共享的 React 脚本维护台 | 不发布，兼作 API 契约测试 |

**装配只在 starter**：`infra` 与 `interface` 只提供能力（Bean 的**实现**），不提供
`@AutoConfiguration`、`@ConfigurationProperties` 和 `META-INF/spring/...imports`。
这样依赖方向永远是 `starter → infra/interface → framework → annotation` 单向，
「引入哪个模块就自动生效」这类隐式行为不会出现在能力模块里；
需要单独用 `infra`（不用 starter）时，显式 `@Import` 或自己声明 Bean 即可。
配套地，`ScriptMetadataRegistrar` 只接收 `ApplicationContext`、`boolean metadataStrict` 与
`ObjectProvider<EntityManagerFactory>`，不反向依赖 starter 里的 `ScriptProperties` ——
否则会形成 `starter → infra → starter` 的环。

**框架包也是「引入即生效」**：starter 在 `ScriptJpaAutoConfiguration` 里通过
`ScriptJpaPackageRegistrar`（`ImportBeanDefinitionRegistrar`）把 `com.codingapi.script.entity`
与 `com.codingapi.script.repository` 追加进 `AutoConfigurationPackages`。
JPA 扫描实体、Spring Data 扫描仓储用的「默认基包」因此变成「业务包 + 框架包」的并集，
业务方不需要写 `@EntityScan` / `@EnableJpaRepositories` 指定框架路径。

**接口层逐个声明 Bean，不扫包**：`ScriptWebAutoConfiguration` 里四个 `@Bean`
（三个控制器 + 异常处理）是这份装配清单，`@ConditionalOnMissingBean` 让业务方声明同名 Bean
即可替换。不用 `@ComponentScan` 的理由：整包接管会把接口层将来出现的非控制器组件
（拦截器、切面、内部协作类）一起拉进容器，装配边界从「四个 Bean」退化成「这个包里的所有东西」；
而且包扫描与 `@ConditionalOnMissingBean` 不能叠加，`legacy-api` 这类开关也只能挪进 interface 模块。
代价是新增控制器要回来加一行 —— 控制器数量稳定，接受。

## 三、快速开始

> 想先看到东西跑起来，直接跳 [`examples/`](examples/README.md)：
> `key-example`（KEY）/ `content-example`（CONTENT）/ `ref-example`（REF）各是一个完整应用，
> **端口都是 8090**，同一时刻只能起一个（要并行就 `-Dspring-boot.run.arguments=--server.port=8091`）。
> 打开 `http://localhost:8090/` 就是脚本维护台，可以在新旧接口之间切换着看同一批脚本。
> 界面是 React 19 + TypeScript + Vite（源码 `examples/script-console`），构建产物随 jar 一起发布，
> 也可以用 `npm run dev` 单独起前端开发。
> 代码编辑器直接用 [`@coding-script/script-engine`](https://github.com/codingapi/script-engine)：
> 语法高亮、属性面板、`request.test.name` 链式补全都吃后端的 `/schema`，界面只负责把
> `GroovyMetadata` 转成这个组件要的 `ScriptMetadata`（`examples/script-console/src/lib/metadata.ts`）。

### 1. 引入依赖

最新发布版本见顶部 Maven Central 徽章；开发快照使用 `1.0-SNAPSHOT`。

```xml
<dependency>
    <groupId>com.codingapi.script</groupId>
    <artifactId>springboot-script-starter</artifactId>
    <version>1.0-SNAPSHOT</version>
</dependency>
```

### 2. 建表

`ddl-auto` 交给 Hibernate 也可以（框架实体会自动进持久化单元，见上一节），
生产环境建议显式建表：

```sql
create table t_script_key (
    id          varchar(64)  not null primary key,
    meta_type   varchar(64),
    content     text         not null,
    update_time bigint,
    status      varchar(16)
);

```

`meta_type` 刻意可为空：字段没有声明 `@GroovyScript(type)` 时框架只存正文，不猜类型。
`status` 同样可空：`null` 与 `READY` 都表示正式脚本（老库加列不需要洗数据），只有 `DRAFT` 是草稿。
取值由枚举 `ScriptStatus` 定义，落库形态是枚举名（`ScriptStatus.READY.name()` / `ScriptStatus.DRAFT.name()`），
读取用 `ScriptStatus.of(value)` —— 它把 `null` 与空串归为 `READY`，遇到未知值直接抛异常而不是静默降级。
实体字段声明为 `@Enumerated(EnumType.STRING)`：Hibernate 对枚举默认按序号映射，枚举增删值会让历史行语义全错。
把建表交给 `ddl-auto` 时，Hibernate 按同一份枚举声明生成状态列；手工建表用上面的 `varchar(16)` 即可，
两者读写互通（落库值就是 `READY` / `DRAFT` 两个字符串）。

> 只有 `t_script_key` 一张表。脚本元数据**不落库** —— 它由 `ScriptMetadataProvider` 在代码里定义，
> 启动时收集进内存上下文，没有表结构需要维护。

### 3. 定义脚本元数据（ScriptMetadataProvider）

元数据描述「一个脚本类型怎么被调用」：方法名、返回类型、绑定对象、请求参数。
它由业务方**显式定义** —— 框架不再扫描声明类，也不再提供扫描期扩展点，
所有类型定义聚合在一处，哪些类型注册了、绑定了什么对象一眼能看全。

```java
@Component
public class OrderScriptMetadataProvider implements ScriptMetadataProvider {

    @Override
    public List<ScriptMetadata> provide() {
        return List.of(ScriptMetadata.builder("order")
                .method("execute")
                .returnType(String.class)
                .description("订单脚本")
                .binds(Map.of("order", Order.class))          // 脚本里可直接访问的变量
                .requests(Map.of("operator", String.class))   // 主函数参数，名称即形参名
                .build());
    }
}
```

启动时由 `ScriptMetadataRegistrar` 收集（`ApplicationRunner`），登记进 `ScriptMetadataContext`（**纯内存，不落库**）。
同一个 `type` 被两个 provider 定义会直接启动失败。

**为什么不落库**：元数据由代码显式定义，代码即唯一事实来源。落库换不来内存收益（元数据本身只持有 `Class` 引用，
类元信息已在 JVM 里），却会引入「删除不同步」—— 类型从 provider 里删掉后，库里的残留行会让 `getByType`
回源出过期元数据、让启动期引用校验被绕过。多一份副本就多一处漂移。

**schema 怎么来**：`binds` / `requests` / `returnType` 里的 `Class` 会被反射展开，字段与函数仍由注解标注：

| 注解 | 作用 |
|---|---|
| `@ScriptField` | 字段进入 schema，可指定 `name` 与 `description`；未标注的字段不暴露 |
| `@ScriptFunction` | 方法进入 schema，可指定名称与描述 |
| `@ScriptParameter` | 函数的形参名称与描述 |

展开规则：深度上限 3 层、环形引用按类型去重；JDK 类型（含 `Map` / `List` / `Set` 等容器）不展开内部结构 ——
容器只表达「形状确定、key 运行时定」，不假装知道 key 列表。

**schema 不常驻，按需现算**：schema 是元数据的派生物，只在编辑期被读取、运行时完全不用，
而它的来源（`Class`）本来就在 JVM 里。所以框架不保存 schema —— 每次请求
`GET /api/script/metadata/{type}/schema` 时由 `ScriptMetadataContext#schema(type)` 反射展开一次，
序列化完即可回收（实测热态约 14 µs/次）。常驻的只有 `ScriptMetadata` 本身。

运行期仍然可以改：

```java
// 执行层：改方法名、返回类型、绑定对象 —— schema 从元数据现算，会自动跟随
ScriptMetadataContext.getInstance().extend("order", metadata -> metadata.setMethod("executeV2"));

// schema 层：追加反射拿不到的信息（租户自定义字段、配置中心下发的类型）
// 以补丁形式登记，每次构建 schema 后重放
ScriptMetadataContext.getInstance().extendSchema("order", schema -> schema.addBind(field));
```

`extend` 改元数据后不需要再手动同步 schema —— schema 每次都从当前元数据现算，不会出现
「编辑器能选到字段、执行时没注入」的裂缝。`extendSchema` 只用于反射看不到的字段，补丁只存动作、不存 schema 本身。
两者都只在内存生效，应用重启后由 `ScriptMetadataProvider` 与业务代码重新注入。

### 4. 业务对象与实体

REF 模式（值对象）：业务始终持有正文，key 跟着正文一起回读。

```java
public class Order {
    private long id;
    private String name;

    @GroovyScript(type = "order", mode = ScriptMode.REF)
    private ScriptKeyRef script;      // 值对象，content 不可变；不写注解也会按类型推出 REF
}
```

```java
@Entity
@Table(name = "t_order")
public class OrderEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    private String name;

    @GroovyScript(type = "order", mode = ScriptMode.REF)
    @Convert(converter = ScriptKeyRefConverter.class)
    private ScriptKeyRef script;      // 列里仍然存 key
}
```

转换器只做 `字段值 ↔ key` 映射，不写库。写脚本由框架拦截器完成，业务仓储一行都不用改：

```java
@Repository
@RequiredArgsConstructor
public class OrderRepository {
    private final OrderEntityRepository entityRepository;

    public void save(Order order) {
        OrderEntity entity = OrderConvertor.convert(order);   // 直接搬运引用，不复制值对象
        entityRepository.save(entity);
        order.setId(entity.getId());
        order.setScript(entity.getScript());   // key 回填在实体持有的那个实例上，写回领域对象
    }
}
```

### 5. 读写与执行

```java
// 新建
Order order = new Order();
order.setScript(ScriptKeyRef.of("def execute(String operator) { return 'hi ' + operator }"));
orderRepository.save(order);                       // 保存后 key 已回填

// 修改（load → change → save，change 返回新实例）
Order loaded = orderRepository.getById(id);
loaded.setScript(loaded.getScript().change("def execute(String operator) { return 'hello ' + operator }"));
orderRepository.save(loaded);

// 执行
String result = scriptGateway.invoke("order", loaded.getScript(), null, "lorne");
```

## 四、三种脚本字段模式（KEY / CONTENT / REF）

### 规则

| 字段声明 | 模式 | 字段值 | 落库 | 删除业务对象 | 执行入口 |
|---|---|---|---|---|---|
| `String script` + `@GroovyScript` | `KEY` | 脚本 key | 原样存 key，不碰脚本表 | **不删除**（引用语义） | `invokeKey(...)` |
| `String script` + `mode = CONTENT` | `CONTENT` | 脚本正文 | 拦截器把 key 写回列，并写脚本行 | 级联删除脚本 | `invoke(metaType, content, ...)` |
| `ScriptKeyRef script` | `REF` | key + 正文 | 转换器落 key，拦截器写脚本行 | 级联删除脚本 | `invoke(metaType, ref, ...)` |

不加注解的 `String` 字段不会被识别为脚本，普通字符串不受影响。
三种模式在数据库层面完全同构（都是存 key 的 `varchar`），所以同一个聚合里可以混用，
也可以按表、按模块逐步迁移。

```java
public class LegacyOrder {

    @GroovyScript(type = "order")                        // KEY：存量写法，值就是 key
    private String script;

    @GroovyScript(type = "order", mode = ScriptMode.CONTENT)
    @Convert(converter = ScriptContentConverter.class)
    private String bodyScript;                           // CONTENT：值就是正文

    @GroovyScript(type = "order", mode = ScriptMode.REF)
    @Convert(converter = ScriptKeyRefConverter.class)
    private ScriptKeyRef refScript;                      // REF：值对象，正文 + key
}
```

### CONTENT 与 REF 的差别：key 谁持有

两者落库结果一致，区别只在**保存时能不能拿到历史 key**：

- `REF`：key 就在值对象里，保存时直接搬运，一次查询都不多；
- `CONTENT`：字段里只有正文，key 不在对象上。保存时先按主键回查这一行当前的列值
  （就是历史 key），拿到就覆盖同一个 key，拿不到才生成新 key。

所以「更新不换 key」在两种模式下都成立，代价不同：`REF` 是零查询，`CONTENT` 每次保存多一次
`select <脚本列> from <业务表> where <主键> = ?`。选哪个看约束：

| 你更在意 | 选 |
|---|---|
| 字段类型必须保持 `String`（存量 DTO、前端直接绑定、旧代码零改动） | `CONTENT` |
| 不想多一次查询，或者想完全掌控写入时机 | `REF` |
| 只持有 key，脚本可能被多个聚合共享 | `KEY` |

CONTENT 模式的实现细节见 [docs/design.md](docs/design.md)：
读方向靠 `ScriptContentConverter` 把 key 换成正文；写方向由拦截器改写 Hibernate 的 state 数组
（INSERT/UPDATE 用的就是这个数组），历史 key 通过映射元模型定位「表 + 主键列 + 脚本列」后 JDBC 回查。
读方向放不进拦截器：Hibernate 6 的 `Interceptor#onLoad` 没有调用点。

### 模式是逐字段的，且可以随时互换

| 方向 | 改动 | 是否需要改表 / 洗数据 |
|---|---|---|
| `KEY` → `REF` | 类型改 `ScriptKeyRef`，加 `@Convert(ScriptKeyRefConverter.class)` | **不需要**，列里本来就是 key |
| `KEY` → `CONTENT` | 加 `@Convert(ScriptContentConverter.class)` + `mode = CONTENT` | **不需要**，列里本来就是 key |
| `REF` → `KEY` | 去掉 `@Convert`，类型改 `String` | **不需要**，业务侧直接拿到 key |
| `CONTENT` → `REF` | 换转换器、换类型 | **不需要** |

这是三种模式最有价值的地方：迁移不是「数据迁移」，只是「字段声明迁移」。

### 模式与类型冲突一律 fail-fast

| 声明 | 结果 |
|---|---|
| `mode = KEY` / `mode = CONTENT` 打在 `ScriptKeyRef` 上 | 启动失败：要求 `String` |
| `mode = REF` 打在 `String` 上 | 启动失败：`REF` 要求 `ScriptKeyRef` |
| `@GroovyScript` 打在 `Integer` 等类型上 | 启动失败：字段类型不支持 |
| `@GroovyScript` 打在 `String` 上 | 合法，`mode` 默认值为 `KEY` |

`String` 上 `KEY` 与 `CONTENT` 类型完全一样，**没有「自动推断」这回事**，所以用 `CONTENT` 必须显式写
`mode = ScriptMode.CONTENT`；不写就是默认的 `KEY`，与存量语义一致。
反过来，在 `ScriptKeyRef` 字段上想声明 `type` 又省略 `mode` 是不行的（默认 `KEY` 与类型冲突，启动即失败）——
要么写 `mode = ScriptMode.REF`，要么干脆不写注解（类型本身就能推出 `REF`）。

校验发生在应用启动阶段（`ScriptMetadataRegistrar` 遍历 JPA 元模型），不等到运行时第一次保存。

### 执行：按模式挑入口

```java
// REF
scriptGateway.invoke("order", order.getRefScript(), binds, args);

// CONTENT：字段里就是正文
scriptGateway.invoke("order", order.getBodyScript(), binds, args);

// KEY：正文由框架按 key 取回（走缓存）
scriptGateway.invokeKey("order", order.getScript(), binds, args);
```

`String` 字段无法从值本身区分 `CONTENT` 与 `KEY`，`invokeField` 一律按 `KEY` 处理 ——
CONTENT 字段请显式调用「按正文执行」的那个重载。`invokeKey` 对「key 为空」返回 `null`（没配脚本），
对「key 非空但库里没有」抛异常（脚本丢了），两种情况语义不同，不混在一起。

## 五、生命周期

### 挂载点

| 触发 | 行为 |
|---|---|
| `insert` | REF 写脚本行并回填 key；CONTENT 生成 key、写脚本行并把 key 写回列；KEY 把引用到的草稿晋升为正式脚本，并按需校验 |
| `update` | 同 insert，CONTENT 先按主键回查历史 key（有就覆盖，没有才新建） |
| `delete` | REF / CONTENT 级联删除脚本；KEY 字段不删 |
| `select` | REF / CONTENT 通过 `AttributeConverter` 把列里的 key 读成正文（走 LRU 缓存） |

挂载方式是 Hibernate `Interceptor`（`hibernate.session_factory.interceptor`），
不是 JPA 实体监听器，也不是 `AttributeConverter` 里写库 —— 后两者在 flush 期间追加的写动作
会被 `ActionQueue` 丢弃，脚本行写不进去。约束与 SQL 轨迹见 [docs/design.md](docs/design.md)。

关闭自动行为：`codingapi.script.entity-interceptor=false`，
然后改用 `ScriptRepositorySupport`（JPA 之外的场景）或直接调 `ScriptKeyRefContext`。

### 写入策略：每次都写

只要实体有任何脏字段，脚本行就会被整行覆盖一次，不做脏检查。

脏检查依赖调用方在正确时机触发（转换器/监听器/仓储），一旦漏掉就是**静默丢数据**；
相比之下多一次 `update` 的代价可以忽略。这是刻意的取舍。

### 草稿：业务对象还没落库，脚本先有地方暂存

「新建业务对象时脚本就要初始化，但用户可能最终点取消」这个时序，KEY 模式自己解决不了：
`String` 字段只能放 key，正文字面上没有地方待。草稿机制补的就是这一段。

**草稿是状态，不是另一种 key**：创建草稿时就生成最终 key，编辑正文、晋升都不换 key，
所以业务对象里存下的 key 永远不会失效。

```java
// ① 业务对象还在内存里（甚至是前端表单），脚本先以草稿落库并拿到 key
ScriptKeyRef draft = ScriptKeyRefContext.getInstance()
        .saveDraft("order", ScriptKeyRef.of("def execute(n) { 'hi ' + n }"));

// ② 把 key 挂在还没保存的业务对象上
order.setScript(draft.key());

// ③ 业务对象一旦落库，框架在同一次 flush 里把草稿晋升为正式脚本（只改状态）
orderRepository.save(order);
```

业务对象最终没保存怎么办：草稿会按存活时长自动清理（默认 24 小时，每 10 分钟扫一次），
库里不会留下无主脚本。**正式脚本永远不在清理范围内**。

| 场景 | 怎么走 |
|---|---|
| 脚本随业务对象一起写、一起删 | 用 CONTENT / REF，事务天然保证「要么都有、要么都没有」，不需要草稿 |
| 脚本先暂存、业务对象可能不保存 | 用 `saveDraft`，业务对象落库时自动晋升 |
| 编辑器多步保存（草稿态可见、发布才生效） | 用 `saveDraft` + `POST /api/script/{key}/publish` |

草稿与正式脚本共用同一张表、同一套列，只有 `status` 列不同（历史行 `status` 为 `null`，等同正式），
所以升级不需要洗数据。

### 文档型聚合：REF 批量存储

`@Lob` JSON 一列装整个聚合（流程定义、策略集）时，脚本字段不在实体列上，
Hibernate 拦截器没有挂载点。这类对象用 `GroovyScriptBatchStore` 显式处理：

```java
Workflow saved = GroovyScriptBatchStore.on(workflow).save();        // upsert，回填 key
Workflow replaced = GroovyScriptBatchStore.on(workflow).replace();  // 严格覆盖，key 必须已存在
int deleted = GroovyScriptBatchStore.on(workflow).delete();         // 删除当前图引用的脚本
Workflow synced = GroovyScriptBatchStore.on(workflow).sync(old);    // 保存当前图 + 删除旧图独有 key

Collection<Workflow> savedAll = GroovyScriptBatchStore.saveAll(workflows); // 批量图，等价逐个 save
int removed = GroovyScriptBatchStore.deleteByKeys(keys);                   // 按 key 显式批量删除
```

约束与语义：

- **只接受 REF**：对象图里的脚本字段必须是 `ScriptKeyRef`；出现 KEY / CONTENT 字段
  （即使当前为 null）在写库前 fail-fast，避免把正文当 key；
- `save` 是 upsert，新脚本生成 key；`replace` 不生成 key、不做 upsert，
  任一 key 缺行整批失败，且保留原状态（草稿仍是草稿）；
- `sync(previous)` = `save(current)` + `delete(previousKeys - currentKeys)`，用于节点增删后的整组对齐；
- 所有操作批量执行、使用调用方事务；批量写失败整体回滚；
- 与 JPA 拦截器分工：实体继续走拦截器，文档对象走本入口，同一对象不要同时走两套。

### 缓存

- 正文按 key 做 LRU（默认 1000 条，`codingapi.script.cache-size` 可调）；
- 写入/删除后**失效**而不是**写缓存** —— 写操作在事务提交前，回滚会让缓存留下库里不存在的正文；
- 多实例部署接 `ScriptCacheSynchronizer`：本实例写后广播 key，其它实例收到后 `invalidate(key)`。
  不做正文广播（正文可能很大），漏一条消息最多多读一次库，不会读到错误内容；
- 裸 SQL 改脚本表不会触发失效，这是缓存语义而不是缺陷。

## 六、REST 接口

### 响应规范（新旧接口一致）

所有接口都用 `com.codingapi.springboot.framework.dto.response` 的信封，**不新造响应结构**，
也不把每个接口都硬套成同一种：

| 形态 | 用于 | JSON |
|---|---|---|
| `Response` | 没有返回体的操作（编译校验、保存） | `{"success":true,"errCode":null,"errMessage":null}` |
| `SingleResponse<T>` | 返回单个对象（脚本正文、元数据、执行结果） | `{"success":true,...,"data":{...}}` |
| `MultiResponse<T>` | 列表 / 分页（元数据类型列表） | `{"success":true,...,"data":{"total":1,"list":[...]}}` |
| `MapResponse` | 返回一组平铺字段（框架内部暂未使用，留给使用方扩展） | `{"success":true,...,"data":{"k":"v"}}` |

选型规则就一句话：**有单值用 `SingleResponse`，有列表用 `MultiResponse`，什么都没有就用 `Response`**。
`Response` 的 `data` 不是可有可无的装饰，硬塞一个空对象会让前端多一层判空。

三条硬约束：

1. **失败也是 HTTP 200**：错误信息在 `success=false` + `errCode` + `errMessage` 里，
   不使用 4xx/5xx —— 旧框架就是这么返回的，旧前端靠 `success` 判断，改成 4xx 会被当成网络错误；
2. **错误码稳定**：`errCode` 供前端分支判断，`errMessage` 给人看，两者不混用；
3. **异常处理器只作用于脚本自己的控制器**（`@RestControllerAdvice(assignableTypes = ...)`），
   不用全局 advice 吞掉使用方业务接口的异常。

错误码（`ScriptErrorCodes`，新旧接口共用）：

| errCode | 场景 |
|---|---|
| `script.null` | 脚本不存在（旧框架原码，不要改名） |
| `script.key.null` | key 为空 |
| `script.compile.error` | 语法错误 |
| `script.metadata.null` | 元数据缺失（字段没声明 `type`，或该 type 没有被 `ScriptMetadataProvider` 定义） |
| `script.execute.error` | 执行失败（正文为空、方法不存在、参数类型不符） |
| `script.request.error` | 请求体解析失败、缺必填参数 |

### 新接口（`/api/script`）

| 方法 | 路径 | 说明 | 响应 |
|---|---|---|---|
| GET | `/api/script/metadata` | 全部脚本类型（列表页） | `MultiResponse<ScriptMetadataVO>` |
| GET | `/api/script/metadata/{type}` | 单个类型的元数据 | `SingleResponse<ScriptMetadataVO>` |
| GET | `/api/script/metadata/{type}/schema` | 编辑器 schema（绑定字段、可调函数、参数说明） | `SingleResponse<GroovyMetadata>` |
| GET | `/api/script/{key}` | 读脚本正文 | `SingleResponse<ScriptVO>` |
| POST | `/api/script` | 保存：不带 `key` 新建（框架生成），带 `key` 覆盖正文 | `SingleResponse<ScriptVO>` |
| POST | `/api/script/draft` | 保存草稿：同上，但落库状态为 `DRAFT` | `SingleResponse<ScriptVO>` |
| POST | `/api/script/{key}/publish` | 立即发布草稿（业务对象保存时会自动晋升，这个接口用于先发布后建对象） | `SingleResponse<ScriptPublishVO>` |
| POST | `/api/script/compile` | 语法校验（不落库） | `Response` |
| POST | `/api/script/execute` | 试运行（`binds` 按元数据声明的类型反序列化） | `SingleResponse<Object>` |

请求体字段额外接受旧名 `script`（`@JsonAlias`），迁移期前端可以先改地址、后改字段名。

### 旧接口兼容（`/api/groovy-script`，默认开启）

旧客户端的 URL、请求字段、响应结构全部保持原样 —— 连响应类型都是同几个类，
所以新旧接口的错误处理逻辑在前端可以共用：

| 旧接口 | 请求 | 返回 | 实现 |
|---|---|---|---|
| `POST /api/groovy-script/compile` | `{script, cache}` | `Response` | `ScriptExecutor#compile(script, cache)` |
| `GET /api/groovy-script/getScript?key=` | query `key` | `SingleResponse<String>` | `ScriptKeyRefContext#load` |
| `GET /api/groovy-script/getMetadata?key=` | query `key` | `SingleResponse<GroovyMetadata>` | 由 key 反查 `meta_type` → 该 type 的元数据 |
| `POST /api/groovy-script/save` | `{key, script}` | `Response` | 只改已存在脚本的正文，保存前编译校验 |

三条兼容约定：

1. **响应信封不变**：`{success, errCode, errMessage, data}`，错误也是 **HTTP 200**；
2. **字段名不变**：正文叫 `script`，`key` 是 query 参数；
3. **`/save` 不创建脚本**：key 为空返回 `script.key.null`，key 不存在返回 `script.null`（与旧行为一致）。

迁移时才需要知道的三处差异：

- 元数据不再挂在脚本对象上：`getMetadata` 需要该脚本行有 `meta_type`（字段声明了 `@GroovyScript(type)`），
  否则返回 `script.metadata.null` 并提示补 `type`；
- `/save` 保留「保存即编译校验」，新接口把校验拆到 `/api/script/compile`；
- 草稿状态对旧接口透明：旧 `/save` 不会把草稿发布出去（状态保持不变）。

关闭兼容层：`codingapi.script.web.legacy-api=false`。

关闭接口层：`codingapi.script.web.enable=false`。接口层只在 Web 应用且执行器就绪时装配。

## 七、配置项

| 配置 | 默认 | 说明 |
|---|---|---|
| `codingapi.script.entity-interceptor` | `true` | 是否注册 Hibernate 拦截器自动处理脚本 |
| `codingapi.script.cache-size` | `1000` | 正文 LRU 上限，`<=0` 用默认值 |
| `codingapi.script.key-strict` | `false` | KEY 模式引用的 key 不存在时，保存业务对象直接失败 |
| `codingapi.script.draft.ttl` | `24h` | 草稿存活时长，超时未被人引用则删除；`0`/负数表示不清理 |
| `codingapi.script.draft.clean-interval` | `10m` | 草稿清理任务间隔 |
| `codingapi.script.draft.clean-enabled` | `true` | 是否启用草稿自动清理 |
| `codingapi.script.metadata-registrar` | `true` | 启动时收集 provider 并注册元数据 |
| `codingapi.script.metadata-strict` | `false` | 字段引用了未注册的 `type` 时启动失败（默认只告警） |
| `codingapi.script.web.enable` | `true` | 是否装配 REST 接口层 |
| `codingapi.script.web.legacy-api` | `true` | 是否装配旧接口兼容层 `/api/groovy-script/*` |

## 八、从 `springboot-starter-script` 迁移

| 步骤 | 动作 |
|---|---|
| 1 | 替换依赖坐标（`com.codingapi.springboot:springboot-starter-script` → `com.codingapi.script:springboot-script-starter`） |
| 2 | 包名 `com.codingapi.springboot.script` → `com.codingapi.script` |
| 3 | **接口层不用改**：`/api/groovy-script/*` 由兼容层继续提供，前端零改动 |
| 4 | 旧的 `@GroovyScript String` 字段**先保持不动**（KEY 模式，行为一致），只补 `type` 属性 |
| 5 | 把旧 `GroovyScript` 里携带的 method/returnType 搬到 `ScriptMetadataProvider` |
| 6 | 需要的字段逐个改成 `ScriptKeyRef`（REF）或加 `mode = CONTENT`，都不需要改表 |
| 7 | 执行入口从 `new GroovyScript(key).run(...)` 换成 `scriptGateway.invokeKey/invokeField(...)` |
| 8 | 前端择机从 `/api/groovy-script/*` 迁到 `/api/script/*`，改完再关 `legacy-api` |

KEY 模式下旧数据完全不用动：列里是 key，字段是 `String`，框架只当引用。

第 8 步前端要改的只有两件事：**URL**，和**从 `data` 里取值**（新接口同样是
`{success, errCode, errMessage, data}` 信封，`success` 判断逻辑可直接复用）。
请求体字段名可以先不改 —— 新接口的 `save` / `compile` 用 `@JsonAlias("script")` 兼容旧名。

旧项目的 `GroovyMetadataGenerateStrategy` / `GroovyTypeFixStrategy` / `ScriptTypeMapping` 已移除：
框架不再扫描声明类，也就没有「扫描过程」可供扩展。这三种能力统一收敛到 `ScriptMetadataProvider` ——
直接在 `provide()` 里按 type 给出完整的 `ScriptMetadata`，schema 由框架反射展开。

### 8.1 只升级、继续用 KEY（最小改动路径）

如果这次只换框架、业务字段仍然是 `String` 存 key，那么**字段类型不用改、表结构不用改、数据不用洗**，
必做的只有三件事：**补 `type`、把元数据搬到 provider、换执行与写入入口**（对应下面步骤 2～5）。
下面连同准备步骤按顺序列，每项都给了前后对照。

#### 第 1 件：换坐标与包名

```xml
<!-- 旧 -->
<dependency>
    <groupId>com.codingapi.springboot</groupId>
    <artifactId>springboot-starter-script</artifactId>
</dependency>
<!-- 新 -->
<dependency>
    <groupId>com.codingapi.script</groupId>
    <artifactId>springboot-script-starter</artifactId>
</dependency>
```

包名只换一层：`com.codingapi.springboot.script.*` → `com.codingapi.script.*`。
旧框架的 `@GroovyScript` 是**无属性**注解，新注解的属性都有默认值，
所以**旧代码不补 `type` 也能编译通过** —— 这是这次迁移最容易漏的地方，见第 2 件。

#### 第 2 件：字段上补 `type`（唯一必填）

```java
// 旧
@GroovyScript
private String script;

// 新：字段类型、列、数据都不动，只补一个属性
@GroovyScript(type = "order")
private String script;
```

`String` 字段不写 `mode` 时默认就是 `KEY`（注解默认值，不存在自动推断模式），
与旧框架语义完全一致，所以存量代码连 `mode` 都不必加。

**漏写 `type` 的后果是静默的**：写库正常（KEY 只当引用）、启动既不报错也不告警
（启动校验会直接跳过空 `type` 的字段，`metadata-strict` 也拦不住），
但执行时 `invokeKey` 抛「脚本元数据未注册, type:null」，旧接口 `getMetadata` 返回 `script.metadata.null`。
自检办法：`grep -rn "@GroovyScript$" --include=*.java` 找出所有没带属性的字段。

#### 第 3 件：元数据从库里搬到代码里

这是**唯一有工作量的地方**。旧框架把 method/returnType/binds/requests 存在 `GroovyScript` 行里，
新框架按 `type` 从 `ScriptMetadataProvider` 生成，只存在内存里，不落库。

```java
// 旧：元数据跟着脚本行走
new GroovyScript(key).script(content)
        .method("execute").returnType(String.class)
        .binds(Map.of("order", Order.class))
        .requests(Map.of("operator", String.class))
        .save();

// 新：元数据写在 provider 里，一个 type 一份，与脚本实例无关
ScriptMetadata.builder("order")
        .method("execute")
        .returnType(String.class)
        .description("订单脚本")
        .binds(Map.of("order", Order.class))            // 执行环境，Groovy 里按名字直接访问
        .requests(Map.of("operator", String.class))     // 主函数参数，名称即形参名
        .build();
```

搬迁时的三个对应关系：

| 旧 `GroovyScript` 字段 | 新位置 |
|---|---|
| `method` / `returnType` / `description` | `ScriptMetadata.builder(...)` 的同名方法 |
| `binds`（`Map<String, Class>`） | `.binds(Map.of(名称, 类型))`，名称即脚本里的变量名 |
| `requests`（`Map<String, Class>`） | `.requests(Map.of(名称, 类型))`，名称即主函数形参名 |
| `typeOne` / `typeTwo` | 新模型没有分类维度，需要分类筛选就自己加列或另建扩展表 |
| `tag` / `remark` | `ScriptMetadata.builder(...)` 的同名方法，只在内存里，不落库 |

元数据也可以从旧表读：`provide()` 里查库再拼 `ScriptMetadata`，
适合「元数据必须由运营配置、不能发版」的场景。代价是失去编译期校验，type 拼错只在运行期暴露。

#### 第 4 件：换执行入口

```java
// 旧：先取出脚本对象，再 run；方法名/返回类型来自这一行数据
GroovyScript script = GroovyScriptRepositoryContext.getInstance().get(key);
String result = script.run(binds);

// 新：metaType + key，正文与元数据都由框架取
String result = scriptGateway.invokeKey("order", key, binds, "lorne");

// 字段就在手边时用这个，以后字段换成 ScriptKeyRef 也不用改调用点
String result = scriptGateway.invokeField("order", order.getScript(), binds, "lorne");
```

`key` 为空时 `invokeKey` 返回 `null`（= 没配脚本）；key 非空但库里没有则抛异常
（= 脚本丢了），不会静默返回空 —— 这两条语义与旧框架 `get(key)` 返回 null 后 NPE 相比更容易定位。

事务模式：`ScriptGateway` 只暴露默认模式，需要显式指定时注入 `ScriptExecutor`
（`invoke(metadata, content, TransactionMode, binds, args)`），旧的 `run(TransactionMode)` 一一对应。

#### 第 5 件：脚本写入从 `save()` 换成上下文

```java
// 旧
new GroovyScript(key).script(content).save();

// 新：仍是 upsert（有则覆盖、无则新增），只是不再携带元数据
ScriptKeyRefContext.getInstance().save("order", ScriptKeyRef.of(key, content));

// 旧的 temp() → 草稿；key 一开始就是最终 key，晋升只改状态
ScriptKeyRefContext.getInstance().saveDraft("order", ScriptKeyRef.of(key, content));
```

旧接口 `/api/groovy-script/save` 已经桥接到 `updateContent`（只改已存在的脚本，不新建），
前端和运营脚本不用改。

#### 数据：两条路，按「能不能动老表」选

**路线 A（推荐）：搬到 `t_script_key`**

```sql
-- 手工建表时补这一列；用 ddl-auto 的话 Hibernate 会自动加
alter table t_script_key add column status varchar(16);

insert into t_script_key (id, content, meta_type, update_time, status)
select key, script, null, update_time, 'READY'
  from t_groovy_script;          -- 表名按你项目里的 GroovyScriptRepository 实现替换
```

`meta_type` 先留空不影响执行（执行要的是字段上的 `type`），但旧接口 `getMetadata`
和编辑器列表依赖它，按业务归属回填：

```sql
update t_script_key s
   set meta_type = 'order'
 where s.id in (select script_key from t_order where script_key is not null);
```

旧表里的 method/returnType/binds/requests 迁完即可丢弃 —— 它们已经变成代码里的 `ScriptMetadata`。
建议保留旧表只读一个版本周期，别急着 drop。

**路线 B（不动老表）：自己实现 `ScriptKeyRefRepository`**

```java
@Bean
public ScriptKeyRefRepository scriptKeyRefRepository(JdbcOperations jdbcOperations) {
    return new LegacyGroovyScriptRepository(jdbcOperations);   // 直接读写 t_groovy_script
}
```

自动装配里 `scriptKeyRefRepository` 这个 `@Bean` 方法带 `@ConditionalOnMissingBean`，
你的同名 Bean 会替换默认实现；也可以在启动时 `ScriptKeyRefContext.getInstance().register(repo)` 手工注入。

代价是八个抽象方法都要实现：`save` / `saveDraft` / `markReady` / `updateContent` /
`deleteDraftsBefore` / `getMetaType` / `getByKey` / `delete`；`saveAll` / `updateContentAll` /
`findExistingKeys` / `deleteAll` 有逐条委托的默认实现，不强制覆盖。草稿机制等于自己补一遍。
**只有「老表绝对不能动」时才选 B**；只要允许加一张表，A 的长期成本更低。

#### 语义对照（KEY 路径下行为一致的部分）

| 旧 | 新 | 是否一致 |
|---|---|---|
| `@GroovyScript String` 存 key | 同（`KEY` 模式） | 一致，列与数据都不动 |
| `.save()` upsert | `ScriptKeyRefContext.save` | 一致 |
| `.remove()` | `ScriptKeyRefContext.delete` | 一致 |
| 删除业务对象不删脚本 | 同（KEY 是引用，不做级联） | 一致 |
| `.temp()` 临时脚本 | `saveDraft` + TTL 清理 | 语义接近，key 规则不同（草稿即最终 key） |
| `.compile()` 预编译 | `ScriptExecutor.compile(content)` | 一致，缓存按正文 SHA256 |
| `run(TransactionMode)` | `ScriptExecutor.invoke(..., mode, ...)` | 一致，但 `ScriptGateway` 未暴露 |
| 元数据存在脚本行 | `ScriptMetadataProvider`（纯内存，不落库） | **不一致，必须搬** |

#### 上线前自检

1. `grep -rn "@GroovyScript$"` 确认没有漏 `type` 的字段；
2. 打开 `codingapi.script.key-strict=true` 跑一遍主流程，能提前发现「字段里的 key 在库里不存在」
   （默认关闭是为了兼容「先落业务行、后补脚本」的存量用法，迁移完成后建议打开）；
3. 打开编辑器调一次 `/api/groovy-script/getMetadata?key=...`，确认 `meta_type` 已回填。

## 九、已知边界

1. **批量删除不触发拦截器**：`deleteAllInBatch`、`@Modifying` JPQL 批量删除不会走
   `Interceptor#onDelete`，CONTENT / REF 脚本会残留。需要补巡检：

   ```sql
   -- 列名换成你自己的 CONTENT 字段列（示例里叫 script / body_script）
   select o.id, o.script from t_order o
   left join t_script_key k on k.id = o.script
   where o.script is not null and k.id is null;
   ```

2. **共享 key 只适合 KEY 模式**：同一个 key 被多个聚合引用时，CONTENT / REF 的级联删除会把别人的脚本删掉。
   CONTENT / REF 语义都是「脚本从属于聚合」，共享场景请用 KEY 模式。

3. **KEY 模式下字段里塞正文**：非 strict 时会当 key 原样存下（与旧框架一致），之后执行会「脚本不存在」。
   要么先保存脚本拿 key，要么直接改成 CONTENT / REF 模式。

4. **拦截器是全局单例**：应用自己配了 `hibernate.session_factory.interceptor` 时会被替换并打 WARN，
   需要共存请写委托组合器。

5. **草稿清理只看状态与时间**：判定条件是「`status='DRAFT'` 且 `update_time` 早于截止时刻」。
   草稿一旦被业务对象引用就永久是正式脚本（KEY 不级联删除），业务对象之后被删也不会退回草稿态；
   需要回收这类脚本只能靠业务侧自己的巡检。

6. **模块分层**：`springboot-script-annotation` 只有注解与 schema 模型，唯一依赖是 `lombok:provided`，
   零运行时依赖；`springboot-script-framework` 是不含 JPA 的纯能力层（值对象、schema 生成、上下文、执行器、缓存）；
   `ScriptKeyRefConverter` / `ScriptContentConverter`、实体、JDBC 仓储、Hibernate 拦截器与元数据注册器
   都在 `springboot-script-infra`，`jakarta.persistence` 只出现在这一层。
   装配全部集中在 `springboot-script-starter`，`infra` / `interface` 只提供实现；
   单独引这两个模块不会自动装配，需要自己 `@Import(ScriptAutoConfiguration.class)` 或声明 Bean。

7. **错误一律 HTTP 200**：这是为了兼容旧前端（它只读 `success`），代价是
   `curl`、网关重试、APM 的错误率统计这些按状态码判断的地方看不到脚本接口的失败。
   如果新项目希望走标准状态码，可以在自己的 `@ControllerAdvice` 里读 `Response.success`
   重新映射，框架不强制。

8. **显式 `@EntityScan` 会盖掉默认扫描包**：框架靠 `AutoConfigurationPackages` 蹭默认基包，
   而 Spring Boot 的规则是「`EntityScanPackages` 非空时不再看 `AutoConfigurationPackages`」。
   业务应用一旦自己写了 `@EntityScan`，就要把 `com.codingapi.script.entity` 一起列上，
   否则表不会被建、实体也不进元模型（启动时会在 `ScriptMetadataRegistrar` 上暴露成「表不存在」）。
   没写 `@EntityScan` 的应用不受影响。

9. **CONTENT 只能走实体拦截器**：`ScriptRepositorySupport`（非 JPA 路径）拿不到「这一行的旧列值」，
   CONTENT 字段会被跳过（只打 debug 日志），脚本行与列里的 key 都不会被维护。
   用 CONTENT 就必须保持拦截器开启；KEY / REF 在该路径下正常工作。

## 十、测试与 CI

```bash
mvn clean test                 # 本地：只跑测试
mvn -P travis verify           # CI 口径：测试 + 覆盖率门槛（jacoco:check 绑在 verify）
```

`.github/workflows/ci.yml` 两个 job：`Frontend (React)` 校验 `dist` 与源码同步；
`Build & Test` 依次做编译 → `verify`（测试 + 覆盖率门槛）→ 上传覆盖率与测试报告 → Codecov。
覆盖率有两道闸门，各管一段：

| 闸门 | 位置 | 管什么 |
|---|---|---|
| `jacoco:check` | 各模块 `verify` 阶段 | 模块自己的下限（父 pom 的 `jacoco.line.minimum` / `jacoco.branch.minimum`，模块可覆盖）：framework 行 50% / 分支 40%，interface 75% / 50%，starter 95% / 85%，infra 用父 pom 默认的 45% / 35% |
| Codecov status | PR 检查项 | 聚合口径：整体 ≥ 70%（±1%）、本次新增代码 ≥ 70%（±5%），见 `codecov.yml` |

聚合报告由 starter 的 `jacoco:report-aggregate` 产出（`target/site/jacoco-aggregate/jacoco.xml`）：
它是唯一依赖全部模块、且集成测试都在其中跑的模块，所以只有在这里能统计出
「infra 的 JDBC 仓储 / 拦截器被 starter 的用例覆盖了多少」—— 各模块自己的报告只看得到本模块的测试。

当前实测（`mvn -P travis clean verify`）：

| 口径 | 行 | 分支 |
|---|---|---|
| jacoco 聚合（`jacoco-aggregate`） | 84.5% | 69.7% |
| 各模块自身测试（framework / infra / interface / starter） | 57.8% / 71.1% / 83.3% / 100% | 49.6% / 56.1% / 58.3% / 100% |
| Codecov `codecov/project` | 以 CI 读数为准（门槛 70%） | — |

jacoco 与 Codecov 数字不同是口径差异：Codecov 把「部分覆盖（partial）」的行算作未覆盖，
jacoco 只要有任一指令执行就算覆盖。门槛按 Codecov 的口径设，否则会天天红。

用例分布（共 203 例）：framework 64 / infra 48 / interface 16 / starter 63 / examples 12。

覆盖范围：

- framework（64 例）：`ScriptStatus` 枚举语义（落库值 / `of()` 归一 / 未知值抛错）、
  三模字段识别（KEY / CONTENT / REF 混用）与模式冲突 fail-fast、对象图扫描（父类 / 子对象 / 集合 / 环形 /
  浅扫描 / 空值字段 / 按声明取字段）、正文缓存命中与写入删除后的失效、跨实例失效广播失败不影响写入、
  元数据上下文的注册 / 查询 / 清空 / 运行期 `extend`、
  `ScriptMetadataContext#schema` 的按需构建（每次现算、补丁重放、改元数据后 schema 自动跟随）、
  `GroovyMetadataScanner.scan(ScriptMetadata)` 的注解字段展开
  （只收标注字段 / 嵌套展开 / 容器只给形状 / 环形去重 / JDK 类型不展开）、
  `GroovyScriptBatchStore` 的 save / replace / delete / sync（批内去重、同 key 不同正文失败、
  非 REF 字段含空值 fail-fast、replace 存在性校验、sync 保留共用 key）；
- infra（48 例）：JDBC 仓储的 upsert / 草稿 / 晋升 / 过期清理 / 并发插入回退 / 空正文兜底 /
  批量 saveAll / updateContentAll / findExistingKeys / deleteAll、
  拦截器的两套重载（`Object` 与 `Serializable` 签名）、CONTENT 模式的插入写 key / 更新复用历史 key /
  历史 key 失效按原 key 重建 / 清空正文解绑 / 删除级联 / 未注册读取口时 fail-fast、删除失败传播、
  `ScriptContentConverter` 的读方向换值与缺失降级、
  元数据注册器（provider 收集 / 空返回 / 空 type / type 重复 / 重复执行幂等 / 字段引用校验）、
  `ScriptRepositorySupport` 的写入与删除；
- starter（63 例）：引入 starter 后的端到端行为 —— CONTENT 新建 / 重载回正文 / 更新复用历史 key / 清空正文解绑 /
  脚本行被删后按原 key 重建 / 删除级联、REF 新建与删除、KEY 不建脚本/不级联/按 key 执行/严格校验、三模混用、
  草稿创建/编辑/引用晋升/过期清理、`ScriptRepositorySupport` 处理嵌套与环、
  `GroovyScriptBatchStore` 的批量保存 / 严格覆盖 / 删除 / sync / 按 key 删除 / 非 REF fail-fast、
  执行（声明方法 / 网关入口 / binds 注入 / 未声明方法退化为 run / 元数据缺失与空正文 fail-fast / 编译校验）、
  元数据注册（多类型 / 重复注册幂等 / 未声明 type 取不到）、
  `AutoConfigurationPackages` 注册（框架实体包与仓储包被追加、业务包不被覆盖）、
  拦截器装配（无拦截器时注册、已有拦截器时替换并告警）、
  启动注册的三种降级（无 JPA / 无 SessionFactory / 非 Hibernate 实现都不影响启动）、
  Web 装配（四个接口 Bean 是否就位、`legacy-api` / `web.enable` 两个开关、
  无 `ScriptExecutor` 时不装配、业务方声明同名 Bean 时以业务方的为准）；
- interface（16 例）：接口层读写、草稿与发布、旧接口兼容层（信封结构 / 失败码 / 字段别名 / 新旧信封一致性）、
  响应信封选型（`Response` / `SingleResponse` / `MultiResponse`）、异常映射；
- examples（12 例）：同时是**示例的验收**与**API 的契约测试**（key 3 例 / content 5 例 / ref 4 例）——
  断言的是「照抄这个工程的写法能不能跑通」，所以框架改了签名它们会先红。
  示例通过 `jacoco.skip=true` 排除在覆盖率口径外（演示代码不该参与框架的分母）。

`annotation` 模块没有测试代码，jacoco 因缺少 exec 数据自动跳过 `check`；`infra` 有自己的模块内测试，
按父 pom 默认门槛参与 `check`。

前端另有一个 job（`Frontend (React)`）：`npm ci` → `tsc --noEmit` → `vite build`，
然后比对构建产物与仓库里的 `dist` 是否一致。改了 `.tsx` 却忘提交产物时，
示例打进 jar 的仍是旧界面 —— 这种问题本地几乎发现不了，交给 CI 守。

## 十一、设计说明

当前架构、数据模型、运行链路与边界见 [docs/design.md](docs/design.md)。
