package com.codingapi.script.context;

import com.codingapi.script.schema.GroovyMetadata;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 编辑器 schema 上下文：type → 前端可渲染的类型结构。
 * <p>
 * 供接口层按 type 拉取（脚本列表、参数提示、类型字段说明），
 * 与 {@link ScriptMetadataContext} 同源但不承担执行职责。
 */
public class GroovyMetadataContext {

    @Getter
    private final static GroovyMetadataContext instance = new GroovyMetadataContext();

    private final Map<String, GroovyMetadata> metadataMap = new ConcurrentHashMap<>();

    private GroovyMetadataContext() {
    }

    /**
     * 注册 schema（同 type 覆盖）
     *
     * @param type    元数据类型
     * @param metadata 编辑器 schema
     */
    public void register(String type, GroovyMetadata metadata) {
        if (type == null || type.isBlank() || metadata == null) {
            return;
        }
        this.metadataMap.put(type, metadata);
    }

    /**
     * 按 type 获取 schema
     *
     * @param type 元数据类型
     * @return 编辑器 schema，不存在返回 null
     */
    public GroovyMetadata getByType(String type) {
        if (type == null || type.isBlank()) {
            return null;
        }
        return this.metadataMap.get(type);
    }

    /**
     * 全部 schema
     *
     * @return schema 列表
     */
    public List<GroovyMetadata> list() {
        return new ArrayList<>(this.metadataMap.values());
    }

    /**
     * 清空（主要供测试使用）
     */
    public void clear() {
        this.metadataMap.clear();
    }
}
