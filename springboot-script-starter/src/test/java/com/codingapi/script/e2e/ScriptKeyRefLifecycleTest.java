package com.codingapi.script.e2e;

import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.convert.ScriptKeyRefConverter;
import com.codingapi.script.domain.Order;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.repository.OrderRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

/**
 * 零改动路径：仓储、服务、实体都不写一行脚本相关代码，脚本照样落库/更新/删除
 */
@SpringBootTest
public class ScriptKeyRefLifecycleTest {

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Order newOrder(String name, String content) {
        Order order = new Order();
        order.setName(name);
        order.setScript(ScriptKeyRef.of(content));
        return order;
    }

    private int scriptRows() {
        Integer count = jdbcTemplate.queryForObject("select count(*) from t_script_key", Integer.class);
        return count == null ? 0 : count;
    }

    private Map<String, Object> scriptRow(String key) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "select id, meta_type, content, update_time from t_script_key where id = ?", key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String scriptContent(String key) {
        List<String> rows = jdbcTemplate.queryForList(
                "select content from t_script_key where id = ?", String.class, key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Test
    public void create_shouldAssignKeyAndWriteScript() {
        int before = scriptRows();

        Order order = newOrder("create", "println 'create'");
        orderRepository.save(order);

        Assertions.assertNotNull(order.getScript().key(), "保存后应回填 key");
        Assertions.assertEquals(before + 1, scriptRows(), "应新增一行脚本");

        Map<String, Object> row = scriptRow(order.getScript().key());
        Assertions.assertNotNull(row);
        Assertions.assertEquals("order", row.get("meta_type"), "type 来自实体字段上的 @GroovyScript");
        Assertions.assertEquals("println 'create'", scriptContent(order.getScript().key()));
    }

    @Test
    public void update_shouldReuseKeyAndOverwriteRow() {
        Order order = newOrder("update", "println 1");
        orderRepository.save(order);
        String key = order.getScript().key();
        long rows = scriptRows();
        Object updateTime = scriptRow(key).get("update_time");

        Order loaded = orderRepository.getById(order.getId());
        Assertions.assertEquals(key, loaded.getScript().key(), "读取时应带回历史 key");

        loaded.setScript(loaded.getScript().change("println 2"));
        orderRepository.save(loaded);

        Assertions.assertEquals(key, loaded.getScript().key(), "更新不应更换 key");
        Assertions.assertEquals(rows, scriptRows(), "更新不应新增脚本行");
        Assertions.assertEquals("println 2", scriptContent(key), "正文应被覆盖");
        Assertions.assertNotEquals(updateTime, scriptRow(key).get("update_time"), "每次保存都写一遍");

        Order reloaded = orderRepository.getById(order.getId());
        Assertions.assertEquals("println 2", reloaded.getScript().content());
        Assertions.assertEquals(key, reloaded.getScript().key());
    }

    @Test
    public void saveTwice_shouldKeepSingleKey() {
        int before = scriptRows();
        Order order = newOrder("twice", "println 1");
        orderRepository.save(order);
        String key = order.getScript().key();

        orderRepository.save(order);

        Assertions.assertEquals(key, order.getScript().key(), "同一对象两次保存不应更换 key");
        Assertions.assertEquals(before + 1, scriptRows());
    }

    @Test
    public void delete_shouldRemoveScript() {
        Order order = newOrder("delete", "println 1");
        orderRepository.save(order);
        String key = order.getScript().key();
        Assertions.assertNotNull(scriptRow(key));

        orderRepository.delete(order);

        Assertions.assertNull(scriptRow(key), "删除业务对象应连带删除脚本");
    }

    @Test
    public void missingScript_shouldDegradeToEmptyContent() {
        Order order = newOrder("missing", "println 1");
        orderRepository.save(order);
        String key = order.getScript().key();

        // 用框架的删除而不是裸 SQL：裸改库不会触发缓存失效，读到旧正文属于缓存语义而非缺陷
        ScriptKeyRefContext.getInstance().delete(key);

        Order loaded = orderRepository.getById(order.getId());
        Assertions.assertEquals(key, loaded.getScript().key(), "key 失效仍应保留，避免保存时再生成新 key");
        Assertions.assertEquals("", loaded.getScript().content(), "正文降级为空串，不抛异常");
    }

    @Test
    public void unboundKey_shouldFailFast() {
        ScriptKeyRefConverter converter = new ScriptKeyRefConverter();
        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> converter.convertToDatabaseColumn(ScriptKeyRef.of("println 1")));
        Assertions.assertTrue(exception.getMessage().contains("尚未持久化"));
    }
}
