package com.codingapi.script.annotation;

import java.lang.annotation.*;

/**
 * 脚本的绑定数据声明。
 * <p>
 * 标在 {@link ScriptType} 声明类的字段上，类型即绑定数据的类型。
 * 绑定数据在执行时以「名称 → 对象」注入脚本上下文（Groovy 里可直接按名称访问），
 * 与请求参数的区别是：绑定数据是执行环境（如当前订单、当前用户），请求参数是函数入参。
 */
@Target({ElementType.FIELD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ScriptBind {

    /**
     * 绑定名称，留空取字段名
     */
    String value() default "";

}
