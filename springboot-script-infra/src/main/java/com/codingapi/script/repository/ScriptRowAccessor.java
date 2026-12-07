package com.codingapi.script.repository;

/**
 * 业务行脚本列的读取口。
 * <p>
 * CONTENT 模式（{@code String} 字段）的实体上拿不到 key，key 只存在于业务行的那一列里，
 * 所以「保存时先查历史 key」必须能按主键把这行的旧列值读回来。
 * 这个接口只负责这一件事，实现放在 infra（Hibernate 元数据 + JDBC），
 * 让拦截器不必依赖 Hibernate 的映射模型细节。
 */
public interface ScriptRowAccessor {

    /**
     * 读取业务行当前的脚本列值（脚本 key）
     *
     * @param entityType 实体类型
     * @param id         实体主键，为 null 时返回 null（尚未落库，没有历史）
     * @param property   脚本字段的属性名
     * @return 列里当前的 key；行不存在、列定位失败或列值为空时返回 null
     */
    String readScriptKey(Class<?> entityType, Object id, String property);
}
