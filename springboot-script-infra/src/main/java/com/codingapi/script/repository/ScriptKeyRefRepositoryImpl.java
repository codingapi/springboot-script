package com.codingapi.script.repository;

import com.codingapi.script.domain.ScriptKeyRef;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcOperations;

import java.util.List;

/**
 * 脚本表 JDBC 实现。
 * <p>
 * 为什么不让 Spring Data JPA 来写这张表：
 * 实体监听器是在 Hibernate flush 过程中执行的，此时通过 EntityManager 追加的 insert/update
 * 只是进入 ActionQueue，而 ActionQueue 执行时按进入时的长度快照遍历，
 * flush 期间追加的动作不会被执行、还会被清空 —— 表现就是「业务行有 key、脚本行不存在」。
 * 所以在监听器里写脚本只能走 JDBC：拿的是同一个事务绑定的连接，语句立即执行，不存在被丢弃的可能。
 * <p>
 * 表结构仍由 {@code ScriptKeyRefEntity} 声明（ddl-auto 负责建表），本类只做读写。
 */
public class ScriptKeyRefRepositoryImpl implements ScriptKeyRefRepository {

    private static final String UPSERT_UPDATE =
            "update t_script_key set content = ?, meta_type = coalesce(?, meta_type), update_time = ? where id = ?";

    private static final String INSERT =
            "insert into t_script_key (id, meta_type, content, update_time) values (?, ?, ?, ?)";

    private static final String SELECT_BY_KEY = "select id, content from t_script_key where id = ?";

    private static final String DELETE_BY_KEY = "delete from t_script_key where id = ?";

    private final JdbcOperations jdbcTemplate;

    public ScriptKeyRefRepositoryImpl(JdbcOperations jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void save(String metaType, ScriptKeyRef scriptKeyRef) {
        String key = scriptKeyRef.key();
        String content = scriptKeyRef.content() == null ? "" : scriptKeyRef.content();
        long now = System.currentTimeMillis();
        int updated = jdbcTemplate.update(UPSERT_UPDATE, content, metaType, now, key);
        if (updated > 0) {
            return;
        }
        try {
            jdbcTemplate.update(INSERT, key, metaType, content, now);
        } catch (DuplicateKeyException e) {
            // 并发下另一条链路已经插入，回退为覆盖
            jdbcTemplate.update(UPSERT_UPDATE, content, metaType, now, key);
        }
    }

    @Override
    public ScriptKeyRef getByKey(String key) {
        List<ScriptKeyRef> rows = jdbcTemplate.query(SELECT_BY_KEY,
                (rs, rowNum) -> ScriptKeyRef.of(rs.getString("id"), rs.getString("content")), key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Override
    public void delete(String key) {
        jdbcTemplate.update(DELETE_BY_KEY, key);
    }
}
