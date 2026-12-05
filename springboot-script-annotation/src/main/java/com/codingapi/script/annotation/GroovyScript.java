package com.codingapi.script.annotation;

import java.lang.annotation.*;

/**
 * 脚本字段：标记业务对象上的脚本字段，值为脚本正文（{@code ScriptKeyRef}），
 * 持久化时由框架转成数据库里的 key 列。
 * <p>
 * 注解本身是可选的 —— 字段类型是 {@code ScriptKeyRef} 就会被识别；
 * 加上注解只是为了声明该脚本属于哪个 {@code type}（即 {@link ScriptType#type()}），
 * 从而能取到元数据（主函数名、出入参）。
 */
@Target({ElementType.FIELD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface GroovyScript {

    /**
     * 元信息类型，留空表示不关联元数据（脚本照样落库与执行，只是拿不到类型约束）
     */
    String type() default "";

}
