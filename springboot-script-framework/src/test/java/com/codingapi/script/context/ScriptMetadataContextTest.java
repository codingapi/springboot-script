package com.codingapi.script.context;

import com.codingapi.script.annotation.ScriptField;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.schema.GroovyField;
import com.codingapi.script.schema.GroovyMetadata;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

/**
 * 执行元数据上下文：纯内存注册、查询、运行期调整，以及按需构建编辑器 schema。
 * <p>
 * 上下文不持有仓储 —— 元数据由 {@code ScriptMetadataProvider} 在代码里定义，
 * 内存注册表就是唯一来源，不存在回源。
 * <p>
 * schema 不常驻：每次 {@code schema(type)} 都从元数据反射现算，补丁（{@code extendSchema}）
 * 只存动作、每次构建后重放。
 */
public class ScriptMetadataContextTest {

    static class ManualData {
        @ScriptField(description = "编码")
        String code;
    }

    @BeforeEach
    public void setUp() {
        ScriptMetadataContext.getInstance().clear();
    }

    @AfterEach
    public void tearDown() {
        ScriptMetadataContext.getInstance().clear();
    }

    private ScriptMetadata order() {
        return ScriptMetadata.builder("order").method("execute").returnType(String.class).build();
    }

    private ScriptMetadata orderWithBinds() {
        return ScriptMetadata.builder("order")
                .method("execute")
                .returnType(String.class)
                .binds(Map.of("order", ManualData.class))
                .build();
    }

    private GroovyField field(String name) {
        GroovyField field = new GroovyField();
        field.setName(name);
        field.setDataType("String");
        return field;
    }

    @Test
    public void shouldRegisterAndGet() {
        ScriptMetadataContext.getInstance().register(order());

        ScriptMetadata loaded = ScriptMetadataContext.getInstance().getByType("order");
        Assertions.assertNotNull(loaded);
        Assertions.assertEquals("execute", loaded.getMethod());
        Assertions.assertTrue(ScriptMetadataContext.getInstance().exists("order"));
    }

    @Test
    public void shouldOverrideOnSameType() {
        ScriptMetadataContext context = ScriptMetadataContext.getInstance();
        context.register(order());
        context.register(ScriptMetadata.builder("order").method("executeV2").build());

        Assertions.assertEquals("executeV2", context.getByType("order").getMethod());
        Assertions.assertEquals(1, context.list().size());
    }

    @Test
    public void shouldIgnoreNullAndBlankType() {
        ScriptMetadataContext context = ScriptMetadataContext.getInstance();
        context.register(null);
        context.register(ScriptMetadata.builder(null).build());

        Assertions.assertTrue(context.list().isEmpty());
        Assertions.assertNull(context.getByType(null));
        Assertions.assertNull(context.getByType(" "));
        Assertions.assertFalse(context.exists(null));
    }

    @Test
    public void shouldReturnNullForUnknownType() {
        Assertions.assertNull(ScriptMetadataContext.getInstance().getByType("unknown"));
        Assertions.assertFalse(ScriptMetadataContext.getInstance().exists("unknown"));
        Assertions.assertTrue(ScriptMetadataContext.getInstance().list().isEmpty());
    }

    @Test
    public void shouldThrowWhenRequireUnknownType() {
        IllegalStateException error = Assertions.assertThrows(IllegalStateException.class,
                () -> ScriptMetadataContext.getInstance().requireByType("unknown"));

        Assertions.assertTrue(error.getMessage().contains("unknown"));
        Assertions.assertTrue(error.getMessage().contains("ScriptMetadataProvider"),
                "错误信息要指向手动定义元数据的入口");
    }

    @Test
    public void shouldReturnRegisteredMetadataOnRequire() {
        ScriptMetadataContext.getInstance().register(order());

        Assertions.assertEquals("execute", ScriptMetadataContext.getInstance().requireByType("order").getMethod());
    }

    @Test
    public void shouldListRegisteredMetadata() {
        ScriptMetadataContext context = ScriptMetadataContext.getInstance();
        context.register(order());
        context.register(ScriptMetadata.builder("order-line").method("notify").build());

        List<ScriptMetadata> list = context.list();

        Assertions.assertEquals(2, list.size());
    }

    @Test
    public void shouldForgetEverythingOnClear() {
        ScriptMetadataContext context = ScriptMetadataContext.getInstance();
        context.register(order());
        context.extendSchema("order", schema -> schema.addBind(field("extra")));
        context.clear();

        Assertions.assertTrue(context.list().isEmpty(), "清空后没有回源, 元数据只能由 provider 重新注入");
        Assertions.assertNull(context.getByType("order"));
        Assertions.assertNull(context.schema("order"));
        Assertions.assertFalse(context.exists("order"));
    }

    @Test
    public void shouldExtendRegisteredMetadata() {
        ScriptMetadataContext.getInstance().register(order());

        boolean hit = ScriptMetadataContext.getInstance()
                .extend("order", metadata -> metadata.setMethod("executeV2"));

        Assertions.assertTrue(hit);
        Assertions.assertEquals("executeV2", ScriptMetadataContext.getInstance().getByType("order").getMethod());
    }

    @Test
    public void shouldNotExtendUnregisteredMetadata() {
        ScriptMetadataContext context = ScriptMetadataContext.getInstance();

        Assertions.assertFalse(context.extend("unknown", metadata -> metadata.setMethod("x")));
        Assertions.assertFalse(context.extend(null, metadata -> metadata.setMethod("x")));
        Assertions.assertFalse(context.extend("order", null));
    }

    @Test
    public void shouldBuildSchemaOnDemand() {
        ScriptMetadataContext context = ScriptMetadataContext.getInstance();
        context.register(orderWithBinds());

        GroovyMetadata schema = context.schema("order");

        Assertions.assertNotNull(schema);
        Assertions.assertEquals("execute", schema.getMainMethod());
        Assertions.assertEquals("String", schema.getReturnType());
        Assertions.assertEquals(1, schema.getBinds().size());
        Assertions.assertNotNull(schema.getType("ManualData"), "绑定类型要被反射展开");
    }

    @Test
    public void shouldBuildFreshSchemaEveryTime() {
        ScriptMetadataContext context = ScriptMetadataContext.getInstance();
        context.register(orderWithBinds());

        GroovyMetadata first = context.schema("order");
        GroovyMetadata second = context.schema("order");

        Assertions.assertNotSame(first, second, "schema 不常驻, 每次按需现算");
        Assertions.assertEquals(first.getBinds().size(), second.getBinds().size());
    }

    @Test
    public void shouldReturnNullSchemaForUnknownType() {
        ScriptMetadataContext context = ScriptMetadataContext.getInstance();

        Assertions.assertNull(context.schema("unknown"));
        Assertions.assertNull(context.schema(null));
        Assertions.assertNull(context.schema(" "));
    }

    @Test
    public void shouldFollowMetadataChangeInSchema() {
        ScriptMetadataContext context = ScriptMetadataContext.getInstance();
        context.register(orderWithBinds());

        context.extend("order", metadata -> metadata.setMethod("executeV2"));

        Assertions.assertEquals("executeV2", context.schema("order").getMainMethod(),
                "schema 从元数据现算, 改元数据后不需要手动同步 schema");
    }

    @Test
    public void shouldReplaySchemaExtendersOnEveryBuild() {
        ScriptMetadataContext context = ScriptMetadataContext.getInstance();
        context.register(orderWithBinds());

        boolean hit = context.extendSchema("order", schema -> schema.addBind(field("extra")));

        Assertions.assertTrue(hit);
        Assertions.assertEquals(2, context.schema("order").getBinds().size(), "补丁要参与构建");
        Assertions.assertEquals(2, context.schema("order").getBinds().size(), "每次构建都要重放补丁");
    }

    @Test
    public void shouldNotExtendSchemaOfUnregisteredType() {
        ScriptMetadataContext context = ScriptMetadataContext.getInstance();

        Assertions.assertFalse(context.extendSchema("unknown", schema -> schema.addBind(field("extra"))));
        Assertions.assertFalse(context.extendSchema(null, schema -> schema.addBind(field("extra"))));
        Assertions.assertFalse(context.extendSchema("order", null));
    }
}
