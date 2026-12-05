package com.codingapi.script.executor;

import com.codingapi.script.domain.ScriptKeyRef;

import java.util.Map;

/**
 * 脚本执行端口。
 * <p>
 * 业务对象手里只有脚本正文（{@link ScriptKeyRef#content()}），执行需要的「方法名 + 返回类型」
 * 来自元数据，因此这里以 {@code metaType} 为入参 —— 这是与旧框架最大的差别：
 * 旧设计必须持有 {@code GroovyScript}（即一个 key）才能拿到方法名。
 * <p>
 * 领域层可依赖本接口而不依赖具体实现（默认实现是 {@link ScriptExecutor}）。
 */
public interface ScriptGateway {

    /**
     * 按元数据执行脚本字段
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
     * 不依赖元数据直接运行脚本（元数据未声明 method 时的兜底）
     *
     * @param content 脚本正文
     * @param binds   绑定数据，可为 null
     * @return 执行结果
     */
    <T> T run(String content, Map<String, Object> binds);
}
