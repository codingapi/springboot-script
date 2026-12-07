package com.codingapi.script.repository;

import lombok.extern.slf4j.Slf4j;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.metamodel.mapping.AttributeMapping;
import org.hibernate.metamodel.mapping.BasicValuedModelPart;
import org.hibernate.persister.entity.EntityPersister;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcOperations;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 用 Hibernate 的映射元数据定位「哪张表、哪一列、哪个主键列」，再用 JDBC 读回这一行的脚本列。
 * <p>
 * 为什么不写死表名/列名：业务实体的表名与列名由命名策略决定（{@code bodyScript → body_script} 之类），
 * 反射读注解只能覆盖显式写死名字的那部分。元数据来自 Hibernate 自己的映射结果，
 * 命名策略、{@code @Table}/{@code @Column}、{@code @Embedded} 都已经处理过一次。
 * <p>
 * 只依赖 Hibernate 6 与 7 都保留的映射元模型 API：
 * <ul>
 *     <li>表名：{@code EntityPersister#getMappedTableDetails().getTableName()}</li>
 *     <li>列名：{@code EntityPersister#findAttributeMapping(property)} → {@code BasicValuedModelPart#getSelectableName()}</li>
 *     <li>主键列：{@code EntityPersister#getIdentifierColumnNames()}</li>
 * </ul>
 * <b>刻意不用</b> {@code Joinable#getTableName()} 与 {@code OuterJoinLoadable#getPropertyColumnNames(String)}：
 * 这两个旧 persister 接口上的方法在 Hibernate 7 已经并进 {@code EntityPersister}（{@code OuterJoinLoadable}
 * 被直接删除），指向它们的强制转型会在升级时编译失败，而且失败点在运行期才暴露。
 * <p>
 * 走 JDBC 而不是 EntityManager：这个方法会在 flush 期间被调用，
 * 经 EntityManager 追加的查询/写动作会被 ActionQueue 丢弃（与脚本行写入同一个原因）。
 * <p>
 * 限制：只在「单表 + 单主键列 + 脚本列在主表」时生效。联表继承、组合主键、
 * 脚本列落在子表这些场景定位不到，此时返回 null（退化行为与新生成 key 一致），并打一条 WARN。
 */
@Slf4j
public class HibernateScriptRowAccessor implements ScriptRowAccessor {

    private static final String IDENTIFIER = "^[A-Za-z0-9_$.]+$";

    private final SessionFactoryImplementor sessionFactory;

    private final JdbcOperations jdbcOperations;

    /**
     * 类型#属性 → 查询语句（定位失败时缓存 null，避免每次保存都重复解析）
     */
    private final Map<String, Location> locations = new ConcurrentHashMap<>();

    public HibernateScriptRowAccessor(SessionFactoryImplementor sessionFactory, JdbcOperations jdbcOperations) {
        this.sessionFactory = sessionFactory;
        this.jdbcOperations = jdbcOperations;
    }

    @Override
    public String readScriptKey(Class<?> entityType, Object id, String property) {
        if (entityType == null || id == null || property == null) {
            return null;
        }
        Location location = locations.computeIfAbsent(entityType.getName() + "#" + property,
                ignored -> locate(entityType, property));
        if (location.sql == null) {
            return null;
        }
        try {
            List<String> rows = jdbcOperations.queryForList(location.sql, String.class, id);
            return rows.isEmpty() ? null : rows.get(0);
        } catch (DataAccessException e) {
            log.warn("读取脚本列失败, 将按新脚本处理, entity:{}, property:{}, sql:{}",
                    entityType.getName(), property, location.sql, e);
            return null;
        }
    }

    /**
     * 解析 {@code select 列 from 表 where 主键列 = ?}
     * <p>
     * 三段信息都从映射元模型取，不碰 {@code Joinable} / {@code OuterJoinLoadable}：
     * 属性映射用 {@link EntityPersister#findAttributeMapping(String)}（{@code ManagedMappingType} 的
     * 默认方法，Hibernate 6/7 一致），拿到的 {@link BasicValuedModelPart} 上的
     * {@code getSelectableName()} 就是这一列的物理列名。
     */
    private Location locate(Class<?> entityType, String property) {
        try {
            EntityPersister persister = sessionFactory.getMappingMetamodel().getEntityDescriptor(entityType);
            String[] idColumns = persister.getIdentifierColumnNames();
            String table = persister.getMappedTableDetails().getTableName();
            AttributeMapping attribute = persister.findAttributeMapping(property);
            // 组合主键、公式列（@Formula）、非基本类型属性都没有可用的物理列
            if (idColumns == null || idColumns.length != 1
                    || !(attribute instanceof BasicValuedModelPart basic) || basic.isFormula()) {
                log.warn("脚本列无法定位(需要单主键列 + 基本类型单列属性), entity:{}, property:{}",
                        entityType.getName(), property);
                return Location.unsupported();
            }
            String column = basic.getSelectableName();
            if (!safe(table) || !safe(idColumns[0]) || !safe(column)) {
                log.warn("脚本列名不受支持, table:{}, id:{}, column:{}", table, idColumns[0], column);
                return Location.unsupported();
            }
            return new Location("select " + column + " from " + table + " where " + idColumns[0] + " = ?");
        } catch (RuntimeException e) {
            log.warn("脚本列无法解析, entity:{}, property:{}", entityType.getName(), property, e);
            return Location.unsupported();
        }
    }

    /**
     * 标识符只允许出现在 Hibernate 生成的 SQL 里，仍然做一次白名单校验，防止拼出异常语句
     */
    private boolean safe(String identifier) {
        return identifier != null && identifier.matches(IDENTIFIER);
    }

    private record Location(String sql) {

        private static Location unsupported() {
            return new Location(null);
        }
    }
}
