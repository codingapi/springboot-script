package com.codingapi.script.e2e;

import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.domain.LegacyOrder;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.executor.ScriptGateway;
import com.codingapi.script.repository.LegacyOrderRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.UUID;

/**
 * 双模字段：KEY（String，值为 key）与 CONTENT（ScriptKeyRef，值为正文）逐字段共存。
 * <p>
 * 核心断言是「行为分流」：CONTENT 会影响脚本表，KEY 完全不影响，
 * 这样存量字段可以保持原样，新字段逐步切到 CONTENT。
 */
@SpringBootTest
public class ScriptModeTest {

    @Autowired
    private LegacyOrderRepository legacyOrderRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ScriptGateway scriptGateway;

    private int scriptRows() {
        Integer count = jdbcTemplate.queryForObject("select count(*) from t_script_key", Integer.class);
        return count == null ? 0 : count;
    }

    private String dbScriptColumn(long id) {
        List<String> rows = jdbcTemplate.queryForList(
                "select script from t_legacy_order where id = ?", String.class, id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String dbContentScriptColumn(long id) {
        List<String> rows = jdbcTemplate.queryForList(
                "select content_script from t_legacy_order where id = ?", String.class, id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String scriptContent(String key) {
        List<String> rows = jdbcTemplate.queryForList(
                "select content from t_script_key where id = ?", String.class, key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private boolean scriptExists(String key) {
        return !jdbcTemplate.queryForList(
                "select id from t_script_key where id = ?", String.class, key).isEmpty();
    }

    private String rootMessage(Throwable error) {
        StringBuilder builder = new StringBuilder();
        Throwable current = error;
        while (current != null) {
            builder.append(current.getMessage()).append(" | ");
            current = current.getCause();
        }
        return builder.toString();
    }

    @Test
    public void keyMode_shouldNotWriteScriptRow() {
        int before = scriptRows();

        LegacyOrder order = new LegacyOrder();
        order.setName("legacy");
        order.setScript("legacy-key-not-in-db");
        legacyOrderRepository.save(order);

        Assertions.assertEquals(before, scriptRows(), "KEY 模式不应新建脚本行");
        Assertions.assertEquals("legacy-key-not-in-db", dbScriptColumn(order.getId()),
                "KEY 模式的字段值应原样落库");
    }

    @Test
    public void contentMode_shouldWriteScriptRowAndBackfillKey() {
        int before = scriptRows();

        LegacyOrder order = new LegacyOrder();
        order.setName("content");
        order.setContentScript(ScriptKeyRef.of("println 'content'"));
        legacyOrderRepository.save(order);

        Assertions.assertEquals(before + 1, scriptRows(), "CONTENT 模式应新增一行脚本");
        Assertions.assertNotNull(order.getContentScript().key(), "保存后应回填 key");
        Assertions.assertEquals("println 'content'", scriptContent(order.getContentScript().key()));
        Assertions.assertEquals(order.getContentScript().key(), dbContentScriptColumn(order.getId()),
                "CONTENT 字段在库里仍然存 key");
    }

    @Test
    public void keyMode_shouldExecuteByKeyAndByFieldValue() {
        ScriptKeyRef saved = ScriptKeyRefContext.getInstance()
                .save("order", ScriptKeyRef.of("def execute(String name) { return 'hi ' + name }"));

        LegacyOrder order = new LegacyOrder();
        order.setName("execute");
        order.setScript(saved.key());
        legacyOrderRepository.save(order);

        Assertions.assertEquals("hi lorne", scriptGateway.invokeKey("order", order.getScript(), null, "lorne"));
        Assertions.assertEquals("hi lorne", scriptGateway.invokeField("order", order.getScript(), null, "lorne"));
    }

    @Test
    public void contentMode_shouldExecuteByFieldValue() {
        LegacyOrder order = new LegacyOrder();
        order.setName("content-execute");
        order.setContentScript(ScriptKeyRef.of("def execute(String name) { return 'hello ' + name }"));
        legacyOrderRepository.save(order);

        Assertions.assertEquals("hello lorne",
                scriptGateway.invokeField("order", order.getContentScript(), null, "lorne"));
    }

    @Test
    public void keyMode_deleteShouldKeepScript() {
        ScriptKeyRef saved = ScriptKeyRefContext.getInstance()
                .save("order", ScriptKeyRef.of("println 1"));

        LegacyOrder order = new LegacyOrder();
        order.setName("key-delete");
        order.setScript(saved.key());
        legacyOrderRepository.save(order);

        legacyOrderRepository.delete(order);

        Assertions.assertTrue(scriptExists(saved.key()),
                "KEY 模式是引用语义，删除业务对象不应连带删除脚本");
    }

    @Test
    public void contentMode_deleteShouldRemoveScript() {
        LegacyOrder order = new LegacyOrder();
        order.setName("content-delete");
        order.setContentScript(ScriptKeyRef.of("println 2"));
        legacyOrderRepository.save(order);
        String key = order.getContentScript().key();

        legacyOrderRepository.delete(order);

        Assertions.assertFalse(scriptExists(key), "CONTENT 模式从属于聚合，删除业务对象应级联删除脚本");
    }

    @Test
    public void keyStrict_shouldFailFastOnMissingKey() {
        ScriptKeyRefContext context = ScriptKeyRefContext.getInstance();
        context.setKeyStrict(true);
        try {
            LegacyOrder order = new LegacyOrder();
            order.setName("strict");
            order.setScript("missing-" + UUID.randomUUID());

            RuntimeException error = Assertions.assertThrows(RuntimeException.class,
                    () -> legacyOrderRepository.save(order));
            Assertions.assertTrue(rootMessage(error).contains("KEY 模式引用的脚本不存在"),
                    "异常应说明缺失的 key, 实际: " + rootMessage(error));
        } finally {
            context.setKeyStrict(false);
        }
    }
}
