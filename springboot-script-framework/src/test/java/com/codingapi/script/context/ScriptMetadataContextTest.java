package com.codingapi.script.context;

import com.codingapi.script.domain.ScriptMetadata;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * 执行元数据上下文：纯内存注册、查询、运行期调整。
 * <p>
 * 上下文不持有仓储 —— 元数据由 {@code ScriptMetadataProvider} 在代码里定义，
 * 内存注册表就是唯一来源，不存在回源。
 */
public class ScriptMetadataContextTest {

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
        context.clear();

        Assertions.assertTrue(context.list().isEmpty(), "清空后没有回源, 元数据只能由 provider 重新注入");
        Assertions.assertNull(context.getByType("order"));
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
}
