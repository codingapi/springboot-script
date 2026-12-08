package com.codingapi.script.repository;

import com.codingapi.script.domain.ScriptKeyRef;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 脚本数据仓储（只负责脚本行的增删查，不承担 key 的生成与生命周期）
 * <p>
 * 实现必须满足三条：
 * <ol>
 *     <li>{@link #save} 是 upsert 语义 —— 框架会「每次保存都写一遍」，不区分新增与更新；</li>
 *     <li>写入必须能在 JPA flush 期间安全执行（实体监听器里会调用），
 *     不能在 ORM 的 ActionQueue 上追加动作 —— 那类写入会被静默丢弃；</li>
 *     <li>状态列缺失（历史行）必须当作正式脚本处理，不能因为升级而丢脚本。</li>
 * </ol>
 */
public interface ScriptKeyRefRepository {

    /**
     * 保存脚本（key 已存在则整行覆盖，不存在则新增），并标记为正式脚本
     *
     * @param metaType     元信息类型，可为 null（字段未声明 {@code @GroovyScript(type)} 时）
     * @param scriptKeyRef 脚本引用（key 必须非空）
     */
    void save(String metaType, ScriptKeyRef scriptKeyRef);

    /**
     * 保存草稿。
     * <p>
     * 与 {@link #save} 的区别只有状态：
     * <ul>
     *     <li>key 不存在 → 新增一行，状态为 {@code DRAFT}；</li>
     *     <li>key 已存在 → 只覆盖正文，<b>保留原状态</b>（正式脚本不会因为再次保存而退化为草稿）。</li>
     * </ul>
     * key 在草稿创建时就已固定，晋升不换 key。
     *
     * @param metaType     元信息类型，可为 null
     * @param scriptKeyRef 脚本引用（key 必须非空）
     */
    void saveDraft(String metaType, ScriptKeyRef scriptKeyRef);

    /**
     * 把草稿转为正式脚本（只改状态，不动正文与 key）
     *
     * @param key 脚本 key
     * @return true 表示本次确实发生了状态变更；key 不存在或已是正式脚本时返回 false
     */
    boolean markReady(String key);

    /**
     * 删除更新时间早于指定时刻的草稿（正式脚本不受影响）
     *
     * @param time 时间戳（毫秒），删除 update_time 小于该值的草稿
     * @return 删除行数
     */
    int deleteDraftsBefore(long time);

    /**
     * 只覆盖正文：key 不存在时什么也不做，<b>保持原状态</b>（草稿仍是草稿，正式仍是正式）。
     * <p>
     * 用于兼容旧接口 {@code POST /api/groovy-script/save} 的语义
     * —— 旧接口不负责创建脚本，只负责改已存在脚本的正文。
     *
     * @param metaType     元信息类型，可为 null
     * @param scriptKeyRef 脚本引用（key 必须非空）
     * @return true 表示命中了已有行
     */
    boolean updateContent(String metaType, ScriptKeyRef scriptKeyRef);

    /**
     * 查询脚本行声明的元数据类型
     *
     * @param key 脚本 key
     * @return 元数据类型，脚本不存在或未声明时返回 null
     */
    String getMetaType(String key);

    /**
     * 按 key 获取脚本
     *
     * @param key 脚本 key
     * @return 脚本引用，不存在返回 null
     */
    ScriptKeyRef getByKey(String key);

    /**
     * 删除脚本
     *
     * @param key 脚本 key
     */
    void delete(String key);

    /**
     * 批量保存脚本（upsert 语义）。
     * <p>
     * 默认逐条委托 {@link #save(String, ScriptKeyRef)}，保证已有实现不需要改动；
     * JDBC 实现会覆盖成真正的批量语句。传入的 key 必须非空
     * （新脚本的 key 由上层生成并回填）。
     *
     * @param records 脚本记录，可为空集合
     */
    default void saveAll(Collection<ScriptRecord> records) {
        if (records == null) {
            return;
        }
        for (ScriptRecord record : records) {
            save(record.metaType(), record.ref());
        }
    }

    /**
     * 批量覆盖正文：key 不存在时什么也不做，<b>保持原状态</b>。
     * <p>
     * 是否要求 key 全部存在由上层（严格 replace）先做存在性校验；
     * 本方法只负责写，不把「影响行数为 0」当成 key 不存在的证据 ——
     * 部分数据库在值未变化时也会返回 0。
     *
     * @param records 脚本记录，可为空集合
     */
    default void updateContentAll(Collection<ScriptRecord> records) {
        if (records == null) {
            return;
        }
        for (ScriptRecord record : records) {
            updateContent(record.metaType(), record.ref());
        }
    }

    /**
     * 查询哪些 key 已经存在。
     * <p>
     * 默认逐条查询，JDBC 实现会覆盖成一次 IN 查询。
     * 用于 replace 的写入前校验，不能省略：否则会把「缺行」静默当成成功。
     *
     * @param keys 待查询的 key，可为空集合
     * @return 已存在的 key（保持入参顺序、去重）
     */
    default Set<String> findExistingKeys(Collection<String> keys) {
        Set<String> existing = new LinkedHashSet<>();
        if (keys == null) {
            return existing;
        }
        for (String key : keys) {
            if (key != null && !key.isBlank() && getByKey(key) != null) {
                existing.add(key);
            }
        }
        return existing;
    }

    /**
     * 批量删除脚本。
     *
     * @param keys 脚本 key，可为空集合
     * @return 删除的 key 数量（实现可返回实际影响行数）
     */
    default int deleteAll(Collection<String> keys) {
        if (keys == null) {
            return 0;
        }
        int deleted = 0;
        for (String key : keys) {
            if (key == null || key.isBlank()) {
                continue;
            }
            delete(key);
            deleted++;
        }
        return deleted;
    }
}
