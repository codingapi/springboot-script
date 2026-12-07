package com.codingapi.script.scanner;

import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.domain.ScriptKeyRef;

import java.lang.reflect.Field;

/**
 * 被识别为脚本字段的属性及其模式信息。
 * <p>
 * 三种模式取值方式不同，因此不合并成一个字段：
 * <ul>
 *     <li>{@link ScriptMode#KEY}：{@link #key()} 是字段里的原始字符串（就是脚本 key）；</li>
 *     <li>{@link ScriptMode#CONTENT}：{@link #content()} 是字段里的字符串（就是脚本正文，
 *     key 由框架从列里回写）；</li>
 *     <li>{@link ScriptMode#REF}：{@link #ref()} 是携带正文与 key 的值对象。</li>
 * </ul>
 */
public final class ScriptRefField {

    private final Field field;

    private final String metaType;

    private final ScriptMode mode;

    private final ScriptKeyRef ref;

    private final String key;

    private final String content;

    private ScriptRefField(Field field, String metaType, ScriptMode mode, ScriptKeyRef ref, String key, String content) {
        this.field = field;
        this.metaType = metaType;
        this.mode = mode;
        this.ref = ref;
        this.key = key;
        this.content = content;
    }

    /**
     * 正文模式字段（String，值是正文）
     *
     * @param field    字段
     * @param metaType 元信息类型，可为 null
     * @param content  脚本正文
     * @return 脚本字段
     */
    public static ScriptRefField content(Field field, String metaType, String content) {
        return new ScriptRefField(field, metaType, ScriptMode.CONTENT, null, null, content);
    }

    /**
     * 引用模式字段（值对象，正文与 key 都在值对象上）
     *
     * @param field    字段
     * @param metaType 元信息类型，可为 null
     * @param ref      脚本引用
     * @return 脚本字段
     */
    public static ScriptRefField ref(Field field, String metaType, ScriptKeyRef ref) {
        return new ScriptRefField(field, metaType, ScriptMode.REF, ref, null, null);
    }

    /**
     * key 模式字段
     *
     * @param field    字段
     * @param metaType 元信息类型，可为 null
     * @param key      脚本 key
     * @return 脚本字段
     */
    public static ScriptRefField key(Field field, String metaType, String key) {
        return new ScriptRefField(field, metaType, ScriptMode.KEY, null, key, null);
    }

    public Field field() {
        return this.field;
    }

    /**
     * 字段名（实体 state 数组按属性名对齐时用）
     */
    public String fieldName() {
        return this.field.getName();
    }

    public String metaType() {
        return this.metaType;
    }

    public ScriptMode mode() {
        return this.mode;
    }

    /**
     * 脚本引用，仅 {@link ScriptMode#REF} 模式非空
     */
    public ScriptKeyRef ref() {
        return this.ref;
    }

    /**
     * 脚本 key，仅 {@link ScriptMode#KEY} 模式非空
     */
    public String key() {
        return this.key;
    }

    /**
     * 脚本正文，仅 {@link ScriptMode#CONTENT} 模式非空
     */
    public String content() {
        return this.content;
    }

    /**
     * 是否为正文模式（String 里放正文）
     */
    public boolean isContentMode() {
        return this.mode == ScriptMode.CONTENT;
    }

    /**
     * 是否为引用模式（值对象）
     */
    public boolean isRefMode() {
        return this.mode == ScriptMode.REF;
    }

    /**
     * 是否为 key 模式
     */
    public boolean isKeyMode() {
        return this.mode == ScriptMode.KEY;
    }

    /**
     * 字段原始值（CONTENT / KEY 模式返回 {@code String}，REF 模式返回 {@link ScriptKeyRef}）
     * <p>
     * 三个分支就是全部可能：本类只会由 {@code content()} / {@code ref()} / {@code key()}
     * 三个工厂构造，模式在构造时就已经确定，不存在「未解析」的中间态。
     */
    public Object rawValue() {
        return switch (this.mode) {
            case REF -> this.ref;
            case CONTENT -> this.content;
            case KEY -> this.key;
        };
    }

    /**
     * 字段是否声明了元信息类型
     */
    public boolean hasMetaType() {
        return this.metaType != null;
    }

    /**
     * 字段所属类型#字段名，用于日志与异常信息
     */
    public String describe() {
        return this.field.getDeclaringClass().getName() + "#" + this.field.getName();
    }
}
