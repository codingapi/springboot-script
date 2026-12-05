package com.codingapi.script.scanner;

import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.domain.ScriptKeyRef;

import java.lang.reflect.Field;

/**
 * 被识别为脚本字段的属性及其模式信息。
 * <p>
 * 两种模式取值方式不同，因此不合并成一个字段：
 * <ul>
 *     <li>{@link ScriptMode#CONTENT}：{@link #ref()} 是携带正文与 key 的值对象；</li>
 *     <li>{@link ScriptMode#KEY}：{@link #key()} 是字段里的原始字符串（就是脚本 key）。</li>
 * </ul>
 */
public final class ScriptRefField {

    private final Field field;

    private final String metaType;

    private final ScriptMode mode;

    private final ScriptKeyRef ref;

    private final String key;

    private ScriptRefField(Field field, String metaType, ScriptMode mode, ScriptKeyRef ref, String key) {
        this.field = field;
        this.metaType = metaType;
        this.mode = mode;
        this.ref = ref;
        this.key = key;
    }

    /**
     * 正文模式字段
     *
     * @param field    字段
     * @param metaType 元信息类型，可为 null
     * @param ref      脚本引用
     * @return 脚本字段
     */
    public static ScriptRefField content(Field field, String metaType, ScriptKeyRef ref) {
        return new ScriptRefField(field, metaType, ScriptMode.CONTENT, ref, null);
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
        return new ScriptRefField(field, metaType, ScriptMode.KEY, null, key);
    }

    public Field field() {
        return this.field;
    }

    public String metaType() {
        return this.metaType;
    }

    public ScriptMode mode() {
        return this.mode;
    }

    /**
     * 脚本引用，仅 {@link ScriptMode#CONTENT} 模式非空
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
     * 是否为正文模式
     */
    public boolean isContentMode() {
        return this.mode == ScriptMode.CONTENT;
    }

    /**
     * 是否为 key 模式
     */
    public boolean isKeyMode() {
        return this.mode == ScriptMode.KEY;
    }

    /**
     * 字段原始值（CONTENT 模式返回 {@link ScriptKeyRef}，KEY 模式返回 {@code String}）
     */
    public Object rawValue() {
        return this.isContentMode() ? this.ref : this.key;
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
