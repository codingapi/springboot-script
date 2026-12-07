package com.codingapi.script.annotation;

import java.lang.annotation.*;

/**
 * 脚本字段：标记业务对象/实体上的脚本字段。
 * <p>
 * 支持两种字段形态（见 {@link ScriptMode}）：
 * <ul>
 *     <li>{@code String script}：值是脚本 key —— 与旧框架完全一致，存量代码不用改；</li>
 *     <li>{@code ScriptKeyRef script}：值是脚本正文，落库时才转成 key。</li>
 * </ul>
 * 两种形态在数据库里都是「存 key 的一列」，可以逐字段混用、随时互换。
 * <p>
 * 注解在 {@code ScriptKeyRef} 字段上可以省略（类型本身就表达了 CONTENT）；
 * 在 {@code String} 字段上则必须加注解，否则无法与普通字符串字段区分。
 */
@Target({ElementType.FIELD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface GroovyScript {

    /**
     * 元信息类型，对应 {@code ScriptMetadata} 的 {@code type}，用于取主函数名与出入参。
     * <p>
     * 留空表示不关联元数据：脚本照样落库与执行（整体运行），只是拿不到类型约束。
     */
    String type() default "";

    /**
     * 存储模式，默认按字段类型自动推断
     *
     * @see ScriptMode
     */
    ScriptMode mode() default ScriptMode.AUTO;

}
