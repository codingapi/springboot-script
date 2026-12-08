package com.codingapi.script.repository;

import com.codingapi.script.domain.ScriptKeyRef;

import java.util.Objects;

/**
 * 批量写入脚本行的最小记录单元。
 * <p>
 * 元信息类型跟着记录走而不是按批统一：同一个对象图里的不同脚本槽位
 * 可以声明不同的 {@code @GroovyScript(type)}，批量写不能把它们混成一个 type。
 *
 * @param metaType 元信息类型，可为 null
 * @param ref      脚本引用，不能为 null
 */
public record ScriptRecord(String metaType, ScriptKeyRef ref) {

    public ScriptRecord {
        Objects.requireNonNull(ref, "脚本引用不能为空");
    }
}