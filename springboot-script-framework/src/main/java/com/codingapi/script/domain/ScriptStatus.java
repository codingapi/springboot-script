package com.codingapi.script.domain;

/**
 * 脚本行状态。
 * <p>
 * 落库形态是枚举名本身（{@code READY} / {@code DRAFT}），列类型仍是 {@code varchar(16)} ——
 * 枚举只是把「有哪些状态」这件事收进类型里，避免字符串常量到处飘。
 * <p>
 * 状态与 key 的稳定性无关：草稿在创建时就拿到<b>最终</b> key，晋升只改状态、不改 key，
 * 因此业务对象里已保存的 key 永远不会失效。
 */
public enum ScriptStatus {

    /**
     * 正式脚本：可被业务对象引用、可被执行
     */
    READY,

    /**
     * 草稿：编辑器或「新建业务对象时的初始化脚本」暂存，
     * 未被业务对象引用的草稿在超过存活时长后会被清理
     */
    DRAFT;

    /**
     * 是否为草稿
     *
     * @return true 表示草稿
     */
    public boolean isDraft() {
        return this == DRAFT;
    }

    /**
     * 解析数据库里的状态值。
     * <p>
     * null / 空串视为 {@link #READY} —— 升级前的历史行没有 status 列，ddl-auto 只会加一个可空列，
     * 存量行读出来是 null，语义等同于正式脚本，因此不需要为存量数据洗库。
     * <p>
     * 未知值直接抛 {@link IllegalArgumentException}：状态列出现脏数据应当暴露，而不是静默降级成正式脚本。
     *
     * @param value 数据库里的状态值
     * @return 状态；value 为 null 或空串时返回 {@link #READY}
     */
    public static ScriptStatus of(String value) {
        if (value == null || value.isBlank()) {
            return READY;
        }
        return valueOf(value);
    }
}
