package com.codingapi.script.e2e;

import com.codingapi.script.domain.Order;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.executor.ScriptExecutor;
import com.codingapi.script.executor.ScriptGateway;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Map;

/**
 * 执行入口：元数据（方法名/返回类型）来自 type，正文来自业务字段
 */
@SpringBootTest
public class ScriptExecutionTest {

    @Autowired
    private ScriptExecutor scriptExecutor;

    @Autowired
    private ScriptGateway scriptGateway;

    @Test
    public void shouldInvokeDeclaredMethod() {
        ScriptKeyRef ref = ScriptKeyRef.of("def execute(String operator) { return 'hello ' + operator }");

        String result = scriptExecutor.invoke("order", ref, null, "lorne");

        Assertions.assertEquals("hello lorne", result);
    }

    @Test
    public void shouldResolveThroughGatewayPort() {
        Assertions.assertSame(scriptExecutor, scriptGateway);

        String result = scriptGateway.invoke("order", "def execute(String operator) { return operator }", null, "abc");

        Assertions.assertEquals("abc", result);
    }

    @Test
    public void shouldInjectBinds() {
        Order order = new Order();
        order.setName("A-1");
        ScriptKeyRef ref = ScriptKeyRef.of("def execute() { return order.getName() }");

        String name = scriptExecutor.invoke("order", ref, Map.of("order", order));

        Assertions.assertEquals("A-1", name);
    }

    @Test
    public void shouldFallbackToRunWhenMethodNotDeclared() {
        ScriptKeyRef ref = ScriptKeyRef.of("1 + 1");

        Integer value = scriptExecutor.invoke("plain-run", ref, null);

        Assertions.assertEquals(2, value);
    }

    @Test
    public void shouldFailFastWhenMetadataMissing() {
        IllegalStateException error = Assertions.assertThrows(IllegalStateException.class,
                () -> scriptExecutor.invoke("not-declared", ScriptKeyRef.of("1 + 1"), null));

        Assertions.assertTrue(error.getMessage().contains("元数据"));
    }

    /**
     * key 悬空时 load 会降级为空正文，执行必须给出明确错误而不是 Groovy 解析异常
     */
    @Test
    public void shouldFailFastWhenContentBlank() {
        IllegalStateException error = Assertions.assertThrows(IllegalStateException.class,
                () -> scriptExecutor.invoke("order", ScriptKeyRef.of("  "), null));

        Assertions.assertTrue(error.getMessage().contains("正文为空"));
    }

    @Test
    public void shouldCompileScriptForEditorValidation() {
        Assertions.assertDoesNotThrow(() -> scriptExecutor.compile("def execute() { return 1 }"));
        Assertions.assertThrows(RuntimeException.class, () -> scriptExecutor.compile("def execute( {"));
    }
}
