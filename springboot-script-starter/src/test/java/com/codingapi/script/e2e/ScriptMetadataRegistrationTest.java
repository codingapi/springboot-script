package com.codingapi.script.e2e;

import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.domain.Order;
import com.codingapi.script.domain.ScriptMetadata;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 元数据注册：启动时收集 provider → 内存上下文（不落库）
 */
@SpringBootTest
public class ScriptMetadataRegistrationTest {

    private ScriptMetadataContext context() {
        return ScriptMetadataContext.getInstance();
    }

    @Test
    public void shouldRegisterProvidedMetadataOnStartup() {
        ScriptMetadata order = context().getByType("order");
        Assertions.assertNotNull(order);
        Assertions.assertEquals("execute", order.getMethod());
        Assertions.assertEquals(String.class, order.getReturnType());
        Assertions.assertEquals("订单脚本", order.getDescription());
        Assertions.assertEquals(Order.class, order.getBinds().get("order"));
        Assertions.assertEquals(String.class, order.getRequests().get("operator"));

        ScriptMetadata line = context().getByType("order-line");
        Assertions.assertNotNull(line);
        Assertions.assertEquals("notify", line.getMethod());
        Assertions.assertNull(line.getReturnType());
    }

    @Test
    public void shouldRegisterEveryProvidedType() {
        Assertions.assertNotNull(context().getByType("plain-run"), "只声明类型、不声明主函数的也要注册");
        Assertions.assertFalse(context().list().isEmpty());
    }

    @Test
    public void shouldBeIdempotentOnReRegister() {
        ScriptMetadata metadata = context().getByType("order");
        int before = context().list().size();

        context().register(metadata);
        context().register(metadata);

        Assertions.assertEquals(before, context().list().size());
        Assertions.assertEquals("execute", context().getByType("order").getMethod());
    }

    @Test
    public void shouldReturnNullForUnknownType() {
        Assertions.assertNull(context().getByType("not-declared"));
        Assertions.assertFalse(context().exists("not-declared"));
        Assertions.assertThrows(IllegalStateException.class, () -> context().requireByType("not-declared"));
    }
}
