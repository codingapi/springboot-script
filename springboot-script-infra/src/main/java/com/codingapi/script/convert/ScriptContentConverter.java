package com.codingapi.script.convert;

import com.codingapi.script.context.ScriptKeyRefContext;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * CONTENT 模式（{@code String} 字段）的列映射：<b>读取方向</b>把 key 换成正文。
 * <p>
 * 为什么需要它：数据库列里是 key（三种模式共用的列结构），而 CONTENT 模式的字段是正文，
 * 所以读出来必须换一次值。写入方向不承担任何职责 ——
 * {@code ScriptEntityInterceptor} 会在 flush 时把 key 写回 state，覆盖这里返回的值。
 * <p>
 * 不能像 REF 模式那样把两个方向都放在转换器里：写入方向拿不到 key，
 * 硬要「记住上一次读到的 key」在多线程与多行同正文的情况下会覆盖错脚本。
 * <p>
 * 注意：Hibernate 6 不会调用 {@code Interceptor#onLoad}（接口还在，调用点已删除），
 * 因此读方向的换值只能落在转换器上。
 */
@Converter
public class ScriptContentConverter implements AttributeConverter<String, String> {

    /**
     * 写入方向：原样返回，真实落库值由拦截器回写的 key 覆盖
     */
    @Override
    public String convertToDatabaseColumn(String content) {
        return content;
    }

    /**
     * 读取方向：列里是 key，取回正文
     */
    @Override
    public String convertToEntityAttribute(String key) {
        if (key == null) {
            return null;
        }
        return ScriptKeyRefContext.getInstance().contentOf(key);
    }
}
