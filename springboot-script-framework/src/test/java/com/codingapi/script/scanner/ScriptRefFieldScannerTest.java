package com.codingapi.script.scanner;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.domain.ScriptKeyRef;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Field;
import java.util.List;

/**
 * 扫描器：父类型字段、子对象、集合元素、环形引用、三模字段识别
 */
public class ScriptRefFieldScannerTest {

    static class Base {
        @GroovyScript(type = "base", mode = ScriptMode.REF)
        ScriptKeyRef baseScript;
    }

    static class Order extends Base {
        @GroovyScript(type = "order", mode = ScriptMode.REF)
        ScriptKeyRef script;
        Line line;
    }

    static class Line {
        @GroovyScript(type = "line", mode = ScriptMode.REF)
        ScriptKeyRef note;
        Order order;          // 反向引用，制造环形
    }

    static class Aggregate {
        @GroovyScript(type = "aggregate", mode = ScriptMode.REF)
        ScriptKeyRef script;
        Line line;
        List<Line> lines;
    }

    static class Unannotated {
        ScriptKeyRef script;
    }

    /**
     * 三模混用：同一个对象里 KEY / CONTENT / REF 字段共存
     */
    static class Mixed {
        @GroovyScript(type = "legacy")
        String keyScript;

        @GroovyScript(type = "order", mode = ScriptMode.CONTENT)
        String bodyScript;

        @GroovyScript(type = "order", mode = ScriptMode.REF)
        ScriptKeyRef refScript;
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
     * CONTENT 模式声明在字符串上：合法，值就是正文
     */
    static class ContentModeOnString {
        @GroovyScript(mode = ScriptMode.CONTENT)
        String script;
    }

    /**
     * REF 模式声明在字符串上，值对象才能携带 key
     */
    static class RefModeOnString {
        @GroovyScript(mode = ScriptMode.REF)
        String script;
    }

    /**
     * 值对象字段上只写了 type、省略 mode：注解默认值是 KEY，与类型冲突
     * <p>
     * 这正是「取消自动推断」带来的唯一写法限制，失败信息必须能指路。
     */
    static class TypeOnlyOnRef {
        @GroovyScript(type = "order")
        ScriptKeyRef script;
    }

    static class Plain {
        private String name;
    }

    /**
     * 空值字段：普通扫描会跳过，批量存储需要看见它们的声明模式
     */
    static class EmptyMixed {
        @GroovyScript(type = "legacy")
        String keyScript;

        @GroovyScript(type = "body", mode = ScriptMode.CONTENT)
        String bodyScript;

        @GroovyScript(type = "ref", mode = ScriptMode.REF)
        ScriptKeyRef refScript;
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
    public void scan_shouldRecognizeThreeModesInOneObject() {
        Mixed target = new Mixed();
        target.keyScript = "legacy-key";
        target.bodyScript = "println 'body'";
        target.refScript = ScriptKeyRef.of("println 'ref'");

        List<ScriptRefField> fields = ScriptRefFieldScanner.scan(target);

        Assertions.assertEquals(3, fields.size());

        ScriptRefField keyField = fields.stream()
                .filter(ScriptRefField::isKeyMode).findFirst().orElseThrow();
        Assertions.assertEquals("legacy-key", keyField.key());
        Assertions.assertNull(keyField.ref());
        Assertions.assertNull(keyField.content());
        Assertions.assertEquals("legacy", keyField.metaType());

        ScriptRefField contentField = fields.stream()
                .filter(ScriptRefField::isContentMode).findFirst().orElseThrow();
        Assertions.assertEquals("println 'body'", contentField.content());
        Assertions.assertNull(contentField.key());
        Assertions.assertNull(contentField.ref());
        Assertions.assertEquals("order", contentField.metaType());

        ScriptRefField refField = fields.stream()
                .filter(ScriptRefField::isRefMode).findFirst().orElseThrow();
        Assertions.assertEquals("println 'ref'", refField.ref().content());
        Assertions.assertNull(refField.key());
        Assertions.assertNull(refField.content());
        Assertions.assertEquals("order", refField.metaType());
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
    public void scan_shouldSupportContentModeOnString() {
        ContentModeOnString target = new ContentModeOnString();
        target.script = "println 1";

        List<ScriptRefField> fields = ScriptRefFieldScanner.scan(target);

        Assertions.assertEquals(1, fields.size());
        Assertions.assertTrue(fields.get(0).isContentMode());
        Assertions.assertEquals(ScriptMode.CONTENT, fields.get(0).mode());
        Assertions.assertEquals("println 1", fields.get(0).content());
    }

    @Test
    public void scan_shouldFailFastOnRefModeWithStringType() {
        RefModeOnString target = new RefModeOnString();
        target.script = "println 1";

        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> ScriptRefFieldScanner.scan(target));
        Assertions.assertTrue(exception.getMessage().contains("必须是 ScriptKeyRef"));
    }

    /**
     * 值对象字段省略 mode：默认 KEY 与类型冲突，且提示里要给出「怎么写才对」
     */
    @Test
    public void scan_shouldFailFastOnValueObjectWithoutMode() {
        TypeOnlyOnRef target = new TypeOnlyOnRef();
        target.script = ScriptKeyRef.of("println 1");

        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> ScriptRefFieldScanner.scan(target));
        Assertions.assertTrue(exception.getMessage().contains("必须是 String"));
        Assertions.assertTrue(exception.getMessage().contains("mode = ScriptMode.REF"));
    }

    /**
     * 不写注解的值对象字段按类型推断为 REF（唯一保留的推断场景）
     */
    @Test
    public void resolveMode_shouldInferRefForUnannotatedValueObject() {
        Field field = ReflectionUtils.findField(Unannotated.class, "script");

        Assertions.assertNotNull(field);
        Assertions.assertEquals(ScriptMode.REF, ScriptRefFieldScanner.resolveMode(field));
    }

    /**
     * String 字段不写 mode 时默认 KEY：不会因为「类型是 String」就猜成 CONTENT
     */
    @Test
    public void resolveMode_shouldDefaultToStringKey() {
        Field field = ReflectionUtils.findField(Mixed.class, "keyScript");

        Assertions.assertNotNull(field);
        Assertions.assertEquals(ScriptMode.KEY, ScriptRefFieldScanner.resolveMode(field));
    }

    /**
     * 普通扫描跳过空值；scanIncludingEmpty 保留空值并带出声明模式
     */
    @Test
    public void scanIncludingEmpty_shouldKeepEmptyFieldsAndModes() {
        EmptyMixed target = new EmptyMixed();

        Assertions.assertTrue(ScriptRefFieldScanner.scan(target).isEmpty());
        List<ScriptRefField> fields = ScriptRefFieldScanner.scanIncludingEmpty(target);

        Assertions.assertEquals(3, fields.size());
        Assertions.assertTrue(fields.stream().anyMatch(ScriptRefField::isKeyMode));
        Assertions.assertTrue(fields.stream().anyMatch(ScriptRefField::isContentMode));
        Assertions.assertTrue(fields.stream().anyMatch(ScriptRefField::isRefMode));
        Assertions.assertTrue(fields.stream().allMatch(field -> field.rawValue() == null));
        Assertions.assertTrue(fields.stream().anyMatch(field -> "legacy".equals(field.metaType())));
        Assertions.assertTrue(fields.stream().anyMatch(field -> "body".equals(field.metaType())));
        Assertions.assertTrue(fields.stream().anyMatch(field -> "ref".equals(field.metaType())));
    }

    /**
     * 非空字段在 scanIncludingEmpty 下仍然只出现一次
     */
    @Test
    public void scanIncludingEmpty_shouldCollectNonNullFieldsOnce() {
        Mixed target = new Mixed();
        target.keyScript = "legacy-key";
        target.bodyScript = "println 'body'";
        target.refScript = ScriptKeyRef.of("println 'ref'");

        List<ScriptRefField> fields = ScriptRefFieldScanner.scanIncludingEmpty(target);

        Assertions.assertEquals(3, fields.size());
    }
}
