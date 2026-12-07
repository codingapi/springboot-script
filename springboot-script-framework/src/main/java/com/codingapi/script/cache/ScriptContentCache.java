package com.codingapi.script.cache;

import com.codingapi.script.domain.ScriptKeyRef;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 脚本正文 LRU 缓存。
 * <p>
 * 为什么需要它：<b>读路径本来就要取正文</b>（要么一次 select，要么一次缓存命中），
 * 列表页逐行渲染脚本时这个开销会被放大。
 * <p>
 * 写入/删除后是<b>失效</b>而不是写缓存：写操作发生在事务提交前，
 * 此时写缓存而事务回滚，缓存里就留下库里不存在的正文；失效最多多一次库查询。
 * <p>
 * 缓存里存的是快照（key + content），不是业务对象持有的同一实例 ——
 * 业务侧 {@code change()} 换正文后，缓存里的旧快照不会被意外改动。
 */
public class ScriptContentCache {

    public static final int DEFAULT_MAX_SIZE = 1000;

    private final Object lock = new Object();

    private Map<String, ScriptKeyRef> cache;

    private int maxSize;

    public ScriptContentCache(int maxSize) {
        this.maxSize = normalize(maxSize);
        this.cache = newCache(this.maxSize);
    }

    /**
     * 取缓存
     *
     * @param key 脚本 key
     * @return 脚本快照，未命中返回 null
     */
    public ScriptKeyRef get(String key) {
        if (key == null) {
            return null;
        }
        synchronized (this.lock) {
            return this.cache.get(key);
        }
    }

    /**
     * 写入缓存（存快照）
     *
     * @param ref 脚本引用
     */
    public void put(ScriptKeyRef ref) {
        if (ref == null || ref.key() == null) {
            return;
        }
        ScriptKeyRef snapshot = ScriptKeyRef.of(ref.key(), ref.content());
        synchronized (this.lock) {
            this.cache.put(ref.key(), snapshot);
        }
    }

    /**
     * 失效单个 key
     *
     * @param key 脚本 key
     */
    public void evict(String key) {
        if (key == null) {
            return;
        }
        synchronized (this.lock) {
            this.cache.remove(key);
        }
    }

    /**
     * 清空
     */
    public void clear() {
        synchronized (this.lock) {
            this.cache.clear();
        }
    }

    /**
     * 当前缓存条目数
     *
     * @return 条目数
     */
    public int size() {
        synchronized (this.lock) {
            return this.cache.size();
        }
    }

    /**
     * 调整容量（重建缓存，容量变化后旧条目失去保留价值）
     *
     * @param maxSize 最大条目数
     */
    public void resize(int maxSize) {
        synchronized (this.lock) {
            this.maxSize = normalize(maxSize);
            this.cache = newCache(this.maxSize);
        }
    }

    public int getMaxSize() {
        synchronized (this.lock) {
            return this.maxSize;
        }
    }

    private static int normalize(int maxSize) {
        return maxSize <= 0 ? DEFAULT_MAX_SIZE : maxSize;
    }

    private static Map<String, ScriptKeyRef> newCache(int maxSize) {
        return new LinkedHashMap<>(16, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, ScriptKeyRef> eldest) {
                return size() > maxSize;
            }
        };
    }
}
