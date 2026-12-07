package com.codingapi.script.scanner;

import com.codingapi.script.annotation.ScriptBind;
import com.codingapi.script.annotation.ScriptRequest;
import com.codingapi.script.annotation.ScriptType;
import com.codingapi.script.domain.ScriptMetadata;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 元数据声明扫描：类型声明 → 元数据
 */
public class ScriptMetadataScannerTest {

    static class BaseDeclaration {
        @ScriptBind("tenant")
        String tenant;
    }

    @ScriptType(type = "order", method = "execute", returnType = String.class, description = "订单脚本")
    static class OrderDeclaration extends BaseDeclaration {
        @ScriptBind
        Object order;
        @ScriptRequest("amount")
        Object amount;
        @ScriptRequest
        Object operator;
    }

    @ScriptType(type = "blank-method")
    static class BlankMethodDeclaration {
    }

    @ScriptType(type = "")
    static class NoTypeDeclaration {
        @ScriptBind
        Object order;
    }

    @ScriptType(type = "duplicate")
    static class DuplicateDeclaration {
        @ScriptBind("same")
        Object first;
        @ScriptBind("same")
        Object second;
    }

    @ScriptType(type = "conflict")
    static class ConflictDeclaration {
        @ScriptBind
        @ScriptRequest
        Object both;
    }

    @Test
    public void scan_shouldCollectDeclaration() {
        ScriptMetadata metadata = ScriptMetadataScanner.scan(OrderDeclaration.class);

        Assertions.assertEquals("order", metadata.getType());
        Assertions.assertEquals("execute", metadata.getMethod());
        Assertions.assertEquals(String.class, metadata.getReturnType());
        Assertions.assertEquals("订单脚本", metadata.getDescription());

        Map<String, Class<?>> binds = metadata.getBinds();
        Assertions.assertNotNull(binds);
        // 父类字段在前、按声明顺序
        Assertions.assertEquals(List.of("tenant", "order"), new ArrayList<>(binds.keySet()));
        Assertions.assertEquals(String.class, binds.get("tenant"));

        Map<String, Class<?>> requests = metadata.getRequests();
        Assertions.assertNotNull(requests);
        Assertions.assertEquals(List.of("amount", "operator"), new ArrayList<>(requests.keySet()));
    }

    @Test
    public void scan_shouldKeepMethodAndReturnTypeNullable() {
        ScriptMetadata metadata = ScriptMetadataScanner.scan(BlankMethodDeclaration.class);

        Assertions.assertEquals("blank-method", metadata.getType());
        Assertions.assertNull(metadata.getMethod());
        Assertions.assertNull(metadata.getReturnType());
        Assertions.assertNull(metadata.getBinds());
        Assertions.assertNull(metadata.getRequests());
    }

    @Test
    public void isDeclaration_shouldIgnoreBlankType() {
        Assertions.assertTrue(ScriptMetadataScanner.isDeclaration(OrderDeclaration.class));
        Assertions.assertFalse(ScriptMetadataScanner.isDeclaration(NoTypeDeclaration.class));
        Assertions.assertFalse(ScriptMetadataScanner.isDeclaration(String.class));
        Assertions.assertFalse(ScriptMetadataScanner.isDeclaration(null));
    }

    @Test
    public void scan_shouldFailFastWhenTypeMissing() {
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> ScriptMetadataScanner.scan(NoTypeDeclaration.class));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> ScriptMetadataScanner.scan(String.class));
    }

    @Test
    public void scan_shouldFailFastOnDuplicateName() {
        IllegalArgumentException error = Assertions.assertThrows(IllegalArgumentException.class,
                () -> ScriptMetadataScanner.scan(DuplicateDeclaration.class));
        Assertions.assertTrue(error.getMessage().contains("same"));
    }

    @Test
    public void scan_shouldFailFastOnConflictingAnnotation() {
        IllegalArgumentException error = Assertions.assertThrows(IllegalArgumentException.class,
                () -> ScriptMetadataScanner.scan(ConflictDeclaration.class));
        Assertions.assertTrue(error.getMessage().contains("both"));
    }
}
