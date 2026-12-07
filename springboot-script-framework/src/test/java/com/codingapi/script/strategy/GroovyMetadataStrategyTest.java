package com.codingapi.script.strategy;

import com.codingapi.script.annotation.ScriptBind;
import com.codingapi.script.annotation.ScriptField;
import com.codingapi.script.annotation.ScriptType;
import com.codingapi.script.context.GroovyMetadataContext;
import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.schema.GroovyField;
import com.codingapi.script.schema.GroovyMetadata;
import com.codingapi.script.schema.GroovyType;
import com.codingapi.script.scanner.GroovyMetadataScanner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * 元数据动态扩展：整体接管、类型映射、扫描后修正、运行期增量
 */
public class GroovyMetadataStrategyTest {

    static class OriginData {
        @ScriptField(description = "原生字段")
        String name;
    }

    static class MappedData {
        @ScriptField(description = "映射后的字段")
        String code;
    }

    @ScriptType(type = "mapped-order", method = "execute", description = "映射测试")
    static class MappedDeclaration {
        @ScriptBind
        OriginData order;
    }

    @ScriptType(type = "manual", method = "manualRun", description = "手工接管")
    static class ManualDeclaration {
        @ScriptBind
        MappedData wrapper;
    }

    @AfterEach
    public void tearDown() {
        ScriptTypeMappingContext.getInstance().clear();
        GroovyTypeFixStrategyContext.getInstance().clear();
        GroovyMetadataGenerateStrategyContext.getInstance().clear();
        GroovyMetadataContext.getInstance().clear();
        ScriptMetadataContext.getInstance().clear();
    }

    @Test
    public void shouldMapTypeBeforeScan() {
        ScriptTypeMappingContext.getInstance().addMapping(new ScriptTypeMapping() {
            @Override
            public boolean support(Class<?> target) {
                return target == OriginData.class;
            }

            @Override
            public Class<?> mapping(Class<?> target) {
                return MappedData.class;
            }
        });

        GroovyMetadata metadata = GroovyMetadataScanner.scan(MappedDeclaration.class);

        Assertions.assertEquals("MappedData", metadata.getBinds().get(0).getDataType());
        Assertions.assertNotNull(metadata.getType("MappedData"));
        Assertions.assertNull(metadata.getType("OriginData"), "被映射掉的类型不应再出现");
        Assertions.assertEquals("映射后的字段", metadata.getType("MappedData").getFields().get(0).getDescription());
    }

    @Test
    public void shouldApplyFixStrategyAfterScan() {
        GroovyTypeFixStrategyContext.getInstance().addFixStrategy(new GroovyTypeFixStrategy() {
            @Override
            public boolean support(Class<?> clazz) {
                return clazz == OriginData.class;
            }

            @Override
            public void fix(Class<?> clazz, GroovyType groovyType) {
                GroovyField extra = new GroovyField();
                extra.setName("extra");
                extra.setDataType("String");
                extra.setDescription("扫描后追加");
                groovyType.addField(extra);
            }
        });

        GroovyMetadata metadata = GroovyMetadataScanner.scan(MappedDeclaration.class);

        GroovyType type = metadata.getType("OriginData");
        Assertions.assertEquals(2, type.getFields().size());
        Assertions.assertEquals("extra", type.getFields().get(1).getName());
    }

    @Test
    public void shouldLetGenerateStrategyTakeOver() {
        GroovyMetadata custom = new GroovyMetadata("customRun", "String", "外部定义");
        GroovyMetadataGenerateStrategyContext.getInstance().addGenerateStrategy(new GroovyMetadataGenerateStrategy() {
            @Override
            public boolean support(String type, Class<?> declaration) {
                return "manual".equals(type);
            }

            @Override
            public GroovyMetadata generate(String type, Class<?> declaration) {
                return custom;
            }
        });

        GroovyMetadata metadata = GroovyMetadataScanner.scan(ManualDeclaration.class);

        Assertions.assertSame(custom, metadata);
        Assertions.assertEquals("customRun", metadata.getMainMethod());
        Assertions.assertTrue(metadata.getBinds().isEmpty(), "接管后不应再执行注解扫描");
    }

    @Test
    public void shouldFallbackToScanWhenGenerateReturnsNull() {
        GroovyMetadataGenerateStrategyContext.getInstance().addGenerateStrategy(new GroovyMetadataGenerateStrategy() {
            @Override
            public boolean support(String type, Class<?> declaration) {
                return true;
            }

            @Override
            public GroovyMetadata generate(String type, Class<?> declaration) {
                return null;
            }
        });

        GroovyMetadata metadata = GroovyMetadataScanner.scan(MappedDeclaration.class);

        Assertions.assertEquals("execute", metadata.getMainMethod());
        Assertions.assertNotNull(metadata.getType("OriginData"));
    }

    @Test
    public void shouldExtendRegisteredSchemaAtRuntime() {
        GroovyMetadata metadata = GroovyMetadataScanner.scan(MappedDeclaration.class);
        GroovyMetadataContext.getInstance().register("mapped-order", metadata);

        boolean extended = GroovyMetadataContext.getInstance().extend("mapped-order", schema -> {
            GroovyField field = new GroovyField();
            field.setName("tenant");
            field.setDataType("String");
            schema.addBind(field);
        });

        Assertions.assertTrue(extended);
        Assertions.assertEquals(2, GroovyMetadataContext.getInstance()
                .getByType("mapped-order").getBinds().size());
        Assertions.assertEquals("tenant", GroovyMetadataContext.getInstance()
                .getByType("mapped-order").getBinds().get(1).getName());
    }

    @Test
    public void shouldReturnFalseWhenExtendingUnknownSchema() {
        Assertions.assertFalse(GroovyMetadataContext.getInstance()
                .extend("none", schema -> schema.addBind(new GroovyField())));
    }

    @Test
    public void shouldExtendExecutionMetadataAtRuntime() {
        ScriptMetadataContext.getInstance().register(ScriptMetadata.builder("manual")
                .method("manualRun")
                .build());

        boolean extended = ScriptMetadataContext.getInstance().extend("manual",
                metadata -> metadata.setMethod("manualRunV2"));

        Assertions.assertTrue(extended);
        Assertions.assertEquals("manualRunV2", ScriptMetadataContext.getInstance()
                .getByType("manual").getMethod());
    }
}
