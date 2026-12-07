package com.codingapi.script.annotation;

import java.lang.annotation.*;

/**
 * 脚本的请求参数声明。
 * <p>
 * 标在 {@link ScriptType} 声明类的字段上，类型即函数入参的类型。
 * 顺序按字段声明顺序决定（编辑器据此提示参数列表），
 * 与绑定数据的区别是：请求参数随每次调用传入，绑定数据是执行环境。
 */
@Target({ElementType.FIELD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ScriptRequest {

    /**
     * 参数名称，留空取字段名
     */
    String value() default "";

}
