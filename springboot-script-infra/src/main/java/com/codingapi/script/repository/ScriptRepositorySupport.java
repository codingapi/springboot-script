package com.codingapi.script.repository;

import com.codingapi.script.context.ScriptKeyRefContext;

/**
 * 业务仓储适配基类：保存聚合前统一把脚本落库并回填 key。
 * <p>
 * 调用时机必须是「构造实体之前」：脚本与业务行同库同事务，
 * 写在这里而不是 JPA 转换器/回调里，是因为转换器在 flush 期间执行，写库动作会被丢弃。
 */
public abstract class ScriptRepositorySupport {

    /**
     * 持久化目标对象上的 {@code @GroovyScript} 字段
     *
     * @param target 业务对象（聚合根）
     */
    protected void persistScripts(Object target) {
        ScriptKeyRefContext.getInstance().persist(target);
    }
}
