package com.codingapi.script.scanner;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.domain.ScriptKeyRef;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * 扫描器：父类型字段、子对象、集合元素、环形引用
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

    static class WrongType {
        @GroovyScript(type = "bad")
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
    public void scan_shouldFailFastOnAnnotatedWrongType() {
        WrongType target = new WrongType();
        target.script = "println 1";

        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> ScriptRefFieldScanner.scan(target));
        Assertions.assertTrue(exception.getMessage().contains("ScriptKeyRef"));
    }

    @Test
    public void scan_shouldSkipNullField() {
        Order order = new Order();
        order.script = ScriptKeyRef.of("order");

        Assertions.assertEquals(1, ScriptRefFieldScanner.scan(order).size());
    }
}
