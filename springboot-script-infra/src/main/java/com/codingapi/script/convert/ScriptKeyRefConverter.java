package com.codingapi.script.convert;

import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.domain.ScriptKeyRef;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * 脚本列映射：只做 {@code 字段值 ↔ key} 的双向映射，不承担任何持久化动作。
 * <p>
 * 只用于 REF 模式（{@code ScriptKeyRef} 字段）。CONTENT 模式（{@code String} 字段）不用它：
 * 那种模式下 field 与 column 都是 String，没有转换可言，key 由
 * {@code ScriptEntityInterceptor} 直接回写 state。
 * <p>
 * 历史教训：此前在 {@link #convertToDatabaseColumn} 里顺手写脚本表，
 * 更新走 merge 时该写入会被 flush 丢弃，业务表留下悬空 key、正文永久丢失。
 * 现在脚本行的写入交给 Hibernate 会话拦截器（框架自动注册）或显式调用的
 * {@code ScriptKeyRefContext#persist}，且必须走 JDBC —— ORM 在 flush 期间追加的写动作会被丢弃。
 */
@Converter
public class ScriptKeyRefConverter implements AttributeConverter<ScriptKeyRef, String> {

    @Override
    public String convertToDatabaseColumn(ScriptKeyRef scriptKeyRef) {
        if (scriptKeyRef == null) {
            return null;
        }
        if (scriptKeyRef.key() == null) {
            throw new IllegalStateException("脚本尚未持久化,key 为空。请确认保存前已调用 ScriptKeyRefContext#persist(目标对象)");
        }
        return scriptKeyRef.key();
    }

    @Override
    public ScriptKeyRef convertToEntityAttribute(String scriptKey) {
        if (scriptKey == null) {
            return null;
        }
        ScriptKeyRef ref = ScriptKeyRefContext.getInstance().load(scriptKey);
        // key 失效时降级为空正文，保留 key，避免后续保存再生成新 key
        return ref != null ? ref : ScriptKeyRef.of(scriptKey, "");
    }
}
