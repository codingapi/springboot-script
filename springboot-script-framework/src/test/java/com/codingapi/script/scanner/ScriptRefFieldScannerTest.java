package com.codingapi.script.scanner;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.domain.ScriptKeyRef;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * 扫描器：父类型字段、子对象、集合元素、环形引用、双模字段识别
 */
public class ScriptRefFieldScannerTest {

    static class Base {
        @GroovyScript(type = "base")
        ScriptKeyRef baseScript;
    }

    static class Order extends Base {
        @GroovyScript(type = "order")
        ScriptKeyRef script;
        Line line;
    }

    static class Line {
        @GroovyScript(type = "line")
        ScriptKeyRef note;
        Order order;          // 反向引用，制造环形
    }

    static class Aggregate {
        @GroovyScript(type = "aggregate")
        ScriptKeyRef script;
        Line line;
        List<Line> lines;
    }

    static class Unannotated {
        ScriptKeyRef script;
    }

    /**
     * 双模混用：同一个对象里 KEY 与 CONTENT 字段共存
     */
    static class Mixed {
        @GroovyScript(type = "legacy")
        String keyScript;

        @GroovyScript(type = "order")
        ScriptKeyRef contentScript;
    }

    /**
     * 显式声明 KEY 模式
     */
    static class ExplicitKey {
        @GroovyScript(type = "legacy", mode = ScriptMode.KEY)
        String script;
    }

    /**
     * 普通字符串字段，没有注解，不能被当成脚本
     */
    static class PlainString {
        String script;
    }

    /**
     * 注解打在不受支持的类型上
     */
    static class UnsupportedType {
        @GroovyScript(type = "bad")
        Integer script;
    }

    /**
     * KEY 模式声明在值对象上，意图与类型冲突
     */
    static class KeyModeOnRef {
        @GroovyScript(mode = ScriptMode.KEY)
        ScriptKeyRef script;
    }

    /**
     * CONTENT 模式声明在字符串上，值对象才能携带 key
     */
    static class ContentModeOnString {
        @GroovyScript(mode = ScriptMode.CONTENT)
        String script;
    }

    static class Plain {
        private String name;
    }

    @Test
    public void scan_shouldFindSuperclassField() {
        Order order = new Order();
        order.baseScript = ScriptKeyRef.of("base");
        order.script = ScriptKeyRef.of("order");

        List<ScriptRefField> fields = ScriptRefFieldScanner.scan(order);

        Assertions.assertEquals(2, fields.size());
        Assertions.assertTrue(fields.stream().anyMatch(f -> "base".equals(f.metaType())));
        Assertions.assertTrue(fields.stream().anyMatch(f -> "order".equals(f.metaType())));
    }

    @Test
    public void scan_shouldFindNestedAndTerminateOnCycle() {
        Order order = new Order();
        order.script = ScriptKeyRef.of("order");

        Line line = new Line();
        line.note = ScriptKeyRef.of("line");
        line.order = order;               // 环形：line -> order -> line
        order.line = line;

        List<ScriptRefField> fields = ScriptRefFieldScanner.scan(order);

        // 两个脚本，且不会因为 order <-> line 互相引用而无限递归
        Assertions.assertEquals(2, fields.size());
        Assertions.assertTrue(fields.stream().anyMatch(f -> "line".equals(f.metaType())));
    }

    @Test
    public void scan_shouldFindCollectionElements() {
        Aggregate aggregate = new Aggregate();
        aggregate.script = ScriptKeyRef.of("aggregate");

        Line first = new Line();
        first.note = ScriptKeyRef.of("first");
        Line second = new Line();
        second.note = ScriptKeyRef.of("second");
        aggregate.lines = List.of(first, second);

        List<ScriptRefField> fields = ScriptRefFieldScanner.scan(aggregate);

        Assertions.assertEquals(3, fields.size());
    }

    @Test
    public void scanShallow_shouldNotEnterChildren() {
        Aggregate aggregate = new Aggregate();
        aggregate.script = ScriptKeyRef.of("aggregate");
        Line line = new Line();
        line.note = ScriptKeyRef.of("line");
        aggregate.line = line;

        Assertions.assertEquals(1, ScriptRefFieldScanner.scanShallow(aggregate).size());
    }

    @Test
    public void scan_shouldCollectUnannotatedFieldWithNullType() {
        Unannotated target = new Unannotated();
        target.script = ScriptKeyRef.of("x");

        List<ScriptRefField> fields = ScriptRefFieldScanner.scan(target);

        Assertions.assertEquals(1, fields.size());
        Assertions.assertNull(fields.get(0).metaType());
        Assertions.assertFalse(fields.get(0).hasMetaType());
        Assertions.assertTrue(ScriptRefFieldScanner.hasScriptField(Unannotated.class));
        Assertions.assertFalse(ScriptRefFieldScanner.hasScriptField(Plain.class));
    }

    @Test
    public void scan_shouldSkipNullField() {
        Order order = new Order();
        order.script = ScriptKeyRef.of("order");

        Assertions.assertEquals(1, ScriptRefFieldScanner.scan(order).size());
    }

    @Test
    public void scan_shouldRecognizeKeyAndContentModeInOneObject() {
        Mixed target = new Mixed();
        target.keyScript = "legacy-key";
        target.contentScript = ScriptKeyRef.of("println 1");

        List<ScriptRefField> fields = ScriptRefFieldScanner.scan(target);

        Assertions.assertEquals(2, fields.size());

        ScriptRefField keyField = fields.stream()
                .filter(ScriptRefField::isKeyMode).findFirst().orElseThrow();
        Assertions.assertEquals("legacy-key", keyField.key());
        Assertions.assertNull(keyField.ref());
        Assertions.assertEquals("legacy", keyField.metaType());

        ScriptRefField contentField = fields.stream()
                .filter(ScriptRefField::isContentMode).findFirst().orElseThrow();
        Assertions.assertEquals("println 1", contentField.ref().content());
        Assertions.assertNull(contentField.key());
        Assertions.assertEquals("order", contentField.metaType());
    }

    @Test
    public void scan_shouldSupportExplicitKeyMode() {
        ExplicitKey target = new ExplicitKey();
        target.script = "k-1";

        List<ScriptRefField> fields = ScriptRefFieldScanner.scan(target);

        Assertions.assertEquals(1, fields.size());
        Assertions.assertTrue(fields.get(0).isKeyMode());
        Assertions.assertEquals(ScriptMode.KEY, fields.get(0).mode());
    }

    @Test
    public void scan_shouldIgnorePlainStringField() {
        PlainString target = new PlainString();
        target.script = "println 1";

        Assertions.assertTrue(ScriptRefFieldScanner.scan(target).isEmpty());
        Assertions.assertFalse(ScriptRefFieldScanner.hasScriptField(PlainString.class));
    }

    @Test
    public void scan_shouldFailFastOnUnsupportedAnnotatedType() {
        UnsupportedType target = new UnsupportedType();
        target.script = 1;

        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> ScriptRefFieldScanner.scan(target));
        Assertions.assertTrue(exception.getMessage().contains("字段类型不支持"));
    }

    @Test
    public void scan_shouldFailFastOnKeyModeWithRefType() {
        KeyModeOnRef target = new KeyModeOnRef();
        target.script = ScriptKeyRef.of("x");

        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> ScriptRefFieldScanner.scan(target));
        Assertions.assertTrue(exception.getMessage().contains("必须是 String"));
    }

    @Test
    public void scan_shouldFailFastOnContentModeWithStringType() {
        ContentModeOnString target = new ContentModeOnString();
        target.script = "println 1";

        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> ScriptRefFieldScanner.scan(target));
        Assertions.assertTrue(exception.getMessage().contains("必须是 ScriptKeyRef"));
    }
}
