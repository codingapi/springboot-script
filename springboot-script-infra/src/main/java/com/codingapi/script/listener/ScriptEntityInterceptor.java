package com.codingapi.script.listener;

import com.codingapi.script.context.ScriptKeyRefContext;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.CallbackException;
import org.hibernate.Hibernate;
import org.hibernate.Interceptor;
import org.hibernate.type.Type;

/**
 * 实体生命周期钩子：脚本 key 回填、脚本行写入与清理。
 * <p>
 * 用 Hibernate {@link Interceptor} 而不是 JPA 事件监听器：
 * 事件监听器的 {@code EventListenerRegistry} 在 SessionFactory 构建完成后追加不生效
 * （运行时用的是构建期快照），而 Interceptor 由 {@code SessionFactoryOptions} 持有，
 * 通过配置项注册后就一定被调用，且能拿到 save/update/delete 三个时机。
 * <p>
 * 脚本行本身通过 JDBC 立即写入（见 {@code ScriptKeyRefRepositoryImpl}），
 * 不经过 ORM 的 ActionQueue，因此不存在 flush 期间追写被丢弃的问题。
 * <p>
 * 触发频率：实体有任何脏字段就会进入 {@link #onFlushDirty}，此时脚本行会被整行覆盖写一次
 * ——「宁可每次数据都修改」是刻意选择的策略，代价是一次 update，换来的是不需要任何脏检查协作。
 * <p>
 * <b>两套重载都要覆写</b>：Hibernate 6 的 {@code Interceptor} 同时保留
 * {@code (Object, Object, ...)} 与 {@code (Object, Serializable, ...)} 两个签名，
 * 且两者的默认实现互不委托（{@code Serializable} 那套是空实现）。
 * 框架内部走 {@code onPersist} / {@code onRemove}，它们委托到 {@code Object} 那套；
 * 这里把 {@code Serializable} 那套也一并覆写，避免调用方（或将来的 Hibernate 版本）
 * 绑到空实现上导致脚本回填静默失效。
 */
@Slf4j
public class ScriptEntityInterceptor implements Interceptor {


    @Override
    public boolean onSave(Object entity, Object id, Object[] state, String[] propertyNames, Type[] types)
            throws CallbackException {
        persist(entity);
        return false;
    }

    @Override
    public boolean onSave(Object entity, java.io.Serializable id, Object[] state, String[] propertyNames, Type[] types)
            throws CallbackException {
        persist(entity);
        return false;
    }

    @Override
    public boolean onFlushDirty(Object entity, Object id, Object[] currentState, Object[] previousState,
                               String[] propertyNames, Type[] types) throws CallbackException {
        persist(entity);
        return false;
    }

    @Override
    public boolean onFlushDirty(Object entity, java.io.Serializable id, Object[] currentState, Object[] previousState,
                               String[] propertyNames, Type[] types) throws CallbackException {
        persist(entity);
        return false;
    }

    @Override
    public void onDelete(Object entity, Object id, Object[] state, String[] propertyNames, Type[] types)
            throws CallbackException {
        cleanup(entity);
    }

    @Override
    public void onDelete(Object entity, java.io.Serializable id, Object[] state, String[] propertyNames, Type[] types)
            throws CallbackException {
        cleanup(entity);
    }

    private void cleanup(Object entity) {
        try {
            Object target = unwrap(entity);
            ScriptKeyRefContext context = ScriptKeyRefContext.getInstance();
            if (context.holdsScript(target)) {
                context.delete(target);
            }
        } catch (RuntimeException e) {
            // 删除脚本失败必须让业务删除一起回滚，否则会留下无主脚本
            log.error("脚本清理失败, entity:{}", entity == null ? null : entity.getClass().getName(), e);
            throw e;
        }
    }

    private void persist(Object entity) {
        Object target = unwrap(entity);
        ScriptKeyRefContext context = ScriptKeyRefContext.getInstance();
        if (context.holdsScript(target)) {
            context.persist(target);
        }
    }

    /**
     * 延迟代理上直接读字段拿到的是 null，必须取到实现类实例
     */
    private Object unwrap(Object entity) {
        return entity == null ? null : Hibernate.unproxy(entity);
    }
}
