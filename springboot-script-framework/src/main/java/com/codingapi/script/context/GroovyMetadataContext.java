package com.codingapi.script.context;

import com.codingapi.script.schema.GroovyMetadata;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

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
     * schema 是否已注册
     *
     * @param type 元数据类型
     * @return 是否存在
     */
    public boolean contains(String type) {
        return type != null && !type.isBlank() && this.metadataMap.containsKey(type);
    }

    /**
     * 运行期扩展已注册的 schema：追加 binds / requests / types，或改描述。
     * <p>
     * 与三个策略 SPI 的区别：策略作用于<b>扫描过程</b>（每次生成都会跑），
     * 这里是作用于<b>已经生成的实例</b>，适合运行期才拿到的信息（租户自定义字段、配置中心下发的类型）。
     * 不会触发持久化 —— 外部来源的数据应在应用启动时重新注入。
     * <p>
     * 只做增量修改，不替换 {@code mainMethod}/{@code returnType}（那两个是构造期固定的）。
     *
     * @param type     元数据类型
     * @param extender 修改动作
     * @return 是否命中已注册的 schema；未注册返回 false
     */
    public boolean extend(String type, Consumer<GroovyMetadata> extender) {
        if (type == null || type.isBlank() || extender == null) {
            return false;
        }
        GroovyMetadata metadata = this.metadataMap.get(type);
        if (metadata == null) {
            return false;
        }
        synchronized (metadata) {
            extender.accept(metadata);
        }
        return true;
    }

    /**
     * 清空（主要供测试使用）
     */
    public void clear() {
        this.metadataMap.clear();
    }
}
