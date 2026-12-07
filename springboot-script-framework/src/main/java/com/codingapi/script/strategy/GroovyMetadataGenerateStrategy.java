package com.codingapi.script.strategy;

import com.codingapi.script.schema.GroovyMetadata;

/**
 * 整体生成策略：完全接管某个 type 的编辑器 schema，跳过注解扫描。
 * <p>
 * 适用场景：
 * <ul>
 *     <li>脚本类型不来自 Java 类（配置中心、数据库、租户自定义字段），没法用注解描述；</li>
 *     <li>需要给编辑器一套「手写」的结构，与任何 Java 类型都不对应；</li>
 *     <li>要覆盖扫描结果（例如对内部框架类型做脱敏，只暴露白名单字段）。</li>
 * </ul>
 * 与 {@link GroovyTypeFixStrategy} 的区别：fix 是「扫描完再补」，generate 是「压根不扫」。
 * 命中后直接返回，后续的 mapping / fix 都不再执行。
 * <p>
 * 多个策略同时 support 时取<b>第一个</b>（注册顺序），与旧框架一致。
 *
 * @see GroovyMetadataGenerateStrategyContext
 */
public interface GroovyMetadataGenerateStrategy {

    /**
     * 是否接管该类型
     *
     * @param type        元数据类型（{@code @ScriptType(type = ...)}）
     * @param declaration 声明类
     * @return 是否接管
     */
    boolean support(String type, Class<?> declaration);

    /**
     * 生成 schema
     *
     * @param type        元数据类型
     * @param declaration 声明类
     * @return 编辑器 schema，返回 null 表示不接管（继续走扫描）
     */
    GroovyMetadata generate(String type, Class<?> declaration);
}
