package com.codingapi.script.repository;

import com.codingapi.script.context.ScriptKeyRefContext;

/**
 * 业务仓储适配基类（<b>可选</b>）。适合非 JPA 场景，或需要自己掌控写入时机的场景。
 * <p>
 * JPA/Hibernate 场景不需要它：框架通过 Hibernate 会话拦截器在 insert/update/delete 时自动处理脚本，
 * 业务仓储一行都不用改。只有在拦截器关闭（{@code codingapi.script.entity-interceptor=false}）
 * 或使用 MyBatis/JDBC 等其它持久化方式时，才需要显式调用这里的方法。
 * <p>
 * 调用时机必须是「构造实体之前」：脚本与业务行同库同事务。
 */
public abstract class ScriptRepositorySupport {

    /**
     * 持久化目标对象（含子对象与集合元素）上的脚本字段，并回填 key
     *
     * @param target 业务对象（聚合根）
     */
    protected void persistScripts(Object target) {
        ScriptKeyRefContext.getInstance().persist(target);
    }

    /**
     * 删除目标对象（含子对象与集合元素）上脚本字段对应的脚本
     *
     * @param target 业务对象（聚合根）
     */
    protected void deleteScripts(Object target) {
        ScriptKeyRefContext.getInstance().delete(target);
    }
}
