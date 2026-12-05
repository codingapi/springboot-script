package com.codingapi.script.repository;

import com.codingapi.script.domain.ScriptMetadata;

import java.util.List;

/**
 * 脚本元数据仓储（元数据来自启动扫描的声明类，仓储只负责持久化与查询）
 */
public interface ScriptMetadataRepository {

    /**
     * 保存元数据（同 type 覆盖，启动注册需幂等）
     *
     * @param scriptMetadata 元数据
     */
    void save(ScriptMetadata scriptMetadata);

    /**
     * 按 type 获取元数据
     *
     * @param metaType 元数据类型
     * @return 元数据，不存在返回 null
     */
    ScriptMetadata getByType(String metaType);

    /**
     * 全部元数据
     *
     * @return 元数据列表
     */
    List<ScriptMetadata> findAll();

    /**
     * 删除元数据
     *
     * @param metaType 元数据类型
     */
    void delete(String metaType);
}
