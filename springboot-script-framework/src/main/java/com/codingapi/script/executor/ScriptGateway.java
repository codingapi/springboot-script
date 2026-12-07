package com.codingapi.script.executor;

import com.codingapi.script.domain.ScriptKeyRef;

import java.util.Map;

/**
 * 脚本执行端口（REF / CONTENT / KEY 三模）。
 * <p>
 * 业务对象手里可能是脚本正文（{@code String} 或 {@link ScriptKeyRef}），也可能只是 key，
 * 执行需要的「方法名 + 返回类型」一律来自元数据，所以入口都以 {@code metaType} 为第一参数
 * —— 这是与旧框架最大的差别：旧设计必须持有 {@code GroovyScript}（即一个 key）才拿得到方法名。
 * <p>
 * 三种模式对应的入口：
 * <ul>
 *     <li>{@code REF}（{@code ScriptKeyRef}）：{@link #invoke(String, ScriptKeyRef, Map, Object...)}；</li>
 *     <li>{@code CONTENT}（{@code String} 正文）：{@link #invoke(String, String, Map, Object...)}；</li>
 *     <li>{@code KEY}（{@code String} 为 key）：{@link #invokeKey(String, String, Map, Object...)}。</li>
 * </ul>
 * {@code String} 字段无法从值本身区分 CONTENT 与 KEY，{@link #invokeField} 一律按 KEY 处理，
 * 因此 CONTENT 字段请显式调用「按正文执行」的那个重载（调用点知道字段的声明模式）。
 * <p>
 * 领域层可依赖本接口而不依赖具体实现（默认实现是 {@link ScriptExecutor}）。
 */
public interface ScriptGateway {

    /**
     * 按元数据执行脚本字段（REF 模式）
     *
     * @param metaType 元数据类型（{@code @GroovyScript(type)} 声明的值）
     * @param ref      脚本引用（取正文）
     * @param binds    绑定数据，可为 null
     * @param args     主函数参数
     * @return 执行结果
     */
    <T> T invoke(String metaType, ScriptKeyRef ref, Map<String, Object> binds, Object... args);

    /**
     * 按元数据执行脚本正文（CONTENT 模式，也用于编辑器试运行）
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
     * 按字段值执行脚本：{@code ScriptKeyRef} 按正文执行，{@code String} 按 key 执行。
     * <p>
     * 注意 {@code String} 在这里只能当 key —— CONTENT 模式的字段也是 {@code String}，
     * 但值本身是正文，无法从值区分，请显式调用 {@link #invoke(String, String, Map, Object...)}。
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
                + ", 只支持 ScriptKeyRef (REF) 与 String (KEY; CONTENT 请用 invoke 的重载)。metaType:" + metaType);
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
