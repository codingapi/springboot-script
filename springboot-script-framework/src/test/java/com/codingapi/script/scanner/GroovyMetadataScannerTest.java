package com.codingapi.script.scanner;

import com.codingapi.script.annotation.ScriptField;
import com.codingapi.script.annotation.ScriptFunction;
import com.codingapi.script.annotation.ScriptParameter;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.schema.GroovyField;
import com.codingapi.script.schema.GroovyMetadata;
import com.codingapi.script.schema.GroovyType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

/**
 * 编辑器 schema 生成：元数据里的类型引用被反射展开成前端可渲染的结构
 */
public class GroovyMetadataScannerTest {

    static class ManualData {
        @ScriptField(description = "手动绑定的字段")
        String code;

        String invisible;
    }

    static class Order {
        @ScriptField
        ManualData data;

        @ScriptField
        List<String> lines;

        @ScriptField
        Map<String, String> lineMap;

        @ScriptField
        String ignored;
    }

    static class Calculator {
        @ScriptFunction(name = "sum", description = "求和")
        public int sum(@ScriptParameter(name = "left", description = "左值") int left,
                       @ScriptParameter(name = "right") int right) {
            return left + right;
        }

        public int notExposed() {
            return 0;
        }
    }

    @Test
    public void shouldScanMetadataWithoutDeclarationClass() {
        ScriptMetadata metadata = ScriptMetadata.builder("manual")
                .method("manualRun")
                .returnType(String.class)
                .description("手动定义")
                .binds(Map.of("order", ManualData.class))
                .build();

        GroovyMetadata schema = GroovyMetadataScanner.scan(metadata);

        Assertions.assertEquals("manualRun", schema.getMainMethod());
        Assertions.assertEquals("String", schema.getReturnType());
        Assertions.assertEquals("手动定义", schema.getDescription());
        Assertions.assertEquals(1, schema.getBinds().size());
        Assertions.assertEquals("ManualData", schema.getBinds().get(0).getDataType());
        Assertions.assertNotNull(schema.getType("ManualData"));
        Assertions.assertEquals("手动绑定的字段", schema.getType("ManualData").getFields().get(0).getDescription());
    }

    @Test
    public void shouldRejectNullMetadata() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> GroovyMetadataScanner.scan(null));
    }

    @Test
    public void shouldOnlyExposeAnnotatedFields() {
        GroovyMetadata schema = GroovyMetadataScanner.scan(
                ScriptMetadata.builder("order").binds(Map.of("order", ManualData.class)).build());

        GroovyType type = schema.getType("ManualData");
        Assertions.assertEquals(1, type.getFields().size(), "未标注 @ScriptField 的字段不进 schema");
        Assertions.assertEquals("code", type.getFields().get(0).getName());
    }

    @Test
    public void shouldExpandNestedTypesButKeepContainersAsShape() {
        GroovyMetadata schema = GroovyMetadataScanner.scan(
                ScriptMetadata.builder("order").binds(Map.of("order", Order.class)).build());

        GroovyType order = schema.getType("Order");
        Assertions.assertNotNull(order);
        Assertions.assertEquals(4, order.getFields().size());
        Assertions.assertNotNull(schema.getType("ManualData"), "直接声明的子对象继续展开");

        GroovyField lines = order.getFields().stream()
                .filter(field -> "lines".equals(field.getName())).findFirst().orElseThrow();
        Assertions.assertEquals("List", lines.getDataType(), "容器只表达形状，不展开内部字段");
        GroovyField lineMap = order.getFields().stream()
                .filter(field -> "lineMap".equals(field.getName())).findFirst().orElseThrow();
        Assertions.assertEquals("Map", lineMap.getDataType());

        // 已知限制：泛型参数在反射层被擦除，容器元素类型拿不到，OrderLine 不会进 schema
        Assertions.assertNull(schema.getType("OrderLine"));
    }

    @Test
    public void shouldExposeAnnotatedFunctionsWithParameters() {
        GroovyMetadata schema = GroovyMetadataScanner.scan(
                ScriptMetadata.builder("calc").binds(Map.of("calculator", Calculator.class)).build());

        GroovyType type = schema.getType("Calculator");
        Assertions.assertNotNull(type);
        Assertions.assertEquals(1, type.getFunctions().size(), "未标注 @ScriptFunction 的方法不进 schema");

        Assertions.assertEquals("sum", type.getFunctions().get(0).getName());
        Assertions.assertEquals("求和", type.getFunctions().get(0).getDescription());
        Assertions.assertEquals(2, type.getFunctions().get(0).getParameters().size());
        Assertions.assertEquals("left", type.getFunctions().get(0).getParameters().get(0).getName());
        Assertions.assertEquals("左值", type.getFunctions().get(0).getParameters().get(0).getDescription());
        Assertions.assertEquals("int", type.getFunctions().get(0).getReturnType());
    }

    @Test
    public void shouldNotExpandJdkTypes() {
        GroovyMetadata schema = GroovyMetadataScanner.scan(
                ScriptMetadata.builder("plain").binds(Map.of("name", String.class)).build());

        Assertions.assertEquals("String", schema.getBinds().get(0).getDataType());
        Assertions.assertNull(schema.getType("String"), "JDK 类型不展开");
    }

    @Test
    public void shouldStopOnCircularReference() {
        GroovyMetadata schema = GroovyMetadataScanner.scan(
                ScriptMetadata.builder("tree").binds(Map.of("node", Node.class)).build());

        Assertions.assertNotNull(schema.getType("Node"));
        Assertions.assertNotNull(schema.getType("Node"), "环形引用不会无限递归");
    }

    static class Node {
        @ScriptField
        Node parent;

        @ScriptField
        Node child;
    }
}
