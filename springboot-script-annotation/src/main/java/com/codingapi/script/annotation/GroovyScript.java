package com.codingapi.script.annotation;

import java.lang.annotation.*;

/**
 * 脚本字段：标记业务对象/实体上的脚本字段。
 * <p>
 * 支持三种字段形态（见 {@link ScriptMode}）：
 * <ul>
 *     <li>{@code String script}：值是脚本 key —— 与旧框架完全一致，存量代码不用改（{@code KEY}）；</li>
 *     <li>{@code String script} + {@code mode = CONTENT}：值是脚本正文，key 由框架写回列，
 *     保存时复用这一行的历史 key；</li>
 *     <li>{@code ScriptKeyRef script}：值对象同时携带正文与 key（{@code REF}）。</li>
 * </ul>
 * 三种形态在数据库里都是「存 key 的一列」，可以逐字段混用、随时互换。
 * <p>
 * 注解在 {@code ScriptKeyRef} 字段上可以省略（类型本身就表达了 REF）；
 * 在 {@code String} 字段上则必须加注解，否则无法与普通字符串字段区分。
 * 另外 {@code String} 上 {@code KEY} 与 {@code CONTENT} 类型相同，而注解的默认模式是
 * {@code KEY}（不存在「自动推断模式」），所以想用 {@code CONTENT} <b>必须显式声明</b>；
 * 反过来，在 {@code ScriptKeyRef} 字段上想额外声明 {@link #type()} 时，
 * 也必须显式写 {@code mode = ScriptMode.REF}，否则会因为默认 {@code KEY} 与类型冲突而启动失败。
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
     * 存储模式，默认 {@link ScriptMode#KEY}
     * <p>
     * 默认值是 {@code KEY} 而不是「自动推断」：{@code String} 上 {@code KEY} 与 {@code CONTENT}
     * 无法靠类型区分，任何推断都只能猜，猜错就是把正文当 key 存进库里。
     * {@code ScriptKeyRef} 字段的 {@code REF} 仍然由类型推断得出（在<b>不写注解</b>的情况下）。
     *
     * @see ScriptMode
     */
    ScriptMode mode() default ScriptMode.KEY;

}
