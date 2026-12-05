package com.codingapi.script.e2e;

import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.domain.Order;
import com.codingapi.script.domain.ScriptMetadata;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 元数据注册：启动扫描声明类 → 内存上下文 + 元数据表
 */
@SpringBootTest
public class ScriptMetadataRegistrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private ScriptMetadataContext context() {
        return ScriptMetadataContext.getInstance();
    }

    private int metadataRows(String type) {
        Integer count = jdbcTemplate.queryForObject(
                "select count(*) from t_script_metadata where type = ?", Integer.class, type);
        return count == null ? 0 : count;
    }

    private int totalRows() {
        Integer count = jdbcTemplate.queryForObject("select count(*) from t_script_metadata", Integer.class);
        return count == null ? 0 : count;
    }

    @Test
    public void shouldRegisterDeclaredMetadataOnStartup() {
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
    public void shouldPersistMetadataIntoTable() {
        Assertions.assertEquals(1, metadataRows("order"));
        Assertions.assertEquals(1, metadataRows("order-line"));
        Assertions.assertFalse(context().list().isEmpty());
    }

    @Test
    public void shouldBeIdempotentOnReRegister() {
        ScriptMetadata metadata = context().getByType("order");
        int before = totalRows();

        context().save(metadata);
        context().save(metadata);

        Assertions.assertEquals(before, totalRows());
        Assertions.assertEquals("execute", context().getByType("order").getMethod());
    }

    /**
     * 内存注册表为空时必须回源仓储，避免多实例/重启后取不到元数据
     */
    @Test
    public void shouldFallbackToRepositoryWhenMemoryCleared() {
        context().clear();

        ScriptMetadata order = context().getByType("order");
        Assertions.assertNotNull(order);
        Assertions.assertEquals("execute", order.getMethod());
        Assertions.assertEquals(Order.class, order.getBinds().get("order"));
    }

    @Test
    public void shouldReturnNullForUnknownType() {
        Assertions.assertNull(context().getByType("not-declared"));
        Assertions.assertFalse(context().exists("not-declared"));
        Assertions.assertThrows(IllegalStateException.class, () -> context().requireByType("not-declared"));
    }
}
