package com.codingapi.script.context;

import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.scanner.GroovyMetadataScanner;
import com.codingapi.script.schema.GroovyMetadata;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 脚本元数据上下文：按 {@code type} 取元数据的唯一入口。
 * <p>
 * 与旧框架的差异就在这个入参上：旧设计要拿元数据必须持有 {@code GroovyScript}（即一个 key），
 * 于是「没有业务对象就没有元数据」；现在元数据以 type 为主键，
 * 编辑器、执行器、脚本列表都能在没有任何脚本实例的情况下取到类型约束。
 * <p>
 * <b>纯内存，不落库。</b>元数据由 {@code ScriptMetadataProvider} 在代码里显式定义，
 * 代码即唯一事实来源：启动时收集进内存，之后所有读取都命中内存。
 * 不做持久化的原因有三条：
 * <ol>
 *     <li>落库换不来内存收益 —— 元数据本身只持有 {@link Class} 引用，类元信息已在 JVM 里；
 *     编辑器 schema 是它的派生物，按需现算（见 {@link #schema(String)}），从不常驻。</li>
 *     <li>删除无法同步 —— 类型从 provider 里删掉后，库里的残留行会让
 *     {@link #getByType} 回源出过期元数据，{@link #exists} 误判通过，启动期引用校验被绕过。</li>
 *     <li>多一份副本就多一处漂移 —— 库里的数据若与代码不一致，排查成本远高于「查不到」。</li>
 * </ol>
 */
@Slf4j
public class ScriptMetadataContext {

    @Getter
    private final static ScriptMetadataContext instance = new ScriptMetadataContext();

    private final Map<String, ScriptMetadata> metadataMap = new ConcurrentHashMap<>();

    /**
     * schema 补丁：type → 每次构建 schema 后要重放的修改动作。
     * <p>
     * 只存 lambda，不存 schema 本身 —— schema 每次按需重建，补丁必须能重放。
     */
    private final Map<String, List<Consumer<GroovyMetadata>>> schemaExtenders = new ConcurrentHashMap<>();

    private final Set<String> missingWarned = ConcurrentHashMap.newKeySet();

    private ScriptMetadataContext() {
    }

    /**
     * 注册元数据（同 type 覆盖）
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
     * 按 type 获取元数据
     *
     * @param type 元数据类型
     * @return 元数据，不存在返回 null
     */
    public ScriptMetadata getByType(String type) {
        if (type == null || type.isBlank()) {
            return null;
        }
        ScriptMetadata metadata = this.metadataMap.get(type);
        if (metadata == null) {
            warnMissing(type);
        }
        return metadata;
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
                    + "。请提供 ScriptMetadataProvider Bean, 在其中用 ScriptMetadata.builder(\"" + type + "\") 定义该类型");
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
        return type != null && !type.isBlank() && this.metadataMap.containsKey(type);
    }

    /**
     * 按 type 现算编辑器 schema（绑定对象字段、可调函数、参数说明）。
     * <p>
     * schema 是元数据的<b>派生物</b>：元数据里只有 {@link Class} 引用，类元信息已在 JVM 里，
     * 而 schema 需要额外构建一套数据结构，且只在编辑期被读取、运行时完全不用。
     * 因此不常驻 —— 每次按需由 {@code GroovyMetadataScanner} 反射展开后重放补丁，用完即弃。
     * <p>
     * 实测单次构建在热态约 14 µs，schema 接口是编辑器打开时拉一次的低频调用，成本可忽略；
     * 换来的是「schema 永远与当前元数据一致」，{@link #extend} 改了元数据后不需要再手动同步 schema。
     *
     * @param type 元数据类型
     * @return 编辑器 schema，type 未注册返回 null
     */
    public GroovyMetadata schema(String type) {
        if (type == null || type.isBlank()) {
            return null;
        }
        ScriptMetadata metadata = this.metadataMap.get(type);
        if (metadata == null) {
            return null;
        }
        GroovyMetadata schema = GroovyMetadataScanner.scan(metadata);
        List<Consumer<GroovyMetadata>> extenders = this.schemaExtenders.get(type);
        if (extenders != null) {
            for (Consumer<GroovyMetadata> extender : extenders) {
                extender.accept(schema);
            }
        }
        return schema;
    }

    /**
     * 已注册的元数据列表
     *
     * @return 元数据列表
     */
    public List<ScriptMetadata> list() {
        Collection<ScriptMetadata> values = this.metadataMap.values();
        return new ArrayList<>(values);
    }

    /**
     * 清空内存注册表（主要供测试使用）
     */
    public void clear() {
        this.metadataMap.clear();
        this.schemaExtenders.clear();
        this.missingWarned.clear();
    }

    /**
     * 运行期调整已注册的执行元数据：改方法名、返回类型、绑定/请求对象。
     * <p>
     * schema 由 {@link #schema(String)} 现算，因此改完元数据后编辑器 schema 会自动跟随，
     * 不存在「两层要手动一起改」的裂缝。
     * <p>
     * 只在内存生效，应用重启后由 {@code ScriptMetadataProvider} 重新注入。
     *
     * @param type     元数据类型
     * @param extender 修改动作
     * @return 是否命中已注册的元数据；不存在返回 false
     */
    public boolean extend(String type, Consumer<ScriptMetadata> extender) {
        if (type == null || type.isBlank() || extender == null) {
            return false;
        }
        ScriptMetadata metadata = this.metadataMap.get(type);
        if (metadata == null) {
            return false;
        }
        synchronized (metadata) {
            extender.accept(metadata);
        }
        return true;
    }

    /**
     * 运行期给 schema 追加反射拿不到的信息：租户自定义字段、配置中心下发的类型。
     * <p>
     * 这类字段不在任何 {@link Class} 上，{@link #schema(String)} 的反射展开永远看不到，
     * 所以只能以补丁形式登记，<b>每次构建 schema 后重放</b> —— 补丁只存动作，不存 schema 本身。
     * <p>
     * 只在内存生效，应用重启后需要重新登记。
     *
     * @param type     元数据类型
     * @param extender 修改动作（追加 binds / requests / types，或改描述）
     * @return 是否命中已注册的元数据；不存在返回 false
     */
    public boolean extendSchema(String type, Consumer<GroovyMetadata> extender) {
        if (type == null || type.isBlank() || extender == null) {
            return false;
        }
        if (!this.metadataMap.containsKey(type)) {
            return false;
        }
        this.schemaExtenders.computeIfAbsent(type, key -> new CopyOnWriteArrayList<>()).add(extender);
        return true;
    }

    private void warnMissing(String type) {
        if (this.missingWarned.add(type)) {
            log.warn("脚本元数据未找到, type:{}; 该类型的脚本只能按正文执行, 无法获取方法名与出入参", type);
        }
    }
}
