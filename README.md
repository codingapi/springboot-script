# springboot-script

[![CI](https://github.com/codingapi/springboot-script/actions/workflows/ci.yml/badge.svg)](https://github.com/codingapi/springboot-script/actions/workflows/ci.yml)
[![codecov](https://codecov.io/gh/codingapi/springboot-script/branch/main/graph/badge.svg)](https://codecov.io/gh/codingapi/springboot-script)

面向企业应用的 Groovy 脚本能力：脚本正文、类型元数据、业务字段三者解耦，
支持「字段值是正文」与「字段值是 key」两种形态逐字段共存，存量代码可以零改动接入。

对应议题：[codingapi/springboot-script#1](https://github.com/codingapi/springboot-script/issues/1)，
设计来源：[codingapi/springboot-framework#236](https://github.com/codingapi/springboot-framework/issues/236)。

## 一、和旧框架的关系

`springboot-framework@17.3.x` 的 `springboot-starter-script` 把 metadata、key、正文都塞进
`GroovyScript` 一个对象，由此带来三个绕不开的问题：

1. 定义 `GroovyScript` 时必须先给一段初始脚本 —— 只是为了「有个地方放类型约束」；
2. 业务表只能存 key，于是业务对象创建前必须先造脚本，脚本造了业务对象没建就变成垃圾数据；
3. `GroovyScript` 是大对象，改正文却连带重写元数据。

本工程是**重写**，不是兼容升级（坐标、包名、注解、执行入口都变了）。核心变化：

| 旧 | 新 |
|---|---|
| `GroovyScript` 一个对象承担三件事 | `ScriptMetadata`（类型约束，按 `type` 索引）+ `ScriptKeyRef`（正文，按 `key` 索引） |
| 必须有脚本才有元数据 | `@ScriptType` 声明类独立产生元数据，一个脚本都没建也能拿到类型约束 |
| 字段只能是 `String`（存 key） | `String`（KEY）与 `ScriptKeyRef`（CONTENT）逐字段可选 |
| 编辑器自造临时 key，`GroovyScript#temp()` | 新建由框架生成 key，无临时态 |
| `strategy` 包三种动态扩展，入参是 `GroovyScript` | 同名同语义重建，入参改成 `type + 声明类`（见「三、6. 动态扩展」） |

## 二、模块

| 模块 | 职责 | 说明 |
|---|---|---|
| `springboot-script-annotation` | 注解与编辑器 schema 模型 | 业务代码基本只需要用到这里的注解 |
| `springboot-script-framework` | 值对象、扫描器、上下文、执行器、缓存 | 不依赖 Spring Boot 自动装配，纯能力 |
| `springboot-script-infra` | JPA 实体、JDBC 仓储、Hibernate 拦截器、元数据注册器 | 持久化与生命周期挂载，不参与装配 |
| `springboot-script-interface` | REST 接口（元数据、正文读写、校验、试运行） | 仅 Web 应用生效，可关闭 |
| `springboot-script-starter` | **全部自动装配**：`@AutoConfiguration`、`@ConfigurationProperties`、`AutoConfiguration.imports` | 业务引入这一个即可 |
| `examples` | 两个可运行示例（KEY / CONTENT）+ 一套共享的 React 脚本维护台 | 不发布，兼作 API 契约测试 |

**装配只在 starter**：`infra` 与 `interface` 只提供能力（Bean 的**实现**），不提供
`@AutoConfiguration`、`@ConfigurationProperties` 和 `META-INF/spring/...imports`。
这样依赖方向永远是 `starter → infra/interface → framework → annotation` 单向，
「引入哪个模块就自动生效」这类隐式行为不会出现在能力模块里；
需要单独用 `infra`（不用 starter）时，显式 `@Import` 或自己声明 Bean 即可。
配套地，`ScriptMetadataRegistrar` 只接收 `metadataStrict` / `scanPackages` 两个基本参数，
不反向依赖 starter 里的配置类 —— 否则会形成 `starter → infra → starter` 的环。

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
> `legacy-example`（8081，KEY）与 `modern-example`（8082，CONTENT）各是一个完整应用，
> 打开 `http://localhost:8081/` 就是脚本维护台，可以在新旧接口之间切换着看同一批脚本。
> 界面是 React 19 + TypeScript + Vite（源码 `examples/script-console`），构建产物随 jar 一起发布，
> 也可以用 `npm run dev` 单独起前端开发。
> 代码编辑器直接用 [`@coding-script/script-engine`](https://github.com/codingapi/script-engine)：
> 语法高亮、属性面板、`request.test.name` 链式补全都吃后端的 `/schema`，界面只负责把
> `GroovyMetadata` 转成这个组件要的 `ScriptMetadata`（`examples/script-console/src/lib/metadata.ts`）。

### 1. 引入依赖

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

create table t_script_metadata (
    type        varchar(128) not null primary key,
    description varchar(512),
    method      varchar(128),
    return_type varchar(255),
    binds       varchar(1024),
    requests    varchar(1024),
    tag         varchar(128),
    remark      varchar(512)
);
```

`meta_type` 刻意可为空：字段没有声明 `@GroovyScript(type)` 时框架只存正文，不猜类型。
`status` 同样可空：`null` 与 `READY` 都表示正式脚本（老库加列不需要洗数据），只有 `DRAFT` 是草稿。

> 手工建表时注意顺序：`ScriptMetadataRegistrar` 在启动末尾会读 `t_script_metadata` 做元数据校验，
> 表不存在会直接启动失败。用 Flyway/Liquibase 时把两个建表脚本放在框架初始化之前。

### 3. 声明脚本类型（元数据）

```java
@Component
@ScriptType(type = "order", method = "execute", returnType = String.class, description = "订单脚本")
public class OrderScriptDeclaration {

    @ScriptBind            // 脚本里可直接访问的变量
    private Order order;

    @ScriptRequest("operator")   // 主函数参数，顺序即声明顺序
    private String operator;
}
```

启动时框架会扫描它，登记并幂等落库到 `t_script_metadata`，同时生成编辑器 schema。
`@ScriptType` 类不必是 Bean，也可以在配置里用 `metadata-scan-packages` 指定扫描包。

### 4. 业务对象与实体

CONTENT 模式（推荐）：业务始终持有正文。

```java
public class Order {
    private long id;
    private String name;

    @GroovyScript(type = "order")
    private ScriptKeyRef script;      // 值对象，content 不可变
}
```

```java
@Entity
@Table(name = "t_order")
public class OrderEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    private String name;

    @GroovyScript(type = "order")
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
        OrderEntity entity = OrderConvertor.convert(order);   // 普通字段映射
        entityRepository.save(entity);
        order.setId(entity.getId());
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

### 6. 动态扩展（三种策略）

元数据不只能靠注解扫描出来。旧框架的 `strategy` 包在 `com.codingapi.script.strategy` 下按新架构重建了，
三种策略按执行顺序排列，写成 `@Bean` 就会自动注册（`ScriptStrategyRegistrar` 负责收集）：

| 策略 | 时机 | 语义 | 命中规则 |
|---|---|---|---|
| `GroovyMetadataGenerateStrategy` | 扫描前 | 整体接管某个 type 的 schema，完全不扫描 | 第一个 support 且返回非 null |
| `ScriptTypeMapping` | 扫描前 | 把声明里的类型换成另一个类再展开 | 第一个 support |
| `GroovyTypeFixStrategy` | 扫描后 | 给已扫描的 `GroovyType` 追加字段/函数 | 所有 support（叠加） |

```java
@Configuration
public class ScriptSchemaConfig {

    /**
     * 场景一：类型不来自 Java 类（配置中心下发的字段），直接手写 schema
     */
    @Bean
    public GroovyMetadataGenerateStrategy tenantOrderSchema() {
        return new GroovyMetadataGenerateStrategy() {
            @Override
            public boolean support(String type, Class<?> declaration) {
                return "tenant-order".equals(type);
            }

            @Override
            public GroovyMetadata generate(String type, Class<?> declaration) {
                GroovyMetadata metadata = new GroovyMetadata("execute", "String", "租户自定义订单脚本");
                GroovyField order = new GroovyField();
                order.setName("order");
                order.setDataType("TenantOrder");
                metadata.addBind(order);
                return metadata;
            }
        };
    }

    /**
     * 场景二：声明的是接口，实际数据是实现类，编辑器要按实现类的字段提示
     */
    @Bean
    public ScriptTypeMapping orderMapping() {
        return new ScriptTypeMapping() {
            @Override
            public boolean support(Class<?> target) {
                return target == OrderView.class;
            }

            @Override
            public Class<?> mapping(Class<?> target) {
                return OrderViewImpl.class;
            }
        };
    }

    /**
     * 场景三：Map 承载的动态属性，扫描不到，补几个可读字段给编辑器
     */
    @Bean
    public GroovyTypeFixStrategy dynamicFieldFix() {
        return new GroovyTypeFixStrategy() {
            @Override
            public boolean support(Class<?> clazz) {
                return clazz == OrderViewImpl.class;
            }

            @Override
            public void fix(Class<?> clazz, GroovyType type) {
                GroovyField field = new GroovyField();
                field.setName("channel");
                field.setDataType("String");
                field.setDescription("渠道（动态属性）");
                type.addField(field);
            }
        };
    }
}
```

两个约束要知道：

- `ScriptTypeMapping` 必须**幂等**（`mapping(mapping(x)) == mapping(x)`），因为展开子类型时会再次经过映射；
- `ScriptTypeMapping` 只影响编辑器 schema，**不改执行时的参数注入类型** ——
  注入类型来自 `@ScriptBind` 声明的类型。

不想引入 infra（例如纯 framework 环境）时，没有 Spring 也能用，直接调上下文：

```java
ScriptTypeMappingContext.getInstance().addMapping(...);
GroovyTypeFixStrategyContext.getInstance().addFixStrategy(...);
GroovyMetadataGenerateStrategyContext.getInstance().addGenerateStrategy(...);
```

运行期还能改已生成的元数据（不重扫）：

```java
// schema 层：追加 binds / requests / types
GroovyMetadataContext.getInstance().extend("order", schema -> schema.addBind(field));

// 执行层：改方法名、返回类型、绑定对象
ScriptMetadataContext.getInstance().extend("order", metadata -> metadata.setMethod("executeV2"));
```

两层要一起改：只改 schema 不改执行元数据，会出现「编辑器能选到字段、执行时没注入」的裂缝。

## 四、双模字段（CONTENT / KEY）

### 规则

| 字段声明 | 模式 | 字段值 | 落库 | 删除业务对象 | 执行入口 |
|---|---|---|---|---|---|
| `ScriptKeyRef script` | CONTENT | 脚本正文 | 写脚本行并回填 key，列里存 key | 级联删除脚本 | `invoke(...)` |
| `String script` + `@GroovyScript` | KEY | 脚本 key | 原样存 key，不碰脚本表 | **不删除**（引用语义） | `invokeKey(...)` |

不加注解的 `String` 字段不会被识别为脚本，普通字符串不受影响。

```java
public class LegacyOrder {

    @GroovyScript(type = "order")                        // KEY：存量写法
    private String script;

    @GroovyScript(type = "order", mode = ScriptMode.CONTENT)
    private ScriptKeyRef contentScript;                  // CONTENT：新写法
}
```

两个字段在数据库层面完全同构（都是存 key 的 `varchar`），所以同一个聚合里可以混用，
也可以按表、按模块逐步迁移。

### 模式是逐字段的，且可以随时互换

| 方向 | 改动 | 是否需要改表 / 洗数据 |
|---|---|---|
| `String`（KEY）→ `ScriptKeyRef`（CONTENT） | 字段类型改掉，加 `@Convert` | **不需要**，列里本来就是 key，读出来 `load(key)` 得到正文 |
| `ScriptKeyRef`（CONTENT）→ `String`（KEY） | 去掉 `@Convert`，类型改 `String` | **不需要**，业务侧直接拿到 key |

这是双模最有价值的地方：迁移不是「数据迁移」，只是「字段声明迁移」。

### 模式与类型冲突一律 fail-fast

| 声明 | 结果 |
|---|---|
| `@GroovyScript(mode = KEY)` 打在 `ScriptKeyRef` 上 | 启动失败：`mode = KEY` 要求 `String` |
| `@GroovyScript(mode = CONTENT)` 打在 `String` 上 | 启动失败：`CONTENT` 需要值对象携带 key |
| `@GroovyScript` 打在 `Integer` 等类型上 | 启动失败：字段类型不支持 |
| `@GroovyScript` 打在 `String` 上 | 合法，KEY 模式 |

校验发生在应用启动阶段（`ScriptMetadataRegistrar` 遍历 JPA 元模型），不等到运行时第一次保存。

### 执行：一个入口搞定两种模式

```java
// CONTENT
scriptGateway.invoke("order", order.getScript(), binds, args);

// KEY：正文由框架按 key 取回（走缓存）
scriptGateway.invokeKey("order", order.getScript(), binds, args);

// 迁移期推荐：字段类型换了，调用点不用改
scriptGateway.invokeField("order", order.getScript(), binds, args);
```

`invokeKey` 对「key 为空」返回 `null`（没配脚本），对「key 非空但库里没有」抛异常
（脚本丢了），两种情况语义不同，不混在一起。

## 五、生命周期

### 挂载点

| 触发 | 行为 |
|---|---|
| `insert` / `update` | 扫对象图上的脚本字段：CONTENT 写脚本行并回填 key；KEY 把引用到的草稿晋升为正式脚本，并按需校验 |
| `delete` | CONTENT 字段级联删除脚本；KEY 字段不删 |
| `select` | 通过 `AttributeConverter` 把列里的 key 读成正文（走 LRU 缓存） |

挂载方式是 Hibernate `Interceptor`（`hibernate.session_factory.interceptor`），
不是 JPA 实体监听器，也不是 `AttributeConverter` 里写库 —— 后两者在 flush 期间追加的写动作
会被 `ActionQueue` 丢弃，这是本项目早期版本真实的丢数据故障，详见 [docs/design-notes.md](docs/design-notes.md)。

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
| 脚本随业务对象一起写、一起删 | 用 CONTENT，事务天然保证「要么都有、要么都没有」，不需要草稿 |
| 脚本先暂存、业务对象可能不保存 | 用 `saveDraft`，业务对象落库时自动晋升 |
| 编辑器多步保存（草稿态可见、发布才生效） | 用 `saveDraft` + `POST /api/script/{key}/publish` |

草稿与正式脚本共用同一张表、同一套列，只有 `status` 列不同（历史行 `status` 为 `null`，等同正式），
所以升级不需要洗数据。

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
| `script.metadata.null` | 元数据缺失（字段没声明 `type`，或声明类没被扫描到） |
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
| `GET /api/groovy-script/getMetadata?key=` | query `key` | `SingleResponse<GroovyMetadata>` | 由 key 反查 `meta_type` → 声明类元数据 |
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
| `codingapi.script.metadata-registrar` | `true` | 启动时扫描并注册元数据 |
| `codingapi.script.metadata-strict` | `false` | 字段引用了未注册的 `type` 时启动失败（默认只告警） |
| `codingapi.script.metadata-scan-packages` | 空 | 额外扫描的声明包（声明类不是 Bean 时用） |
| `codingapi.script.web.enable` | `true` | 是否装配 REST 接口层 |
| `codingapi.script.web.legacy-api` | `true` | 是否装配旧接口兼容层 `/api/groovy-script/*` |

## 八、从 `springboot-starter-script` 迁移

| 步骤 | 动作 |
|---|---|
| 1 | 替换依赖坐标（`com.codingapi.springboot:springboot-starter-script` → `com.codingapi.script:springboot-script-starter`） |
| 2 | 包名 `com.codingapi.springboot.script` → `com.codingapi.script` |
| 3 | **接口层不用改**：`/api/groovy-script/*` 由兼容层继续提供，前端零改动 |
| 4 | 旧的 `@GroovyScript String` 字段**先保持不动**（KEY 模式，行为一致），只补 `type` 属性 |
| 5 | 把旧 `GroovyScript` 里携带的 method/returnType 搬到 `@ScriptType` 声明类 |
| 6 | 需要的字段逐个改成 `ScriptKeyRef` + `@Convert`，不需要改表 |
| 7 | 执行入口从 `new GroovyScript(key).run(...)` 换成 `scriptGateway.invokeKey/invokeField(...)` |
| 8 | 前端择机从 `/api/groovy-script/*` 迁到 `/api/script/*`，改完再关 `legacy-api` |

KEY 模式下旧数据完全不用动：列里是 key，字段是 `String`，框架只当引用。

第 8 步前端要改的只有两件事：**URL**，和**从 `data` 里取值**（新接口同样是
`{success, errCode, errMessage, data}` 信封，`success` 判断逻辑可直接复用）。
请求体字段名可以先不改 —— 新接口的 `save` / `compile` 用 `@JsonAlias("script")` 兼容旧名。

如果旧项目写了 `GroovyMetadataGenerateStrategy` / `GroovyTypeFixStrategy` / `ScriptTypeMapping`，
只需改实现签名（`GroovyScript` → `type + 声明类`），然后声明成 `@Bean` 即可，
框架会自动收集（`ScriptStrategyRegistrar`）。语义没变，不用重新设计。

### 8.1 只升级、继续用 KEY（最小改动路径）

如果这次只换框架、业务字段仍然是 `String` 存 key，那么**字段类型不用改、表结构不用改、数据不用洗**，
必做的只有三件事：**补 `type`、把元数据搬到声明类、换执行与写入入口**（对应下面步骤 2～5）。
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

`String` 会被 `ScriptMode.AUTO` 推断成 `KEY`，写不写 `mode = KEY` 行为一样；
显式写的好处是「以后有人把字段改成 `ScriptKeyRef` 时编译期就报错」，而不是运行期模式冲突。

**漏写 `type` 的后果是静默的**：写库正常（KEY 只当引用）、启动既不报错也不告警
（启动校验会直接跳过空 `type` 的字段，`metadata-strict` 也拦不住），
但执行时 `invokeKey` 抛「脚本元数据未注册, type:null」，旧接口 `getMetadata` 返回 `script.metadata.null`。
自检办法：`grep -rn "@GroovyScript$" --include=*.java` 找出所有没带属性的字段。

#### 第 3 件：元数据从库里搬到代码里

这是**唯一有工作量的地方**。旧框架把 method/returnType/binds/requests 存在 `GroovyScript` 行里，
新框架按 `type` 从声明类生成（表 `t_script_metadata` 只是落库副本，启动时会被代码覆盖）。

```java
// 旧：元数据跟着脚本行走
new GroovyScript(key).script(content)
        .method("execute").returnType(String.class)
        .binds(Map.of("order", Order.class))
        .requests(Map.of("operator", String.class))
        .save();

// 新：元数据写在声明类上，一个 type 一份，与脚本实例无关
@ScriptType(type = "order", method = "execute", returnType = String.class, description = "订单脚本")
public class OrderScriptDeclaration {
    @ScriptBind private Order order;              // 执行环境，Groovy 里按名字直接访问
    @ScriptRequest("operator") private String operator;   // 主函数参数，顺序即声明顺序
}
```

搬迁时的三个对应关系：

| 旧 `GroovyScript` 字段 | 新位置 |
|---|---|
| `method` / `returnType` / `description` | `@ScriptType` 的属性 |
| `binds`（`Map<String, Class>`） | 声明类的 `@ScriptBind` 字段，字段名即绑定名 |
| `requests`（`Map<String, Class>`） | 声明类的 `@ScriptRequest` 字段，**字段顺序即参数顺序** |
| `typeOne` / `typeTwo` | 新模型没有分类维度，需要分类筛选就自己加列或另建扩展表 |
| `tag` / `remark` | `t_script_metadata` 有列，但它由代码生成，手工改会被下次启动覆盖 |

不想搬代码也可以：用 `GroovyMetadataGenerateStrategy` 从旧表读元数据动态生成
（`support(type, declaration)` 里查库，`generate` 里拼 `ScriptMetadata`），
适合「元数据必须由运营配置、不能发版」的场景。代价是启动扫描要先于策略就绪，且失去编译期校验。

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

旧表里的 method/returnType/binds/requests 迁完即可丢弃 —— 它们已经变成代码里的声明类。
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

代价是六个方法都要实现：`save` / `saveDraft` / `markReady` / `updateContent` /
`deleteDraftsBefore` / `getMetaType`，草稿机制等于自己补一遍。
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
| 元数据存在脚本行 | 声明类 + `t_script_metadata` | **不一致，必须搬** |

#### 上线前自检

1. `grep -rn "@GroovyScript$"` 确认没有漏 `type` 的字段；
2. 打开 `codingapi.script.key-strict=true` 跑一遍主流程，能提前发现「字段里的 key 在库里不存在」
   （默认关闭是为了兼容「先落业务行、后补脚本」的存量用法，迁移完成后建议打开）；
3. 打开编辑器调一次 `/api/groovy-script/getMetadata?key=...`，确认 `meta_type` 已回填。

## 九、已知边界

1. **批量删除不触发拦截器**：`deleteAllInBatch`、`@Modifying` JPQL 批量删除不会走
   `Interceptor#onDelete`，CONTENT 脚本会残留。需要补巡检：

   ```sql
   select o.id, o.content_script from t_order o
   left join t_script_key k on k.id = o.content_script
   where o.content_script is not null and k.id is null;
   ```

2. **共享 key 只适合 KEY 模式**：同一个 key 被多个聚合引用时，CONTENT 的级联删除会把别人的脚本删掉。
   CONTENT 语义是「脚本从属于聚合」，共享场景请用 KEY 模式。

3. **KEY 模式下字段里塞正文**：非 strict 时会当 key 原样存下（与旧框架一致），之后执行会「脚本不存在」。
   要么先保存脚本拿 key，要么直接改成 CONTENT 模式。

4. **拦截器是全局单例**：应用自己配了 `hibernate.session_factory.interceptor` 时会被替换并打 WARN，
   需要共存请写委托组合器。

5. **草稿清理只看状态与时间**：判定条件是「`status='DRAFT'` 且 `update_time` 早于截止时刻」。
   草稿一旦被业务对象引用就永久是正式脚本（KEY 不级联删除），业务对象之后被删也不会退回草稿态；
   需要回收这类脚本只能靠业务侧自己的巡检。

6. **分层待收敛**：`springboot-script-framework` 仍保留 `ScriptKeyRefConverter`（依赖 `jakarta.persistence`，
   已声明为 `optional`，不会传递给使用方），建议后续下沉到 infra。
   `springboot-script-annotation` 已经是严格零运行时依赖（只有 `lombok:provided`），
   父 pom 不再向子模块注入任何依赖，各模块按分层职责显式声明。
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

## 十、测试与 CI

```bash
mvn clean test                 # 本地：只跑测试
mvn -P travis verify           # CI 口径：测试 + 覆盖率门槛（jacoco:check 绑在 verify）
```

`.github/workflows/ci.yml` 做四件事：编译 → `verify`（测试 + 覆盖率门槛）→ 上传覆盖率与测试报告
→ Codecov。覆盖率有两道闸门，各管一段：

| 闸门 | 位置 | 管什么 |
|---|---|---|
| `jacoco:check` | 各模块 `verify` 阶段 | 模块自己的下限：framework 行 50%/分支 40%，interface 75%/50%，starter 95%/85%（父 pom 的 `jacoco.line.minimum`，模块可覆盖） |
| Codecov status | PR 检查项 | 聚合口径：整体 ≥ 70%、本次新增代码 ≥ 70%（见 `codecov.yml`） |

聚合报告由 starter 的 `jacoco:report-aggregate` 产出（`target/site/jacoco-aggregate/jacoco.xml`）：
它是唯一依赖全部模块、且集成测试都在其中跑的模块，所以只有在这里能统计出
「infra 的 JDBC 仓储 / 拦截器被 starter 的用例覆盖了多少」—— 各模块自己的报告只看得到本模块的测试。
当前实测：jacoco 口径 行 82.8% / 分支 66.0%；Codecov 口径 70.96%。
两者不同是口径差异：Codecov 把「部分覆盖（partial）」的行算作未覆盖，jacoco 只要有任一指令执行就算覆盖。

覆盖范围：

- framework：双模字段识别、模式冲突 fail-fast、对象图扫描（父类/子对象/集合/环形）、元数据扫描、缓存失效、
  三种扩展策略（整体接管 / 类型映射 / 扫描后修正）与运行期 `extend`；
- infra：CONTENT 新建/更新/删除、KEY 不建脚本/不级联/按 key 执行/严格校验、双模混用、
  草稿创建/编辑/引用晋升/过期清理、元数据注册与引用校验、策略 Bean → 静态上下文的桥接
  （集成测试在 starter，因为它要验证的是「引入 starter 后自动装配是否成立」）；
- starter：`AutoConfigurationPackages` 注册（框架实体包/仓储包被追加、业务包不被覆盖）、
  策略桥接、Web 装配（四个接口 Bean 是否就位、`legacy-api` / `web.enable` 两个开关、
  业务方声明同名 Bean 时以业务方的为准）；
- interface：接口层读写、草稿与发布、旧接口兼容层（信封结构 / 失败码 / 字段别名 / 新旧信封一致性）、
  响应信封选型（`Response` / `SingleResponse` / `MultiResponse`）、异常映射；
- examples：同时是**示例的验收**与**API 的契约测试**（legacy 3 例 / modern 4 例）——
  断言的是「照抄这个工程的写法能不能跑通」，所以框架改了签名它们会先红。
  示例通过 `jacoco.skip=true` 排除在覆盖率口径外（演示代码不该参与框架的分母）。

前端另有一个 job（`Frontend (React)`）：`npm ci` → `tsc --noEmit` → `vite build`，
然后比对构建产物与仓库里的 `dist` 是否一致。改了 `.tsx` 却忘提交产物时，
示例打进 jar 的仍是旧界面 —— 这种问题本地几乎发现不了，交给 CI 守。

## 十一、设计决策

关键取舍与被否掉的方案（含实测 SQL 轨迹）见 [docs/design-notes.md](docs/design-notes.md)。
