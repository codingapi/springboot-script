package com.codingapi.script.repository;

import lombok.extern.slf4j.Slf4j;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.persister.entity.EntityPersister;
import org.hibernate.persister.entity.Joinable;
import org.hibernate.persister.entity.OuterJoinLoadable;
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
     */
    private Location locate(Class<?> entityType, String property) {
        try {
            EntityPersister persister = sessionFactory.getMappingMetamodel()
                    .getEntityDescriptor(entityType).getEntityPersister();
            String[] idColumns = persister.getIdentifierColumnNames();
            String[] columns = ((OuterJoinLoadable) persister).getPropertyColumnNames(property);
            if (idColumns == null || idColumns.length != 1 || columns == null || columns.length != 1) {
                log.warn("脚本列无法定位(需要单主键列 + 单脚本列), entity:{}, property:{}",
                        entityType.getName(), property);
                return Location.unsupported();
            }
            String table = ((Joinable) persister).getTableName();
            if (!safe(table) || !safe(idColumns[0]) || !safe(columns[0])) {
                log.warn("脚本列名不受支持, table:{}, id:{}, column:{}", table, idColumns[0], columns[0]);
                return Location.unsupported();
            }
            return new Location("select " + columns[0] + " from " + table + " where " + idColumns[0] + " = ?");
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
