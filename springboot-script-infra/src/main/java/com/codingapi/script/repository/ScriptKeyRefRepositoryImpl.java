package com.codingapi.script.repository;

import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.domain.ScriptStatus;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcOperations;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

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
            "update t_script_key set content = ?, meta_type = coalesce(?, meta_type), update_time = ?, status = ? where id = ?";

    private static final String INSERT =
            "insert into t_script_key (id, meta_type, content, update_time, status) values (?, ?, ?, ?, ?)";

    /**
     * 只覆盖正文，保留原状态（正式脚本不会因为再次保存而退化为草稿）
     */
    private static final String UPDATE_CONTENT =
            "update t_script_key set content = ?, meta_type = coalesce(?, meta_type), update_time = ? where id = ?";

    /**
     * 只改状态，不动正文与 key —— 晋升不影响业务对象里已保存的 key
     */
    private static final String MARK_READY =
            "update t_script_key set status = ? where id = ? and (status is null or status <> ?)";

    private static final String DELETE_EXPIRED_DRAFTS =
            "delete from t_script_key where status = ? and update_time < ?";

    private static final String SELECT_BY_KEY = "select id, content from t_script_key where id = ?";

    private static final String SELECT_META_TYPE = "select meta_type from t_script_key where id = ?";

    private static final String DELETE_BY_KEY = "delete from t_script_key where id = ?";

    private static final String SELECT_EXISTING_KEYS = "select id from t_script_key where id in (%s)";

    private static final String DELETE_IN = "delete from t_script_key where id in (%s)";

    /**
     * 单批语句数量上限，避免 IN 列表与 JDBC batch 过大
     */
    private static final int BATCH_SIZE = 500;

    private final JdbcOperations jdbcTemplate;

    public ScriptKeyRefRepositoryImpl(JdbcOperations jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void save(String metaType, ScriptKeyRef scriptKeyRef) {
        upsert(metaType, scriptKeyRef, ScriptStatus.READY);
    }

    @Override
    public void saveDraft(String metaType, ScriptKeyRef scriptKeyRef) {
        if (updateContent(metaType, scriptKeyRef)) {
            return;
        }
        String key = scriptKeyRef.key();
        String content = scriptKeyRef.content() == null ? "" : scriptKeyRef.content();
        try {
            jdbcTemplate.update(INSERT, key, metaType, content, System.currentTimeMillis(), ScriptStatus.DRAFT.name());
        } catch (DuplicateKeyException e) {
            // 并发下另一条链路已经插入，回退为覆盖
            updateContent(metaType, scriptKeyRef);
        }
    }

    @Override
    public boolean updateContent(String metaType, ScriptKeyRef scriptKeyRef) {
        String content = scriptKeyRef.content() == null ? "" : scriptKeyRef.content();
        return jdbcTemplate.update(UPDATE_CONTENT, content, metaType, System.currentTimeMillis(),
                scriptKeyRef.key()) > 0;
    }

    /**
     * 批量 upsert：先整批 update，未命中的再判断是真缺失还是「值未变化返回 0」。
     * <p>
     * 不能直接以 update 影响行数为 0 判定缺失：MySQL 默认在值未变化时也返回 0。
     * 所以对 0 行的记录再查一次存在性，只有确实不存在的才 insert；
     * insert 与并发写入撞主键时回退为逐条 update。
     */
    @Override
    public void saveAll(Collection<ScriptRecord> records) {
        List<ScriptRecord> batch = distinct(records);
        if (batch.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        int[] affected = jdbcTemplate.batchUpdate(UPSERT_UPDATE, updateArgs(batch, now));
        List<ScriptRecord> missed = new ArrayList<>();
        for (int i = 0; i < affected.length; i++) {
            if (affected[i] == 0) {
                missed.add(batch.get(i));
            }
        }
        if (missed.isEmpty()) {
            return;
        }
        Set<String> existing = findExistingKeys(missed.stream().map(record -> record.ref().key()).toList());
        List<ScriptRecord> inserts = new ArrayList<>();
        for (ScriptRecord record : missed) {
            if (!existing.contains(record.ref().key())) {
                inserts.add(record);
            }
        }
        if (inserts.isEmpty()) {
            return;
        }
        try {
            jdbcTemplate.batchUpdate(INSERT, insertArgs(inserts, now));
        } catch (DuplicateKeyException e) {
            // 并发链路先插入了同一 key：回退为逐条 upsert，避免整批失败
            for (ScriptRecord record : inserts) {
                upsert(record.metaType(), record.ref(), ScriptStatus.READY);
            }
        }
    }

    @Override
    public void updateContentAll(Collection<ScriptRecord> records) {
        List<ScriptRecord> batch = distinct(records);
        if (batch.isEmpty()) {
            return;
        }
        jdbcTemplate.batchUpdate(UPDATE_CONTENT, contentArgs(batch, System.currentTimeMillis()));
    }

    @Override
    public Set<String> findExistingKeys(Collection<String> keys) {
        Set<String> normalized = normalizeKeys(keys);
        Set<String> existing = new LinkedHashSet<>();
        if (normalized.isEmpty()) {
            return existing;
        }
        for (List<String> chunk : partition(new ArrayList<>(normalized))) {
            String sql = String.format(SELECT_EXISTING_KEYS, placeholders(chunk.size()));
            existing.addAll(jdbcTemplate.queryForList(sql, String.class, chunk.toArray()));
        }
        return existing;
    }

    @Override
    public int deleteAll(Collection<String> keys) {
        Set<String> normalized = normalizeKeys(keys);
        if (normalized.isEmpty()) {
            return 0;
        }
        int deleted = 0;
        for (List<String> chunk : partition(new ArrayList<>(normalized))) {
            String sql = String.format(DELETE_IN, placeholders(chunk.size()));
            deleted += jdbcTemplate.update(sql, chunk.toArray());
        }
        return deleted;
    }

    @Override
    public String getMetaType(String key) {
        List<String> rows = jdbcTemplate.queryForList(SELECT_META_TYPE, String.class, key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Override
    public boolean markReady(String key) {
        return jdbcTemplate.update(MARK_READY, ScriptStatus.READY.name(), key, ScriptStatus.READY.name()) > 0;
    }

    @Override
    public int deleteDraftsBefore(long time) {
        return jdbcTemplate.update(DELETE_EXPIRED_DRAFTS, ScriptStatus.DRAFT.name(), time);
    }

    /**
     * 按 key 去重；同一 key 携带不同正文属于数据错误，直接失败。
     */
    private List<ScriptRecord> distinct(Collection<ScriptRecord> records) {
        if (records == null || records.isEmpty()) {
            return List.of();
        }
        Map<String, ScriptRecord> byKey = new LinkedHashMap<>();
        for (ScriptRecord record : records) {
            if (record == null || record.ref() == null) {
                continue;
            }
            String key = record.ref().key();
            if (key == null || key.isBlank()) {
                throw new IllegalArgumentException("脚本 key 不能为空");
            }
            ScriptRecord previous = byKey.putIfAbsent(key, record);
            if (previous != null && !Objects.equals(content(previous.ref()), content(record.ref()))) {
                throw new IllegalStateException("同一 key 对应多个不同正文, key:" + key);
            }
        }
        return List.copyOf(byKey.values());
    }

    private Set<String> normalizeKeys(Collection<String> keys) {
        Set<String> normalized = new LinkedHashSet<>();
        if (keys == null) {
            return normalized;
        }
        for (String key : keys) {
            if (key != null && !key.isBlank()) {
                normalized.add(key);
            }
        }
        return normalized;
    }

    private List<Object[]> updateArgs(List<ScriptRecord> records, long now) {
        List<Object[]> args = new ArrayList<>(records.size());
        for (ScriptRecord record : records) {
            ScriptKeyRef ref = record.ref();
            args.add(new Object[]{content(ref), record.metaType(), now, ScriptStatus.READY.name(), ref.key()});
        }
        return args;
    }

    private List<Object[]> insertArgs(List<ScriptRecord> records, long now) {
        List<Object[]> args = new ArrayList<>(records.size());
        for (ScriptRecord record : records) {
            ScriptKeyRef ref = record.ref();
            args.add(new Object[]{ref.key(), record.metaType(), content(ref), now, ScriptStatus.READY.name()});
        }
        return args;
    }

    private List<Object[]> contentArgs(List<ScriptRecord> records, long now) {
        List<Object[]> args = new ArrayList<>(records.size());
        for (ScriptRecord record : records) {
            ScriptKeyRef ref = record.ref();
            args.add(new Object[]{content(ref), record.metaType(), now, ref.key()});
        }
        return args;
    }

    private String content(ScriptKeyRef ref) {
        return ref.content() == null ? "" : ref.content();
    }

    private List<List<String>> partition(List<String> keys) {
        List<List<String>> chunks = new ArrayList<>();
        for (int i = 0; i < keys.size(); i += BATCH_SIZE) {
            chunks.add(keys.subList(i, Math.min(i + BATCH_SIZE, keys.size())));
        }
        return chunks;
    }

    private String placeholders(int size) {
        return String.join(",", Collections.nCopies(size, "?"));
    }

    /**
     * 状态以枚举名落库（{@code READY} / {@code DRAFT}），列类型仍是 varchar。
     */
    private void upsert(String metaType, ScriptKeyRef scriptKeyRef, ScriptStatus status) {
        String key = scriptKeyRef.key();
        String content = scriptKeyRef.content() == null ? "" : scriptKeyRef.content();
        long now = System.currentTimeMillis();
        int updated = jdbcTemplate.update(UPSERT_UPDATE, content, metaType, now, status.name(), key);
        if (updated > 0) {
            return;
        }
        try {
            jdbcTemplate.update(INSERT, key, metaType, content, now, status.name());
        } catch (DuplicateKeyException e) {
            // 并发下另一条链路已经插入，回退为覆盖
            jdbcTemplate.update(UPSERT_UPDATE, content, metaType, now, status.name(), key);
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
