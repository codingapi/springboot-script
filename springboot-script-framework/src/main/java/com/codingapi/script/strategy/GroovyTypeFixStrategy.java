package com.codingapi.script.strategy;

import com.codingapi.script.schema.GroovyType;

/**
 * 扫描后的类型修正：字段和方法已经按注解扫完，再允许外部补/改。
 * <p>
 * 与 {@link ScriptTypeMapping} 的分工：
 * <ul>
 *     <li>mapping 决定「展开哪个类」，扫描前生效；</li>
 *     <li>fix 决定「展开出来的结构长什么样」，扫描后生效。</li>
 * </ul>
 * 典型场景：类上有大量字段但只暴露一部分给编辑器、给动态属性（Map 承载）补出可读的字段提示、
 * 给第三方 jar 里没有注解的类补字段说明。
 * <p>
 * 与 mapping 不同，<b>所有 support 的策略都会被执行</b>（叠加修正），
 * 因为多个修正通常作用在不同方面（一个补字段、一个补函数）。
 *
 * @see GroovyTypeFixStrategyContext
 */
public interface GroovyTypeFixStrategy {

    /**
     * 是否处理该类型
     *
     * @param clazz 被扫描的类（已完成类型映射）
     * @return 是否处理
     */
    boolean support(Class<?> clazz);

    /**
     * 修正类型结构：可以 {@code addField} / {@code addFunction}，
     * 也可以改 {@code description}。拿不到可变集合，所以只能追加、不能删除已扫描的字段。
     *
     * @param clazz      被扫描的类
     * @param groovyType 已扫描出的类型结构
     */
    void fix(Class<?> clazz, GroovyType groovyType);
}
