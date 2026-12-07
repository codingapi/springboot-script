package com.codingapi.script.listener;

import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.repository.ScriptRowAccessor;
import com.codingapi.script.scanner.ScriptRefFieldScanner;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.CallbackException;
import org.hibernate.Hibernate;
import org.hibernate.Interceptor;
import org.hibernate.type.Type;

import java.lang.reflect.Field;
import java.util.List;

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
 * <b>CONTENT（String 正文）模式的处理</b>：这一列的物理存储是脚本 key，字段里却是正文，
 * 所以两个方向各有一处换值：
 * <ul>
 *     <li>读：{@code ScriptContentConverter} 把列里的 key 换成正文（Hibernate 6 已不再调用
 *     {@code Interceptor#onLoad}，这是唯一还能介入读路径的地方）；</li>
 *     <li>写：本类在 {@code onSave} / {@code onFlushDirty} 里把 key 写回 state 覆盖正文，
 *     同时写脚本行。state 允许被拦截器改写，INSERT / UPDATE 用的就是这个数组。</li>
 * </ul>
 * <b>历史 key 从哪来</b>：INSERT 时没有历史，一律新建；UPDATE / DELETE 时按主键回查
 * 这一行当前的列值（{@link ScriptRowAccessor}），拿到了就覆盖同一个 key，
 * 拿不到才当成新脚本 —— 这样「先查历史 key，再修改，不存在才新建」成立，key 不会因重复保存而漂移。
 * <p>
 * 触发频率：实体有任何脏字段就会进入 {@link #onFlushDirty}，此时脚本行会被整行覆盖写一次
 * ——「宁可每次数据都修改」是刻意选择的策略，代价是一次 update，换来的是不需要任何脏检查协作。
 * <p>
 * <b>两套重载都要覆写</b>：Hibernate 6 的 {@code Interceptor} 同时保留
 * {@code (Object, Object, ...)} 与 {@code (Object, Serializable, ...)} 两个签名，
 * 且两者的默认实现互不委托（{@code Serializable} 那套是空实现）。
 * 框架内部走 {@code onPersist} / {@code onRemove}，它们委托到 {@code Object} 那套；
 * 这里把两套都覆写，避免调用方（或将来的 Hibernate 版本）绑到空实现上导致脚本回填静默失效。
 */
@Slf4j
public class ScriptEntityInterceptor implements Interceptor {

    /**
     * 业务行脚本列读取口，由自动装配注册。
     * <p>
     * 静态持有是因为本类由 Hibernate 按类名实例化，拿不到 Spring 容器；
     * 与 {@code ScriptKeyRefContext} 用静态单例承载仓储是同一套做法。
     */
    private static volatile ScriptRowAccessor rowAccessor;

    /**
     * 注册业务行脚本列读取口
     *
     * @param accessor 读取口，可为 null（关闭 CONTENT 模式能力）
     */
    public static void setRowAccessor(ScriptRowAccessor accessor) {
        rowAccessor = accessor;
    }

    @Override
    public boolean onSave(Object entity, Object id, Object[] state, String[] propertyNames, Type[] types)
            throws CallbackException {
        return applyOnInsert(entity, state, propertyNames);
    }

    @Override
    public boolean onSave(Object entity, java.io.Serializable id, Object[] state, String[] propertyNames, Type[] types)
            throws CallbackException {
        return applyOnInsert(entity, state, propertyNames);
    }

    @Override
    public boolean onFlushDirty(Object entity, Object id, Object[] currentState, Object[] previousState,
                               String[] propertyNames, Type[] types) throws CallbackException {
        return applyOnUpdate(entity, id, currentState, propertyNames);
    }

    @Override
    public boolean onFlushDirty(Object entity, java.io.Serializable id, Object[] currentState, Object[] previousState,
                               String[] propertyNames, Type[] types) throws CallbackException {
        return applyOnUpdate(entity, id, currentState, propertyNames);
    }

    @Override
    public void onDelete(Object entity, Object id, Object[] state, String[] propertyNames, Type[] types)
            throws CallbackException {
        cleanup(entity, id, propertyNames);
    }

    @Override
    public void onDelete(Object entity, java.io.Serializable id, Object[] state, String[] propertyNames, Type[] types)
            throws CallbackException {
        cleanup(entity, id, propertyNames);
    }

    /**
     * 插入：CONTENT 字段没有历史 key，一律新建
     */
    private boolean applyOnInsert(Object entity, Object[] state, String[] propertyNames) {
        Object target = unwrap(entity);
        persistReferences(target);
        return applyContent(target, state, propertyNames, null);
    }

    /**
     * 更新：先查这一行原来的 key，拿到就覆盖，拿不到才新建
     */
    private boolean applyOnUpdate(Object entity, Object id, Object[] currentState, String[] propertyNames) {
        Object target = unwrap(entity);
        persistReferences(target);
        return applyContent(target, currentState, propertyNames, id);
    }

    /**
     * KEY / REF 模式：走对象图扫描（含子对象、集合元素）
     */
    private void persistReferences(Object target) {
        ScriptKeyRefContext context = ScriptKeyRefContext.getInstance();
        if (context.holdsScript(target)) {
            context.persist(target);
        }
    }

    /**
     * CONTENT 模式：state 里是正文，列里必须是 key
     * <p>
     * 只处理实体自身（含父类）声明的字段：state 数组只覆盖这一层，
     * 子实体的字段由它自己的持久化回调处理；值对象里的 CONTENT 字段没有地方回写 key，
     * 启动期已经由 {@code ScriptMetadataRegistrar} 挡掉大部分，这里再兜一层。
     */
    private boolean applyContent(Object target, Object[] state, String[] propertyNames, Object id) {
        if (state == null || propertyNames == null || target == null) {
            return false;
        }
        List<Field> fields = ScriptRefFieldScanner.declaredScriptFields(target.getClass(), ScriptMode.CONTENT);
        if (fields.isEmpty()) {
            return false;
        }
        ScriptKeyRefContext context = ScriptKeyRefContext.getInstance();
        boolean modified = false;
        for (Field field : fields) {
            int index = indexOf(propertyNames, field.getName());
            if (index < 0) {
                continue;
            }
            String content = state[index] instanceof String value ? value : null;
            String history = historyKey(target.getClass(), id, field.getName());
            if (content == null || content.isBlank()) {
                // 清空正文 = 解除绑定：历史脚本一起删掉，否则留下无主脚本
                if (history != null) {
                    context.delete(history);
                }
                if (state[index] != null) {
                    state[index] = null;
                    modified = true;
                }
                continue;
            }
            ScriptKeyRef ref = context.persistContent(ScriptRefFieldScanner.metaType(field), history, content);
            if (!ref.key().equals(state[index])) {
                state[index] = ref.key();
                modified = true;
            }
        }
        return modified;
    }

    private void cleanup(Object entity, Object id, String[] propertyNames) {
        try {
            Object target = unwrap(entity);
            ScriptKeyRefContext context = ScriptKeyRefContext.getInstance();
            if (target == null || !context.holdsScript(target)) {
                return;
            }
            // REF 模式：脚本从属于聚合，随业务行一起删
            context.delete(target);
            if (propertyNames == null) {
                return;
            }
            for (Field field : ScriptRefFieldScanner.declaredScriptFields(target.getClass(), ScriptMode.CONTENT)) {
                String key = historyKey(target.getClass(), id, field.getName());
                if (key != null) {
                    context.delete(key);
                }
            }
        } catch (RuntimeException e) {
            // 删除脚本失败必须让业务删除一起回滚，否则会留下无主脚本
            log.error("脚本清理失败, entity:{}", entity == null ? null : entity.getClass().getName(), e);
            throw e;
        }
    }

    /**
     * 按主键回查这一行当前的脚本列值（历史 key）
     *
     * @param entityType 实体类型
     * @param id         主键，插入时为 null
     * @param property   属性名
     * @return 历史 key；插入、行不存在或列里为空时返回 null
     */
    private String historyKey(Class<?> entityType, Object id, String property) {
        if (id == null) {
            return null;
        }
        ScriptRowAccessor accessor = rowAccessor;
        if (accessor == null) {
            throw new IllegalStateException("CONTENT 模式需要注册 ScriptRowAccessor（starter 会自动装配）。"
                    + " 若不需要 CONTENT 模式，请把字段改成 KEY 或 REF 模式, 字段:" + property);
        }
        String key = accessor.readScriptKey(entityType, id, property);
        return key == null || key.isBlank() ? null : key;
    }

    /**
     * 属性名与字段名对齐（嵌入字段在 state 里的名字形如 {@code embedded.script}）
     */
    private int indexOf(String[] propertyNames, String fieldName) {
        for (int i = 0; i < propertyNames.length; i++) {
            String name = propertyNames[i];
            if (name == null) {
                continue;
            }
            if (name.equals(fieldName) || name.endsWith("." + fieldName)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 延迟代理上直接读字段拿到的是 null，必须取到实现类实例
     */
    private Object unwrap(Object entity) {
        return entity == null ? null : Hibernate.unproxy(entity);
    }
}
