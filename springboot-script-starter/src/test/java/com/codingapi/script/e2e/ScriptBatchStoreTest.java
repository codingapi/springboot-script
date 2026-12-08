package com.codingapi.script.e2e;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.store.GroovyScriptBatchStore;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * 文档型对象图的批量脚本存储：REF-only、批量落库、严格覆盖、差异删除
 */
@SpringBootTest
public class ScriptBatchStoreTest {

    static class Workflow {
        @GroovyScript(type = "workflow", mode = ScriptMode.REF)
        ScriptKeyRef entry;

        List<Node> nodes = new ArrayList<>();
    }

    static class Node {
        @GroovyScript(type = "node", mode = ScriptMode.REF)
        ScriptKeyRef condition;
    }

    static class KeyedWorkflow {
        @GroovyScript(type = "workflow", mode = ScriptMode.KEY)
        String entry;
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String key() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private String content(String key) {
        List<String> rows = jdbcTemplate.queryForList(
                "select content from t_script_key where id = ?", String.class, key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String metaType(String key) {
        List<String> rows = jdbcTemplate.queryForList(
                "select meta_type from t_script_key where id = ?", String.class, key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private boolean exists(String key) {
        return !jdbcTemplate.queryForList(
                "select id from t_script_key where id = ?", String.class, key).isEmpty();
    }

    private Node node(String content) {
        Node node = new Node();
        node.condition = ScriptKeyRef.of(content);
        return node;
    }

    @Test
    public void save_shouldPersistRefGraphAndBindKeys() {
        Workflow workflow = new Workflow();
        workflow.entry = ScriptKeyRef.of("println 'entry'");
        workflow.nodes.add(node("println 'first'"));
        workflow.nodes.add(node("println 'second'"));

        Workflow returned = GroovyScriptBatchStore.on(workflow).save();

        Assertions.assertSame(workflow, returned);
        Assertions.assertNotNull(workflow.entry.key());
        Assertions.assertEquals(2, workflow.nodes.size());
        Assertions.assertEquals("println 'entry'", content(workflow.entry.key()));
        Assertions.assertEquals("workflow", metaType(workflow.entry.key()));
        for (Node node : workflow.nodes) {
            Assertions.assertNotNull(node.condition.key());
            Assertions.assertEquals("node", metaType(node.condition.key()));
        }
        Assertions.assertNotEquals(workflow.nodes.get(0).condition.key(), workflow.nodes.get(1).condition.key());
    }

    @Test
    public void saveAll_shouldHandleMultipleGraphs() {
        Workflow first = new Workflow();
        first.entry = ScriptKeyRef.of("first");
        Workflow second = new Workflow();
        second.entry = ScriptKeyRef.of("second");

        List<Workflow> workflows = List.of(first, second);
        Collection<Workflow> returned = GroovyScriptBatchStore.saveAll(workflows);

        Assertions.assertSame(workflows, returned);
        Assertions.assertEquals("first", content(first.entry.key()));
        Assertions.assertEquals("second", content(second.entry.key()));
        Assertions.assertNotEquals(first.entry.key(), second.entry.key());
    }

    @Test
    public void replace_shouldFailWhenScriptRowMissing() {
        Workflow workflow = new Workflow();
        String missing = key();
        workflow.entry = ScriptKeyRef.of(missing, "println 'missing'");

        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> GroovyScriptBatchStore.on(workflow).replace());

        Assertions.assertTrue(exception.getMessage().contains(missing));
        Assertions.assertFalse(exists(missing), "缺失的 key 不能因为 replace 被新建");
    }

    @Test
    public void replace_shouldOverwriteContentAndKeepKey() {
        Workflow workflow = new Workflow();
        workflow.entry = ScriptKeyRef.of("println 1");
        GroovyScriptBatchStore.on(workflow).save();
        String savedKey = workflow.entry.key();

        workflow.entry = workflow.entry.change("println 2");
        GroovyScriptBatchStore.on(workflow).replace();

        Assertions.assertEquals(savedKey, workflow.entry.key());
        Assertions.assertEquals("println 2", content(savedKey));
    }

    @Test
    public void replace_shouldPreserveDraftStatus() {
        String draftKey = key();
        ScriptKeyRefContext.getInstance().saveDraft("workflow", ScriptKeyRef.of(draftKey, "old"));

        Workflow workflow = new Workflow();
        workflow.entry = ScriptKeyRef.of(draftKey, "new");
        GroovyScriptBatchStore.on(workflow).replace();

        String status = jdbcTemplate.queryForObject(
                "select status from t_script_key where id = ?", String.class, draftKey);
        Assertions.assertEquals("DRAFT", status, "replace 只改正文，不能把草稿晋升为正式脚本");
        Assertions.assertEquals("new", content(draftKey));
    }

    @Test
    public void delete_shouldRemoveOnlyPersistedRefs() {
        Workflow workflow = new Workflow();
        workflow.entry = ScriptKeyRef.of("println 'delete'");
        workflow.nodes.add(node("println 'node'"));
        GroovyScriptBatchStore.on(workflow).save();
        String entryKey = workflow.entry.key();
        String nodeKey = workflow.nodes.get(0).condition.key();
        workflow.nodes.add(node("not saved yet"));

        int deleted = GroovyScriptBatchStore.on(workflow).delete();

        Assertions.assertEquals(2, deleted);
        Assertions.assertFalse(exists(entryKey));
        Assertions.assertFalse(exists(nodeKey));
    }

    @Test
    public void sync_shouldKeepKeysStillReferencedByCurrent() {
        String keep = key();
        String moved = key();

        Workflow previous = new Workflow();
        previous.entry = ScriptKeyRef.of(keep, "old");
        previous.nodes.add(newNode(moved, "old node"));

        Workflow current = new Workflow();
        current.entry = ScriptKeyRef.of(keep, "new");
        current.nodes.add(newNode(moved, "kept but moved"));
        current.nodes.add(node("brand new"));
        GroovyScriptBatchStore.on(previous).save();

        GroovyScriptBatchStore.on(current).sync(previous);

        Assertions.assertEquals("new", content(keep), "两边都有的 key 应被覆盖而不是删除");
        Assertions.assertEquals("kept but moved", content(moved), "当前图仍引用的 key 不能删");
        Assertions.assertNotNull(current.nodes.get(1).condition.key(), "新节点应回填 key");
        Assertions.assertNotNull(content(current.nodes.get(1).condition.key()));
    }

    @Test
    public void sync_shouldRemoveKeyMissingFromCurrent() {
        String removed = key();

        Workflow previous = new Workflow();
        previous.nodes.add(newNode(removed, "old"));
        GroovyScriptBatchStore.on(previous).save();

        Workflow current = new Workflow();
        GroovyScriptBatchStore.on(current).sync(previous);

        Assertions.assertFalse(exists(removed), "旧图独有 key 应被删除");
    }

    @Test
    public void keyOrContentField_shouldFailFastEvenWhenNull() {
        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> GroovyScriptBatchStore.on(new KeyedWorkflow()).save());

        Assertions.assertTrue(exception.getMessage().contains("REF 模式"));
    }

    @Test
    public void deleteByKeys_shouldDeleteExplicitly() {
        Workflow workflow = new Workflow();
        workflow.entry = ScriptKeyRef.of("println 'explicit'");
        GroovyScriptBatchStore.on(workflow).save();
        String savedKey = workflow.entry.key();

        int deleted = GroovyScriptBatchStore.deleteByKeys(List.of(savedKey, savedKey, " "));

        Assertions.assertEquals(1, deleted);
        Assertions.assertFalse(exists(savedKey));
    }

    private Node newNode(String scriptKey, String content) {
        Node node = new Node();
        node.condition = ScriptKeyRef.of(scriptKey, content);
        return node;
    }
}