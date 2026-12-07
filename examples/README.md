# 示例工程

两个能跑起来的完整应用，用同一套业务（订单）演示脚本组件的两种用法，外加一套共享的脚本维护界面。

| 工程 | 端口 | 脚本字段 | 入口 | 演示什么 |
|---|---|---|---|---|
| `legacy-example` | 8081 | `String script` | `/api/groovy-script/*` | 存量项目只升级框架、继续用 KEY |
| `modern-example` | 8082 | `ScriptKeyRef script` | `/api/script/*` | 新项目用 CONTENT，业务侧持有正文 |

两者的业务接口 `/demo/orders` 完全同形，所以同一份界面可以指向任意一个。

## 跑起来

```bash
# 在仓库根目录先装框架（改了框架代码后也要重装）
mvn -o -DskipTests install

# 两个示例分别启动
mvn -o -pl examples/legacy-example spring-boot:run
mvn -o -pl examples/modern-example spring-boot:run
```

打开 <http://localhost:8081/> 或 <http://localhost:8082/>，会跳到脚本维护台。
数据库是 H2 内存库，每次重启清空，启动时自动塞两条演示订单。

## 一套界面，两种接口

界面源码在 `script-console/`，构建时被拷进两个应用的 `static/console`，只有一份。

顶部可以切接口，切换后**当前脚本不清空**——两个接口读的是同一批脚本数据，这正是兼容层存在的意义：

| 能力 | 新接口 `/api/script` | 旧接口 `/api/groovy-script` |
|---|---|---|
| 类型列表 | 有（`/metadata`） | 无，只能按 key 反查 |
| 读正文 | `GET /{key}` | `GET /getScript?key=` |
| 新建脚本 | 有（不带 key 保存即新建） | 无，`/save` 只改已存在 |
| 草稿 / 发布 | 有 | 无 |
| 试运行 | 有（`/execute`） | 无 |
| 编译校验 | 有 | 有 |

界面按这些能力置灰按钮，`title` 里写清楚为什么不可用——**能力边界要被看见**，而不是假装都能用。

`script-console/api.js` 是唯一的适配层（两个对象），`app.js` 不认识具体的 URL。

## 代码导览

### legacy-example（KEY）

| 文件 | 说明 |
|---|---|
| `domain/LegacyOrder` | `String script` + `@GroovyScript(type="order", mode=KEY)`，列里存 key |
| `declaration/OrderScriptDeclaration` | 元数据的唯一来源：`@ScriptType` + `@ScriptBind` + `@ScriptRequest` |
| `infra/LegacyOrderEntity` | 普通 JPA 实体，脚本列就是 `varchar`，没有 `@Convert` |
| `domain/LegacyOrderRepository` | 普通仓储，零脚本代码 |
| `api/OrderDemoController` | 创建时用 `saveDraft` 占 key，执行用 `invokeKey` |

### modern-example（CONTENT）

| 文件 | 说明 |
|---|---|
| `domain/Order` | `ScriptKeyRef script`，业务侧持有正文 |
| `infra/OrderEntity` | 多了 `@Convert(converter = ScriptKeyRefConverter.class)` |
| `domain/OrderRepository` | 保存后把 entity 上的 ref 回写到领域对象（key 回填） |
| `api/OrderDemoController` | 执行用 `invokeField`，字段类型换了调用点也不用改 |

## 三个容易被忽略的点

1. **`@ScriptField` 决定编辑器能不能提示字段**
   领域对象的字段不加这个注解，脚本照样能读（`order.name` 正常），
   但维护界面的「可用字段」是空的。示例里加了，是为了让界面能演示。
2. **KEY 模式新建对象要先占 key**
   `saveDraft` 拿 key → 赋给业务字段 → 保存对象时框架把草稿晋升为正式脚本，key 不变。
   不这么做的话，「先填脚本、后保存对象」中间没有落点。
3. **CONTENT 模式必须用 `change()` 换实例**
   值对象不可变，原地改字段会被 Hibernate 的脏检查判成「未变更」，UPDATE 直接丢掉。

## 测试

示例自带用例，验的是「照着写能不能跑通」，同时兼作 API 契约测试：

```bash
mvn -o -pl examples/legacy-example test
mvn -o -pl examples/modern-example test
```

- legacy：演示数据可执行、草稿被晋升、旧接口能读写同一批脚本（3 例）
- modern：列表自带正文、新建回填 key、改正文不换 key、删对象级联删脚本（4 例）

`examples` 已加入根 reactor 的 `dev` / `travis` 两个 profile，改框架导致示例编译不过时 CI 会红。
示例不计入覆盖率（`jacoco.skip=true`），它们演示的是「怎么用」而不是框架实现。
