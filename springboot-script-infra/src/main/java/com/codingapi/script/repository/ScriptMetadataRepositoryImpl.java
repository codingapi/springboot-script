package com.codingapi.script.repository;

import com.codingapi.script.convert.ScriptMetadataConvertor;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.entity.ScriptMetadataEntity;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcOperations;

import java.util.List;

/**
 * 元数据 JDBC 实现。
 * <p>
 * 与脚本表同构：不依赖 Spring Data JPA，避免「框架自带的实体没被业务侧扫描到」这类装配问题，
 * 表结构仍由 {@link ScriptMetadataEntity} 声明（ddl-auto 建表）。
 */
public class ScriptMetadataRepositoryImpl implements ScriptMetadataRepository {

    private static final String UPSERT_UPDATE =
            "update t_script_metadata set description = ?, method = ?, return_type = ?, binds = ?,"
                    + " requests = ?, tag = ?, remark = ? where type = ?";

    private static final String INSERT =
            "insert into t_script_metadata (type, description, method, return_type, binds, requests, tag, remark)"
                    + " values (?, ?, ?, ?, ?, ?, ?, ?)";

    private static final String SELECT_BY_TYPE =
            "select type, description, method, return_type, binds, requests, tag, remark"
                    + " from t_script_metadata where type = ?";

    private static final String SELECT_ALL =
            "select type, description, method, return_type, binds, requests, tag, remark"
                    + " from t_script_metadata order by type";

    private static final String DELETE_BY_TYPE = "delete from t_script_metadata where type = ?";

    private final JdbcOperations jdbcTemplate;

    public ScriptMetadataRepositoryImpl(JdbcOperations jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void save(ScriptMetadata scriptMetadata) {
        ScriptMetadataEntity entity = ScriptMetadataConvertor.convert(scriptMetadata);
        if (entity == null || entity.getType() == null) {
            return;
        }
        if (update(entity) > 0) {
            return;
        }
        try {
            jdbcTemplate.update(INSERT, entity.getType(), entity.getDescription(), entity.getMethod(),
                    entity.getReturnType(), entity.getBinds(), entity.getRequests(),
                    entity.getTag(), entity.getRemark());
        } catch (DuplicateKeyException e) {
            // 并发下另一条链路已经插入，回退为覆盖
            update(entity);
        }
    }

    @Override
    public ScriptMetadata getByType(String metaType) {
        List<ScriptMetadata> rows = jdbcTemplate.query(SELECT_BY_TYPE, (rs, rowNum) -> mapRow(rs), metaType);
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Override
    public List<ScriptMetadata> findAll() {
        return jdbcTemplate.query(SELECT_ALL, (rs, rowNum) -> mapRow(rs));
    }

    @Override
    public void delete(String metaType) {
        jdbcTemplate.update(DELETE_BY_TYPE, metaType);
    }

    private int update(ScriptMetadataEntity entity) {
        return jdbcTemplate.update(UPSERT_UPDATE, entity.getDescription(), entity.getMethod(),
                entity.getReturnType(), entity.getBinds(), entity.getRequests(),
                entity.getTag(), entity.getRemark(), entity.getType());
    }

    private ScriptMetadata mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        ScriptMetadataEntity entity = new ScriptMetadataEntity();
        entity.setType(rs.getString("type"));
        entity.setDescription(rs.getString("description"));
        entity.setMethod(rs.getString("method"));
        entity.setReturnType(rs.getString("return_type"));
        entity.setBinds(rs.getString("binds"));
        entity.setRequests(rs.getString("requests"));
        entity.setTag(rs.getString("tag"));
        entity.setRemark(rs.getString("remark"));
        return ScriptMetadataConvertor.convert(entity);
    }
}
