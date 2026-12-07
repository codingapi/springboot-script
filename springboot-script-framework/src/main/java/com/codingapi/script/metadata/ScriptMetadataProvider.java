package com.codingapi.script.metadata;

import com.codingapi.script.domain.ScriptMetadata;

import java.util.List;

/**
 * 脚本元数据的唯一注册入口。
 * <p>
 * 元数据描述「一个脚本类型怎么被调用」：方法名、返回类型、绑定对象、请求参数。
 * 它由业务方显式定义 —— 声明类注解扫描已移除，框架不再猜测类型结构，
 * 也不再提供扫描期扩展点；需要什么结构就写什么结构，所有类型定义聚合在一处。
 * <p>
 * 用法：写成 {@code @Bean}，启动时由 {@code ScriptMetadataRegistrar} 收集
 * （时机是 {@code ApplicationRunner}）。
 *
 * <pre>{@code
 * @Bean
 * public ScriptMetadataProvider orderMetadataProvider() {
 *     return () -> List.of(ScriptMetadata.builder("order")
 *             .method("execute")
 *             .returnType(String.class)
 *             .binds(Map.of("order", Order.class))
 *             .requests(Map.of("operator", String.class))
 *             .build());
 * }
 * }</pre>
 * <p>
 * {@code binds} / {@code requests} / {@code returnType} 里的 {@link Class} 会被
 * {@code GroovyMetadataScanner} 反射展开成编辑器 schema：字段与函数仍由
 * {@code @ScriptField} / {@code @ScriptFunction} / {@code @ScriptParameter} 标注，
 * 未标注的成员不进 schema。容器类型（Map / List / Set）只表达形状，不展开内部结构。
 */
public interface ScriptMetadataProvider {

    /**
     * 提供元数据
     *
     * @return 元数据列表，可为空集合；返回 {@code null} 视为空
     */
    List<ScriptMetadata> provide();
}
