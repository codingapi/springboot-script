package com.codingapi.script.domain;

import java.util.Objects;

/**
 * 脚本引用值对象。
 * <p>
 * 设计约束：
 * 1. 正文（content）不可变，修改正文用 {@link #change(String)} 返回新实例
 * —— Hibernate 对带 {@code AttributeConverter} 的属性做脏检查依赖 equals，
 * 原地修改会让新旧值是同一个引用，被判定为「未变更」而漏掉 UPDATE；
 * 2. key 只允许持久化层由 null 单向回填，且幂等（同一对象多次 flush 只能产出一个 key），
 * 因此回填只修改本实例，不产生新对象（否则 Hibernate 的 state 快照里仍是旧值）；
 * 3. 业务代码只接触 {@link #content()}，key 由框架维护。
 */
public final class ScriptKeyRef {

    /**
     * 脚本正文
     */
    private final String content;

    /**
     * 脚本 key，null 表示尚未持久化
     */
    private String key;

    private ScriptKeyRef(String content, String key) {
        this.content = content;
        this.key = key;
    }

    /**
     * 新建脚本（key 为空，落库时生成）
     *
     * @param content 脚本正文
     * @return 脚本引用
     */
    public static ScriptKeyRef of(String content) {
        return new ScriptKeyRef(content, null);
    }

    /**
     * 从库中还原脚本（key 已存在）
     *
     * @param key     脚本 key
     * @param content 脚本正文
     * @return 脚本引用
     */
    public static ScriptKeyRef of(String key, String content) {
        return new ScriptKeyRef(content, key);
    }

    /**
     * 保留 key 替换正文
     *
     * @param content 新的脚本正文
     * @return 新的脚本引用
     */
    public ScriptKeyRef change(String content) {
        return new ScriptKeyRef(content, this.key);
    }

    /**
     * 是否为新建脚本（尚未落库）
     */
    public boolean isNew() {
        return this.key == null;
    }

    /**
     * 回填 key，只允许 null → 值，且必须一致（幂等）
     *
     * @param key 脚本 key
     */
    public void bindKey(String key) {
        if (key == null) {
            throw new IllegalArgumentException("脚本key不能为空");
        }
        if (this.key != null && !this.key.equals(key)) {
            throw new IllegalStateException("脚本key已存在且不一致, current:" + this.key + ", target:" + key);
        }
        this.key = key;
    }

    public String content() {
        return this.content;
    }

    public String key() {
        return this.key;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ScriptKeyRef that)) {
            return false;
        }
        return Objects.equals(content, that.content) && Objects.equals(key, that.key);
    }

    @Override
    public int hashCode() {
        return Objects.hash(content, key);
    }

    @Override
    public String toString() {
        return "ScriptKeyRef{key='" + key + "', content.length=" + (content == null ? 0 : content.length()) + "}";
    }
}
