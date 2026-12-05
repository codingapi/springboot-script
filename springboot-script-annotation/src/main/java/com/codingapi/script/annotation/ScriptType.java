package com.codingapi.script.annotation;

import java.lang.annotation.*;

/**
 * 脚本类型声明。
 * <p>
 * 两个用途：
 * <ol>
 *     <li>{@link #type()} 非空：这是一个脚本类型声明类，框架启动时据此生成脚本元数据
 *     （主函数、返回类型、绑定数据、请求参数），并以 {@link #type()} 作为元数据主键；</li>
 *     <li>{@link #type()} 为空：仅作为编辑器的类型描述类（字段、函数说明），不产生脚本元数据。</li>
 * </ol>
 * 元数据与脚本本体分离正是本设计的核心：{@code ScriptKeyRef} 只管正文，
 * 类型约束（方法名、出入参）由这里声明，前端据此渲染参数提示。
 */
@Target({ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ScriptType {

    /**
     * 脚本类型标识（元数据主键），业务字段通过 {@code @GroovyScript(type = "...")} 引用
     */
    String type() default "";

    /**
     * 脚本主函数名称（Groovy 脚本中定义的函数，执行时按此名调用）
     */
    String method() default "";

    /**
     * 返回数据类型，未声明时按无返回处理
     */
    Class<?> returnType() default Void.class;

    /**
     * 描述
     */
    String description() default "";

}
