package com.codingapi.script.domain;

/**
 * 脚本行状态。
 * <p>
 * 只有两种状态，用字符串常量而不是枚举，原因有两个：
 * <ol>
 *     <li>仓储实现是 JDBC，直接拼进 SQL 不需要转换；</li>
 *     <li>历史数据（升级前的行）没有状态列，值为 null，语义等同于 {@link #READY}
 *     —— 用 {@code "DRAFT".equals(status)} 判断即可，不需要为存量数据洗库。</li>
 * </ol>
 * 状态与 key 的稳定性无关：草稿在创建时就拿到<b>最终</b> key，晋升只改状态、不改 key，
 * 因此业务对象里已保存的 key 永远不会失效。
 */
public final class ScriptStatus {

    /**
     * 正式脚本：可被业务对象引用、可被执行
     */
    public static final String READY = "READY";

    /**
     * 草稿：编辑器或「新建业务对象时的初始化脚本」暂存，
     * 未被业务对象引用的草稿在超过存活时长后会被清理
     */
    public static final String DRAFT = "DRAFT";

    private ScriptStatus() {
    }

    /**
     * 是否为草稿（null 视为正式，兼容升级前的历史行）
     *
     * @param status 状态值
     * @return true 表示草稿
     */
    public static boolean isDraft(String status) {
        return DRAFT.equals(status);
    }
}
