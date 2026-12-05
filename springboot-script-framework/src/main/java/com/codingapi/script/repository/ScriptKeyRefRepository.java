package com.codingapi.script.repository;

import com.codingapi.script.domain.ScriptKeyRef;

/**
 * 脚本数据仓储（只负责脚本行的增删查，不承担 key 的生成与生命周期）
 * <p>
 * 实现必须满足两条：
 * <ol>
 *     <li>{@link #save} 是 upsert 语义 —— 框架会「每次保存都写一遍」，不区分新增与更新；</li>
 *     <li>写入必须能在 JPA flush 期间安全执行（实体监听器里会调用），
 *     不能在 ORM 的 ActionQueue 上追加动作 —— 那类写入会被静默丢弃。</li>
 * </ol>
 */
public interface ScriptKeyRefRepository {

    /**
     * 保存脚本（key 已存在则整行覆盖，不存在则新增）
     *
     * @param metaType     元信息类型，可为 null（字段未声明 {@code @GroovyScript(type)} 时）
     * @param scriptKeyRef 脚本引用（key 必须非空）
     */
    void save(String metaType, ScriptKeyRef scriptKeyRef);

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
}
