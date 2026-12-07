# 示例工程

两个能跑起来的完整应用，用同一套业务（订单）演示脚本组件的两种用法，外加一套共享的脚本维护界面。

| 工程 | 端口 | 脚本字段 | 入口 | 演示什么 |
|---|---|---|---|---|
| `legacy-example` | 8090 | `String script` | `/api/groovy-script/*` | 存量项目只升级框架、继续用 KEY |
| `modern-example` | 8090 | `ScriptKeyRef script` | `/api/script/*` | 新项目用 CONTENT，业务侧持有正文 |

两者的业务接口 `/demo/orders` 完全同形，所以同一份界面可以指向任意一个。
两个应用的端口都是 8090，同一时刻只能起一个；要并行对比就临时改端口（见下）。

## 跑起来

```bash
# 在仓库根目录先装框架（改了框架代码后也要重装）
mvn -o -DskipTests install

# 两个示例分别启动（端口都是 8090，一次起一个）
mvn -o -pl examples/legacy-example spring-boot:run
mvn -o -pl examples/modern-example spring-boot:run

# 需要同时跑两个时，给其中一个换端口
mvn -o -pl examples/modern-example spring-boot:run -Dspring-boot.run.arguments=--server.port=8091
```

打开 <http://localhost:8090/>，会跳到脚本维护台。
数据库是 H2 内存库，每次重启清空，启动时自动塞两条演示订单。

## 一套界面，两种接口

界面是 **React 19 + TypeScript + Vite** 的单页应用，源码在 `script-console/`。
构建产物 `script-console/dist` 会被拷进两个应用的 `static/console`，只有一份。
代码编辑器直接用 [`@coding-script/script-engine`](https://github.com/codingapi/script-engine)：
语法高亮、属性面板、`order.name` 这类链式补全都由它提供，界面只做 schema 转换。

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

### 前端结构

```
script-console/src/
├── api/
│   ├── types.ts      后端契约（信封 / 元数据 / 视图对象）
│   ├── client.ts     拆信封、错误类型、HTTP
│   ├── scripts.ts    modern / legacy 两个适配器 + features 能力声明
│   └── demo.ts       示例自己的业务接口（/demo/orders）
├── hooks/useScriptConsole.ts   状态机：选中、加载、保存、切模式
├── lib/
│   ├── script.ts     骨架生成、binds 占位、表单值转型
│   └── metadata.ts   后端 schema → 编辑器的 ScriptMetadata
└── components/       TopBar / OrderPanel / TypePanel / EditorPanel / RunPanel /
                      ResultPanel / NewOrderDialog / PanelHeader
```

编辑器（`EditorPanel`）本身只是薄薄一层：`@coding-script/script-engine` 的 `ScriptCodeEditor`
拿走代码区、属性面板、补全、格式化、全屏，界面这边只剩两件事——

1. `lib/metadata.ts` 把后端 `/schema` 的 `GroovyMetadata` 转成组件要的 `ScriptMetadata`
   （补齐必填的 `dataType` 和空的 `fields`/`functions`；补全要靠 `types` 逐段查下去，
   所以要给「被引用到但后端没登记」的类型补空条目，否则 `order.name.` 就断在半路）；
2. 用 `toolbarExtra` 挂保存 / 存草稿 / 发布 / 试运行。组件的工具栏按钮没有 `disabled`，
   而这几个恰好都有「当前接口不支持」的状态，只有原生按钮才能如实置灰。

组件不认识 `/api/script` 与 `/api/groovy-script` 的差别，只看 `ScriptApi.features`：
旧接口没有草稿/发布/试运行，按钮就置灰。**能力差异只有适配层知道**，界面不写 if (mode === 'legacy')。

### 前端开发

```bash
cd examples/script-console
npm install
npm run dev                                   # 默认代理到 8090（当前启动的那个示例）
VITE_API_TARGET=http://localhost:8091 npm run dev   # 指向换了端口的另一个示例
npm run build                                 # tsc --noEmit + vite build
```

`dist/` **要入库**：`mvn -o` 离线打包时直接拷它，CI 的 `Frontend (React)` job 会比对
「重新构建后 dist 是否有 diff」，改了 `.tsx` 忘了提交产物会直接失败。
仓库里同时提交了 `package-lock.json` 与 `pnpm-lock.yaml`，CI 以 `npm ci` + `package-lock.json` 为准。

## 代码导览

### legacy-example（KEY）

| 文件 | 说明 |
|---|---|
| `domain/LegacyOrder` | `String script` + `@GroovyScript(type="order", mode=KEY)`，列里存 key |
| `metadata/OrderScriptMetadataProvider` | 元数据的唯一来源：`ScriptMetadataProvider` 显式定义 `binds` / `requests` / `returnType`（纯内存，不落库） |
| `infra/LegacyOrderEntity` | 普通 JPA 实体，脚本列就是 `varchar`，没有 `@Convert` |
| `domain/LegacyOrderRepository` | 普通仓储，零脚本代码 |
| `api/OrderDemoController` | 创建时用 `saveDraft` 占 key，执行用 `invokeKey` |
| `api/DemoDataRunner` | 启动时塞两条演示订单（正式脚本走 `save`） |
| `api/HomeController` | 根路径跳控制台，默认落在旧接口（`?mode=legacy`） |

### modern-example（CONTENT）

| 文件 | 说明 |
|---|---|
| `domain/Order` | `ScriptKeyRef script`，业务侧持有正文 |
| `metadata/OrderScriptMetadataProvider` | 元数据的唯一来源：`ScriptMetadataProvider` 显式定义 `binds` / `requests` / `returnType`（纯内存，不落库） |
| `infra/OrderEntity` | 多了 `@Convert(converter = ScriptKeyRefConverter.class)` |
| `domain/OrderRepository` | 保存后把 entity 上的 ref 回写到领域对象（key 回填） |
| `api/OrderDemoController` | 执行用 `invokeField`，字段类型换了调用点也不用改 |
| `api/DemoDataRunner` | 启动时塞两条演示订单（正文直接挂对象上） |
| `api/HomeController` | 根路径跳控制台，默认落在新接口（`?mode=modern`） |

## 三个容易被忽略的点

1. **`@ScriptField` 决定编辑器能不能提示字段**
   领域对象的字段不加这个注解，脚本照样能读（`order.name` 正常），
   但维护界面右侧的属性面板里这个字段是空的，`order.` 之后也补不出来。
   示例里加了，是为了让界面能演示。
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
