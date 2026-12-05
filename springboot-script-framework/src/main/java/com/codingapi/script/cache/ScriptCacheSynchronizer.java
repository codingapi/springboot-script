package com.codingapi.script.cache;

/**
 * 跨实例缓存失效广播。
 * <p>
 * 单实例部署不需要它（本进程写入后本地缓存已失效）；多实例部署时由业务接入
 * Redis / MQ / 配置中心等通道：本实例写脚本后 {@link #publish(String)} 广播 key，
 * 其它实例收到消息后调用 {@code ScriptKeyRefContext#invalidate(key)}。
 * <p>
 * 刻意不做「发布正文」而是「发布 key 失效」：正文可能很大，且失效语义更安全
 * （漏掉一条消息最多多读一次库，不会读到错误内容）。
 */
public interface ScriptCacheSynchronizer {

    /**
     * 广播某个脚本 key 已变更
     *
     * @param key 脚本 key
     */
    void publish(String key);
}
