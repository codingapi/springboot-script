package com.codingapi.script.e2e;

import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.domain.LegacyOrder;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.domain.ScriptStatus;
import com.codingapi.script.repository.LegacyOrderRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

/**
 * 草稿机制：解决「业务对象还没保存、脚本却需要先暂存」的时序问题。
 * <p>
 * 三条核心语义：
 * <ol>
 *     <li>草稿创建时就拿到<b>最终</b> key，编辑正文、晋升都不换 key；</li>
 *     <li>业务对象一旦引用该 key（KEY 模式落库 / CONTENT 模式持久化正文），就地晋升为正式脚本；</li>
 *     <li>始终没被引用的草稿按存活时长清理，正式脚本不受影响。</li>
 * </ol>
 */
@SpringBootTest
public class ScriptDraftTest {

    @Autowired
    private LegacyOrderRepository legacyOrderRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * 读库里的状态列并解析成枚举：null / 空串按 {@link ScriptStatus#of(String)} 视为正式脚本
     */
    private ScriptStatus status(String key) {
        List<String> rows = jdbcTemplate.queryForList(
                "select status from t_script_key where id = ?", String.class, key);
        return ScriptStatus.of(rows.isEmpty() ? null : rows.get(0));
    }

    private String content(String key) {
        List<String> rows = jdbcTemplate.queryForList(
                "select content from t_script_key where id = ?", String.class, key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private boolean exists(String key) {
        return !jdbcTemplate.queryForList("select id from t_script_key where id = ?", String.class, key).isEmpty();
    }

    private void backdate(long time, String... keys) {
        for (String key : keys) {
            jdbcTemplate.update("update t_script_key set update_time = ? where id = ?", time, key);
        }
    }

    @Test
    public void draft_shouldBeStoredAsDraftWithGeneratedKey() {
        ScriptKeyRef draft = ScriptKeyRefContext.getInstance()
                .saveDraft("order", ScriptKeyRef.of("def execute() { 1 }"));

        Assertions.assertNotNull(draft.key(), "草稿创建时就应拿到最终 key");
        Assertions.assertEquals(ScriptStatus.DRAFT, status(draft.key()));
        Assertions.assertEquals("def execute() { 1 }", content(draft.key()));
    }

    @Test
    public void draft_shouldKeepDraftStatusWhenEditedAgain() {
        ScriptKeyRefContext context = ScriptKeyRefContext.getInstance();
        ScriptKeyRef draft = context.saveDraft("order", ScriptKeyRef.of("def execute() { 1 }"));

        String key = draft.key();
        context.saveDraft("order", ScriptKeyRef.of(key, "def execute() { 2 }"));

        Assertions.assertEquals(key, draft.key(), "编辑草稿不应换 key");
        Assertions.assertEquals(ScriptStatus.DRAFT, status(key), "再次保存草稿不应变成正式脚本");
        Assertions.assertEquals("def execute() { 2 }", content(key));
    }

    @Test
    public void draft_shouldBePromotedWhenReferencedByBusinessObject() {
        ScriptKeyRef draft = ScriptKeyRefContext.getInstance()
                .saveDraft("order", ScriptKeyRef.of("def execute(String name) { return 'hi ' + name }"));

        LegacyOrder order = new LegacyOrder();
        order.setName("draft-referenced");
        order.setScript(draft.key());
        legacyOrderRepository.save(order);

        Assertions.assertEquals(ScriptStatus.READY, status(draft.key()),
                "业务对象引用了草稿 key，应自动晋升为正式脚本");
        Assertions.assertEquals("def execute(String name) { return 'hi ' + name }", content(draft.key()),
                "晋升只改状态，不动正文");
    }

    @Test
    public void draft_shouldStayDraftWhenNotReferenced() {
        ScriptKeyRef draft = ScriptKeyRefContext.getInstance()
                .saveDraft("order", ScriptKeyRef.of("def execute() { 3 }"));

        LegacyOrder order = new LegacyOrder();
        order.setName("other-key");
        order.setScript("another-key-not-in-db");
        legacyOrderRepository.save(order);

        Assertions.assertEquals(ScriptStatus.DRAFT, status(draft.key()),
                "没被引用的草稿应保持草稿状态");
    }

    @Test
    public void draft_shouldBeDeletedAfterTtl_butReadyScriptKept() {
        ScriptKeyRefContext context = ScriptKeyRefContext.getInstance();
        ScriptKeyRef draft = context.saveDraft("order", ScriptKeyRef.of("def execute() { 4 }"));
        ScriptKeyRef ready = context.save("order", ScriptKeyRef.of("def execute() { 5 }"));

        backdate(System.currentTimeMillis() - 3_600_000L, draft.key(), ready.key());

        int deleted = context.deleteExpiredDrafts(60_000L);

        Assertions.assertEquals(1, deleted, "只应清理过期草稿");
        Assertions.assertFalse(exists(draft.key()), "过期草稿应被删除");
        Assertions.assertTrue(exists(ready.key()), "正式脚本不能受影响");
    }

    @Test
    public void draft_shouldNotBeDeletedWhenTtlDisabled() {
        ScriptKeyRef draft = ScriptKeyRefContext.getInstance()
                .saveDraft("order", ScriptKeyRef.of("def execute() { 6 }"));
        backdate(System.currentTimeMillis() - 3_600_000L, draft.key());

        Assertions.assertEquals(0, ScriptKeyRefContext.getInstance().deleteExpiredDrafts(0),
                "ttl<=0 表示不清理");
        Assertions.assertTrue(exists(draft.key()));
    }

    @Test
    public void refMode_shouldWriteReadyDirectly() {
        LegacyOrder order = new LegacyOrder();
        order.setName("ref-write");
        order.setRefScript(ScriptKeyRef.of("def execute() { 7 }"));
        legacyOrderRepository.save(order);

        Assertions.assertEquals(ScriptStatus.READY, status(order.getRefScript().key()),
                "REF 模式直接写正式脚本，不经过草稿");
    }

    @Test
    public void contentMode_shouldWriteReadyDirectly() {
        LegacyOrder order = new LegacyOrder();
        order.setName("content-write");
        order.setBodyScript("def execute() { 8 }");
        legacyOrderRepository.save(order);

        String key = jdbcTemplate.queryForObject(
                "select body_script from t_legacy_order where id = ?", String.class, order.getId());
        Assertions.assertEquals(ScriptStatus.READY, status(key),
                "CONTENT 模式直接写正式脚本，不经过草稿");
    }
}
