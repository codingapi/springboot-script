package com.codingapi.script.scanner;

import com.codingapi.script.domain.ScriptKeyRef;

import java.lang.reflect.Field;

/**
 * 被 {@code @GroovyScript} 标记（或类型为 {@link ScriptKeyRef}）的脚本字段及其元信息类型
 *
 * @param field    字段（可能声明在父类型上）
 * @param metaType 元信息类型，来自字段注解；字段没有注解时为 null
 * @param ref      脚本引用
 */
public record ScriptRefField(Field field, String metaType, ScriptKeyRef ref) {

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
