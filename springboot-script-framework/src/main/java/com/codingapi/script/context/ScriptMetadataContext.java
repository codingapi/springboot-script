package com.codingapi.script.context;

import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.repository.ScriptMetadataRepository;
import lombok.Getter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 脚本元数据上下文：按 {@code type} 取元数据的唯一入口。
 * <p>
 * 与旧框架的差异就在这个入参上：旧设计要拿元数据必须持有 {@code GroovyScript}（即一个 key），
 * 于是「没有业务对象就没有元数据」；现在元数据以 type 为主键，
 * 编辑器、执行器、脚本列表都能在没有任何脚本实例的情况下取到类型约束。
 */
public class ScriptMetadataContext {

    private static final Logger log = LoggerFactory.getLogger(ScriptMetadataContext.class);

    @Getter
    private final static ScriptMetadataContext instance = new ScriptMetadataContext();

    private final Map<String, ScriptMetadata> metadataMap = new ConcurrentHashMap<>();

    private final Set<String> missingWarned = ConcurrentHashMap.newKeySet();

    private ScriptMetadataRepository repository;

    private ScriptMetadataContext() {
    }

    /**
     * 注册仓储（持久化实现由 infra 注入）
     *
     * @param repository 元数据仓储
     */
    public void register(ScriptMetadataRepository repository) {
        this.repository = repository;
    }

    /**
     * 注册元数据（仅内存，同类 type 覆盖）
     *
     * @param metadata 元数据
     */
    public void register(ScriptMetadata metadata) {
        if (metadata == null || metadata.getType() == null) {
            return;
        }
        this.metadataMap.put(metadata.getType(), metadata);
    }

    /**
     * 注册并持久化元数据（启动时由声明类扫描后调用，重复执行幂等）
     *
     * @param metadata 元数据
     */
    public void save(ScriptMetadata metadata) {
        register(metadata);
        if (this.repository != null && metadata != null && metadata.getType() != null) {
            this.repository.save(metadata);
        }
    }

    /**
     * 按 type 获取元数据：先内存，未命中回源仓储
     *
     * @param type 元数据类型
     * @return 元数据，不存在返回 null
     */
    public ScriptMetadata getByType(String type) {
        if (type == null || type.isBlank()) {
            return null;
        }
        ScriptMetadata cached = this.metadataMap.get(type);
        if (cached != null) {
            return cached;
        }
        if (this.repository != null) {
            ScriptMetadata loaded = this.repository.getByType(type);
            if (loaded != null) {
                this.metadataMap.put(type, loaded);
                return loaded;
            }
        }
        warnMissing(type);
        return null;
    }

    /**
     * 按 type 获取元数据，不存在时抛异常（执行路径用，避免拿着空方法名去调脚本）
     *
     * @param type 元数据类型
     * @return 元数据
     */
    public ScriptMetadata requireByType(String type) {
        ScriptMetadata metadata = getByType(type);
        if (metadata == null) {
            throw new IllegalStateException("脚本元数据未注册, type:" + type
                    + "。请在标注 @ScriptType(type = \"" + type + "\") 的声明类上定义脚本类型");
        }
        return metadata;
    }

    /**
     * 元数据是否已注册
     *
     * @param type 元数据类型
     * @return 是否存在
     */
    public boolean exists(String type) {
        if (type == null || type.isBlank()) {
            return false;
        }
        if (this.metadataMap.containsKey(type)) {
            return true;
        }
        return this.repository != null && this.repository.getByType(type) != null;
    }

    /**
     * 已注册的元数据列表
     *
     * @return 元数据列表
     */
    public List<ScriptMetadata> list() {
        Collection<ScriptMetadata> values = this.metadataMap.values();
        if (values.isEmpty() && this.repository != null) {
            return this.repository.findAll();
        }
        return new ArrayList<>(values);
    }

    /**
     * 清空内存注册表（主要供测试使用，仓储不受影响）
     */
    public void clear() {
        this.metadataMap.clear();
        this.missingWarned.clear();
    }

    private void warnMissing(String type) {
        if (this.missingWarned.add(type)) {
            log.warn("脚本元数据未找到, type:{}; 该类型的脚本只能按正文执行, 无法获取方法名与出入参", type);
        }
    }
}
