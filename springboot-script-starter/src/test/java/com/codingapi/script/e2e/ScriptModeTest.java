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
 * 三种模式在同一张表上共存，并逐字段分流：
 * <ul>
 *     <li>KEY：{@code String} 值是 key，框架不碰脚本表；</li>
 *     <li>REF：{@code ScriptKeyRef} 值对象携带正文与 key，保存时直接搬运；</li>
 *     <li>CONTENT：{@code String} 值是正文，框架回写 key，更新时复用同一行的历史 key。</li>
 * </ul>
 * 核心断言是「行为分流 + key 稳定」：CONTENT 字段重复保存不能换 key，KEY 字段完全不影响脚本表。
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

    private String dbRefScriptColumn(long id) {
        List<String> rows = jdbcTemplate.queryForList(
                "select ref_script from t_legacy_order where id = ?", String.class, id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String dbBodyScriptColumn(long id) {
        List<String> rows = jdbcTemplate.queryForList(
                "select body_script from t_legacy_order where id = ?", String.class, id);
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
    public void refMode_shouldWriteScriptRowAndBackfillKey() {
        int before = scriptRows();

        LegacyOrder order = new LegacyOrder();
        order.setName("ref");
        order.setRefScript(ScriptKeyRef.of("println 'ref'"));
        legacyOrderRepository.save(order);

        Assertions.assertEquals(before + 1, scriptRows(), "REF 模式应新增一行脚本");
        Assertions.assertNotNull(order.getRefScript().key(), "保存后应回填 key");
        Assertions.assertEquals("println 'ref'", scriptContent(order.getRefScript().key()));
        Assertions.assertEquals(order.getRefScript().key(), dbRefScriptColumn(order.getId()),
                "REF 字段在库里仍然存 key");
    }

    @Test
    public void contentMode_shouldWriteKeyToColumnAndBodyToScriptRow() {
        int before = scriptRows();

        LegacyOrder order = new LegacyOrder();
        order.setName("content");
        order.setBodyScript("println 'content'");
        legacyOrderRepository.save(order);

        Assertions.assertEquals(before + 1, scriptRows(), "CONTENT 模式应新增一行脚本");
        String key = dbBodyScriptColumn(order.getId());
        Assertions.assertNotNull(key, "CONTENT 模式的列里必须是 key");
        Assertions.assertNotEquals("println 'content'", key, "列里不能是正文");
        Assertions.assertEquals("println 'content'", scriptContent(key), "正文应落在脚本表");
    }

    @Test
    public void contentMode_reloadShouldReturnBodyNotKey() {
        LegacyOrder order = new LegacyOrder();
        order.setName("content-reload");
        order.setBodyScript("println 'reload'");
        legacyOrderRepository.save(order);

        LegacyOrder loaded = legacyOrderRepository.getById(order.getId());

        Assertions.assertEquals("println 'reload'", loaded.getBodyScript(), "实体上拿到的必须是正文");
    }

    @Test
    public void contentMode_updateShouldReuseHistoryKey() {
        LegacyOrder order = new LegacyOrder();
        order.setName("content-update");
        order.setBodyScript("println 1");
        legacyOrderRepository.save(order);
        String key = dbBodyScriptColumn(order.getId());
        int rows = scriptRows();

        order.setBodyScript("println 2");
        legacyOrderRepository.save(order);

        Assertions.assertEquals(key, dbBodyScriptColumn(order.getId()), "更新不应更换 key");
        Assertions.assertEquals("println 2", scriptContent(key), "正文应被覆盖");
        Assertions.assertEquals(rows, scriptRows(), "更新不应新增脚本行");

        LegacyOrder reloaded = legacyOrderRepository.getById(order.getId());
        Assertions.assertEquals("println 2", reloaded.getBodyScript());
    }

    @Test
    public void contentMode_clearingBodyShouldRemoveScript() {
        LegacyOrder order = new LegacyOrder();
        order.setName("content-clear");
        order.setBodyScript("println 1");
        legacyOrderRepository.save(order);
        String key = dbBodyScriptColumn(order.getId());
        Assertions.assertTrue(scriptExists(key));

        order.setBodyScript(null);
        legacyOrderRepository.save(order);

        Assertions.assertNull(dbBodyScriptColumn(order.getId()), "清空正文后列也要清空");
        Assertions.assertFalse(scriptExists(key), "清空正文等于解除绑定，脚本一并删除");
    }

    @Test
    public void contentMode_recreatingScriptShouldKeepSameKey() {
        LegacyOrder order = new LegacyOrder();
        order.setName("content-recreate");
        order.setBodyScript("println 1");
        legacyOrderRepository.save(order);
        String key = dbBodyScriptColumn(order.getId());

        // 模拟脚本行被巡检/人工清掉：再保存时按原 key 重建，业务侧记着的 key 不失效
        ScriptKeyRefContext.getInstance().delete(key);
        order.setBodyScript("println 2");
        legacyOrderRepository.save(order);

        Assertions.assertEquals(key, dbBodyScriptColumn(order.getId()), "仍应使用原 key");
        Assertions.assertEquals("println 2", scriptContent(key), "脚本行应按原 key 重建");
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
    public void refMode_shouldExecuteByFieldValue() {
        LegacyOrder order = new LegacyOrder();
        order.setName("ref-execute");
        order.setRefScript(ScriptKeyRef.of("def execute(String name) { return 'hello ' + name }"));
        legacyOrderRepository.save(order);

        Assertions.assertEquals("hello lorne",
                scriptGateway.invokeField("order", order.getRefScript(), null, "lorne"));
    }

    @Test
    public void contentMode_shouldExecuteByBody() {
        LegacyOrder order = new LegacyOrder();
        order.setName("content-execute");
        order.setBodyScript("def execute(String name) { return 'body ' + name }");
        legacyOrderRepository.save(order);

        Assertions.assertEquals("body lorne",
                scriptGateway.invoke("order", order.getBodyScript(), null, "lorne"));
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
    public void refMode_deleteShouldRemoveScript() {
        LegacyOrder order = new LegacyOrder();
        order.setName("ref-delete");
        order.setRefScript(ScriptKeyRef.of("println 2"));
        legacyOrderRepository.save(order);
        String key = order.getRefScript().key();

        legacyOrderRepository.delete(order);

        Assertions.assertFalse(scriptExists(key), "REF 模式从属于聚合，删除业务对象应级联删除脚本");
    }

    @Test
    public void contentMode_deleteShouldRemoveScript() {
        LegacyOrder order = new LegacyOrder();
        order.setName("content-delete");
        order.setBodyScript("println 3");
        legacyOrderRepository.save(order);
        String key = dbBodyScriptColumn(order.getId());

        legacyOrderRepository.delete(order);

        Assertions.assertFalse(scriptExists(key), "CONTENT 模式同样级联删除脚本");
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
