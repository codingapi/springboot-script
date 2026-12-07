package com.codingapi.script.executor;

import com.codingapi.script.domain.ScriptKeyRef;

import java.util.Map;

/**
 * 脚本执行端口（CONTENT / KEY 双模）。
 * <p>
 * 业务对象手里可能是脚本正文（{@link ScriptKeyRef}），也可能只是 key（{@code String}），
 * 执行需要的「方法名 + 返回类型」一律来自元数据，所以入口都以 {@code metaType} 为第一参数
 * —— 这是与旧框架最大的差别：旧设计必须持有 {@code GroovyScript}（即一个 key）才拿得到方法名。
 * <p>
 * 迁移期建议统一用 {@link #invokeField(String, Object, Map, Object...)}：
 * 字段类型从 {@code String} 换成 {@code ScriptKeyRef} 时，调用点不用改。
 * <p>
 * 领域层可依赖本接口而不依赖具体实现（默认实现是 {@link ScriptExecutor}）。
 */
public interface ScriptGateway {

    /**
     * 按元数据执行脚本字段（CONTENT 模式）
     *
     * @param metaType 元数据类型（{@code @GroovyScript(type)} 声明的值）
     * @param ref      脚本引用（取正文）
     * @param binds    绑定数据，可为 null
     * @param args     主函数参数
     * @return 执行结果
     */
    <T> T invoke(String metaType, ScriptKeyRef ref, Map<String, Object> binds, Object... args);

    /**
     * 按元数据执行脚本正文
     *
     * @param metaType 元数据类型
     * @param content  脚本正文
     * @param binds    绑定数据，可为 null
     * @param args     主函数参数
     * @return 执行结果
     */
    <T> T invoke(String metaType, String content, Map<String, Object> binds, Object... args);

    /**
     * 按元数据执行指定 key 的脚本（KEY 模式）。
     * <p>
     * 正文由框架从脚本表（或缓存）取回，业务侧只需要拿着 key。
     *
     * @param metaType 元数据类型
     * @param key      脚本 key，为空表示未配置脚本，返回 null
     * @param binds    绑定数据，可为 null
     * @param args     主函数参数
     * @return 执行结果
     */
    <T> T invokeKey(String metaType, String key, Map<String, Object> binds, Object... args);

    /**
     * 按字段值执行脚本，自动区分双模：
     * {@code ScriptKeyRef} 按正文执行，{@code String} 按 key 执行。
     * <p>
     * 迁移期间推荐统一用这个入口 —— 字段类型换掉，调用点不用动。
     *
     * @param metaType   元数据类型
     * @param fieldValue 字段值（{@code ScriptKeyRef} 或 {@code String}）
     * @param binds      绑定数据，可为 null
     * @param args       主函数参数
     * @return 执行结果，字段值为 null 时返回 null
     */
    @SuppressWarnings("unchecked")
    default <T> T invokeField(String metaType, Object fieldValue, Map<String, Object> binds, Object... args) {
        if (fieldValue == null) {
            return null;
        }
        if (fieldValue instanceof ScriptKeyRef ref) {
            return invoke(metaType, ref, binds, args);
        }
        if (fieldValue instanceof String key) {
            return invokeKey(metaType, key, binds, args);
        }
        throw new IllegalArgumentException("脚本字段类型不支持: " + fieldValue.getClass().getName()
                + ", 只支持 ScriptKeyRef (CONTENT) 与 String (KEY)。metaType:" + metaType);
    }

    /**
     * 不依赖元数据直接运行脚本（元数据未声明 method 时的兜底）
     *
     * @param content 脚本正文
     * @param binds   绑定数据，可为 null
     * @return 执行结果
     */
    <T> T run(String content, Map<String, Object> binds);
}
