package com.codingapi.script.strategy;

/**
 * 脚本类型映射：扫描时把「声明里写的类型」换成「实际要展开的类型」。
 * <p>
 * 典型场景：
 * <ul>
 *     <li>绑定对象声明的是接口或抽象类，实际数据是某个实现类；</li>
 *     <li>泛型擦除后拿到的是 {@code Object}，需要按上下文换成具体类型；</li>
 *     <li>DTO 与领域对象结构不同，编辑器要按 DTO 的字段提示。</li>
 * </ul>
 * 只影响 schema 展开，不改字段上的注解，也不影响执行时的参数注入类型。
 * <p>
 * 多个映射同时 support 时取<b>第一个</b>（注册顺序），避免链式映射产生环。
 *
 * @see ScriptTypeMappingContext
 */
public interface ScriptTypeMapping {

    /**
     * 是否处理该类型
     *
     * @param target 原始类型
     * @return 是否处理
     */
    boolean support(Class<?> target);

    /**
     * 映射成目标类型
     *
     * @param target 原始类型
     * @return 目标类型，返回 {@code target} 表示不改变
     */
    Class<?> mapping(Class<?> target);
}
