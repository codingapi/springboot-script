package com.codingapi.script.context;

import com.codingapi.script.schema.GroovyField;
import com.codingapi.script.schema.GroovyMetadata;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 编辑器 schema 上下文：注册、查询、运行期增量修改
 */
public class GroovyMetadataContextTest {

    @BeforeEach
    public void setUp() {
        GroovyMetadataContext.getInstance().clear();
    }

    @AfterEach
    public void tearDown() {
        GroovyMetadataContext.getInstance().clear();
    }

    private GroovyMetadata schema() {
        return new GroovyMetadata("execute", "String", "订单脚本");
    }

    private GroovyField field(String name) {
        GroovyField field = new GroovyField();
        field.setName(name);
        field.setDataType("String");
        return field;
    }

    @Test
    public void shouldRegisterAndGet() {
        GroovyMetadataContext.getInstance().register("order", schema());

        GroovyMetadata loaded = GroovyMetadataContext.getInstance().getByType("order");
        Assertions.assertNotNull(loaded);
        Assertions.assertEquals("execute", loaded.getMainMethod());
        Assertions.assertEquals(1, GroovyMetadataContext.getInstance().list().size());
        Assertions.assertTrue(GroovyMetadataContext.getInstance().contains("order"));
    }

    @Test
    public void shouldIgnoreInvalidRegistration() {
        GroovyMetadataContext context = GroovyMetadataContext.getInstance();
        context.register(null, schema());
        context.register(" ", schema());
        context.register("order", null);

        Assertions.assertTrue(context.list().isEmpty());
        Assertions.assertNull(context.getByType(null));
        Assertions.assertNull(context.getByType(" "));
        Assertions.assertFalse(context.contains("order"));
    }

    @Test
    public void shouldOverrideOnSameType() {
        GroovyMetadataContext context = GroovyMetadataContext.getInstance();
        context.register("order", schema());
        context.register("order", new GroovyMetadata("executeV2", "String", "新脚本"));

        Assertions.assertEquals("executeV2", context.getByType("order").getMainMethod());
        Assertions.assertEquals(1, context.list().size());
    }

    @Test
    public void shouldExtendRegisteredSchema() {
        GroovyMetadataContext.getInstance().register("order", schema());

        boolean hit = GroovyMetadataContext.getInstance()
                .extend("order", schema -> schema.addBind(field("order")));

        Assertions.assertTrue(hit);
        Assertions.assertEquals(1, GroovyMetadataContext.getInstance().getByType("order").getBinds().size());
    }

    @Test
    public void shouldNotExtendUnregisteredSchema() {
        GroovyMetadataContext context = GroovyMetadataContext.getInstance();

        Assertions.assertFalse(context.extend("unknown", schema -> schema.addBind(field("order"))));
        Assertions.assertFalse(context.extend(null, schema -> schema.addBind(field("order"))));
        Assertions.assertFalse(context.extend("order", null));
    }
}
