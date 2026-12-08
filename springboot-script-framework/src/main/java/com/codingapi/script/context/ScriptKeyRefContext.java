package com.codingapi.script.context;

import com.codingapi.script.cache.ScriptCacheSynchronizer;
import com.codingapi.script.cache.ScriptContentCache;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.repository.ScriptKeyRefRepository;
import com.codingapi.script.repository.ScriptRecord;
import com.codingapi.script.scanner.ScriptRefField;
import com.codingapi.script.scanner.ScriptRefFieldScanner;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 脚本数据上下文：key 生命周期的唯一权威。
 * <p>
 * 按字段模式分流（{@code @GroovyScript} 的 {@code mode}）：
 * <ul>
 *     <li><b>REF</b>（{@code ScriptKeyRef} 字段）：写入正文并回填 key；删除业务对象时级联删除脚本；</li>
 *     <li><b>CONTENT</b>（{@code String} 字段，值是正文）：key 不在字段里，由
 *     {@link #persistContent(String, String, String)} 按「历史 key」覆盖或新建；</li>
 *     <li><b>KEY</b>（{@code String} 字段，值是 key）：只把字段值当作已有脚本的引用，
 *     不回填、不写正文、不级联删除 —— 脚本的生命周期由业务自己掌握（可能被多方共享）。</li>
 * </ul>
 * 三种模式可以在同一个聚合里混用，数据库列格式完全一致，因此存量字段可以逐表迁移。
 * <p>
 * 写入策略刻意做成「每次都写」：key 已存在就整行覆盖，不做脏检查。
 * 脏检查要靠调用方（仓储/转换器/监听器）在正确时机触发，一旦漏掉就是静默丢数据；
 * 相比之下多一次 update 的代价可以忽略。
 * <p>
 * 触发时机有三种，互不排斥：
 * <ol>
 *     <li>Hibernate 会话拦截器（默认开启，业务代码零改动）：insert/update 前回填 key 并写入，delete 前清理脚本；</li>
 *     <li>{@code ScriptRepositorySupport}（可选）：在仓储里显式调用，适合非 JPA 场景或需要完全掌控时机的场景；</li>
 *     <li>直接调用本上下文的方法。</li>
 * </ol>
 */
@Slf4j
public class ScriptKeyRefContext {

    @Getter
    private final static ScriptKeyRefContext instance = new ScriptKeyRefContext();

    private ScriptKeyRefRepository scriptKeyRefRepository;

    /**
     * KEY 模式严格校验：字段引用的 key 在库里不存在时直接失败。
     * 默认关闭 —— 存量数据可能先落业务行、后补脚本，关闭时只当引用处理。
     */
    private volatile boolean keyStrict = false;

    /**
     * 正文缓存：读路径本来就要取正文，命中即省一次查询
     */
    private final ScriptContentCache cache = new ScriptContentCache(ScriptContentCache.DEFAULT_MAX_SIZE);

    /**
     * 跨实例失效广播（单实例部署可以不注册）
     */
    private final List<ScriptCacheSynchronizer> synchronizers = new CopyOnWriteArrayList<>();

    private ScriptKeyRefContext() {
    }

    public void register(ScriptKeyRefRepository scriptKeyRefRepository) {
        this.scriptKeyRefRepository = scriptKeyRefRepository;
    }

    /**
     * 注册跨实例失效广播
     *
     * @param synchronizer 广播实现
     */
    public void registerSynchronizer(ScriptCacheSynchronizer synchronizer) {
        if (synchronizer != null) {
            this.synchronizers.add(synchronizer);
        }
    }

    /**
     * 设置 KEY 模式是否严格校验
     *
     * @param keyStrict true 时引用了不存在的 key 会抛异常
     */
    public void setKeyStrict(boolean keyStrict) {
        this.keyStrict = keyStrict;
    }

    /**
     * 调整缓存容量（<=0 使用默认值）
     *
     * @param maxSize 最大条目数
     */
    public void setCacheSize(int maxSize) {
        this.cache.resize(maxSize);
    }

    /**
     * 当前缓存条目数
     *
     * @return 条目数
     */
    public int cacheSize() {
        return this.cache.size();
    }

    /**
     * 失效某个 key 的正文缓存。
     * <p>
     * 两个来源：本实例写入后自失效；其它实例通过 {@link ScriptCacheSynchronizer} 通知后调用。
     *
     * @param key 脚本 key
     */
    public void invalidate(String key) {
        this.cache.evict(key);
    }

    /**
     * 清空正文缓存
     */
    public void clearCache() {
        this.cache.clear();
    }

    /**
     * 扫描目标对象（含子对象与集合元素）上的脚本字段并持久化。
     * <p>
     * 处理 KEY 与 REF 两种模式：KEY 模式把引用到的草稿晋升为正式脚本，
     * 再按 {@link #setKeyStrict(boolean)} 决定是否校验引用存在；REF 模式写入脚本行并回填 key。
     * <p>
     * CONTENT（String 正文）模式不在这里处理：它的 key 需要从业务行的旧列值取回，
     * 只有 Hibernate 拦截器能同时看到「旧列值」与「新正文」，见
     * {@link #persistContent(String, String, String)}。
     *
     * @param target 业务对象（聚合根）
     */
    public void persist(Object target) {
        for (ScriptRefField field : ScriptRefFieldScanner.scan(target)) {
            if (field.isKeyMode()) {
                // KEY 模式被业务对象真正引用，说明草稿已被采纳 —— 就地晋升，key 不变
                promote(field.key());
                validateKeyReference(field);
                continue;
            }
            if (field.isContentMode()) {
                log.debug("CONTENT 模式字段需要历史 key, 跳过对象图通用持久化: {}, 请走实体拦截器", field.describe());
                continue;
            }
            persist(field.metaType(), field.ref());
        }
    }

    /**
     * 持久化 CONTENT 模式字段：有历史 key 就覆盖正文，没有就新建。
     * <p>
     * 「历史 key」由调用方提供 —— 在 JPA 路径上它就是这一行业务行原来的列值
     * （{@code ScriptEntityInterceptor} 通过 {@code ScriptRowAccessor} 按主键回查得到；
     * 拦截器的 {@code previousState} 里是转换后的正文，拿不到 key）。
     * 这样字段里不必携带 key，而 key 也不会因为每次保存而漂移。
     * <p>
     * 历史 key 失效（脚本行被删除）时按原 key 重建，而不是换一个新 key：
     * 业务侧与外部系统记着的 key 永远有效。
     *
     * @param metaType   元信息类型，可为 null
     * @param historyKey 历史 key，为新对象时传 null
     * @param content    脚本正文
     * @return 保存后的脚本引用（key 非空）
     */
    public ScriptKeyRef persistContent(String metaType, String historyKey, String content) {
        String normalized = content == null ? "" : content;
        if (historyKey == null || historyKey.isBlank()) {
            ScriptKeyRef ref = ScriptKeyRef.of(normalized);
            save(metaType, ref);
            log.debug("CONTENT 模式新建脚本完成, metaType:{}, key:{}", metaType, ref.key());
            return ref;
        }
        ScriptKeyRef ref = ScriptKeyRef.of(historyKey, normalized);
        if (!repository().updateContent(metaType, ref)) {
            // 行不在了（被巡检/人工清掉）：按原 key 重建，业务侧持有的 key 不失效
            log.warn("CONTENT 模式历史 key 对应的脚本行不存在, 按原 key 重建, metaType:{}, key:{}", metaType, historyKey);
            repository().save(metaType, ref);
        }
        evictAndBroadcast(historyKey);
        log.debug("CONTENT 模式覆盖完成, metaType:{}, key:{}", metaType, historyKey);
        return ref;
    }

    /**
     * 批量保存脚本（upsert）：key 为空的新脚本先生成 key，再整批写入。
     * <p>
     * 同一个 key 在批内出现多次时只写一次；但如果多个引用携带<b>不同正文</b>，
     * 直接失败而不是任意保留一条 —— 同一 key 对应两份正文本身就是数据错误。
     *
     * @param records 脚本记录，可为空集合
     */
    public void saveAll(Collection<ScriptRecord> records) {
        List<ScriptRecord> batch = prepareBatch(records, true);
        if (batch.isEmpty()) {
            return;
        }
        repository().saveAll(batch);
        for (ScriptRecord record : batch) {
            evictAndBroadcast(record.ref().key());
        }
        log.debug("脚本批量保存完成, size:{}", batch.size());
    }

    /**
     * 批量严格覆盖：所有脚本必须已带 key 且行存在，只改正文、保留状态。
     * <p>
     * 与 {@link #saveAll(Collection)} 的区别：
     * <ul>
     *     <li>不生成新 key，任何 ref 的 key 为空都会在写库前失败；</li>
     *     <li>先查存在性，任一 key 缺失整批失败，不产生半写入；</li>
     *     <li>状态保持原样（草稿仍是草稿），不会因为一次编辑被晋升为正式脚本。</li>
     * </ul>
     *
     * @param records 脚本记录，可为空集合
     */
    public void replaceAll(Collection<ScriptRecord> records) {
        List<ScriptRecord> batch = prepareBatch(records, false);
        if (batch.isEmpty()) {
            return;
        }
        Set<String> keys = new LinkedHashSet<>();
        for (ScriptRecord record : batch) {
            keys.add(record.ref().key());
        }
        Set<String> existing = repository().findExistingKeys(keys);
        List<String> missing = new ArrayList<>();
        for (String key : keys) {
            if (!existing.contains(key)) {
                missing.add(key);
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException("replace 要求脚本行已存在, 缺失 key:" + missing);
        }
        repository().updateContentAll(batch);
        for (String key : keys) {
            evictAndBroadcast(key);
        }
        log.debug("脚本批量覆盖完成, size:{}", batch.size());
    }

    /**
     * 批量删除脚本（空 key 自动忽略，重复 key 只删一次）。
     *
     * @param keys 脚本 key，可为空集合
     * @return 删除数量
     */
    public int deleteAll(Collection<String> keys) {
        Set<String> normalized = normalizeKeys(keys);
        if (normalized.isEmpty()) {
            return 0;
        }
        int deleted = repository().deleteAll(normalized);
        for (String key : normalized) {
            evictAndBroadcast(key);
        }
        log.debug("脚本批量删除完成, size:{}", normalized.size());
        return deleted;
    }

    /**
     * 读取脚本正文（key 失效时降级为空串，不抛异常）
     *
     * @param key 脚本 key，可为 null
     * @return 脚本正文，key 为空或脚本不存在时返回空串
     */
    public String contentOf(String key) {
        if (key == null || key.isBlank()) {
            return "";
        }
        ScriptKeyRef ref = load(key);
        return ref == null || ref.content() == null ? "" : ref.content();
    }

    /**
     * 持久化单个脚本引用：key 为空则生成，key 存在则整行覆盖
     *
     * @param metaType 元信息类型，可为 null
     * @param ref      脚本引用
     */
    public void persist(String metaType, ScriptKeyRef ref) {
        save(metaType, ref);
    }

    /**
     * 保存脚本并返回（新建时 key 已回填到返回对象上）。
     * <p>
     * 编辑器保存走这条路：没有 key 就新建一个，有 key 就覆盖正文。
     *
     * @param metaType 元信息类型，可为 null
     * @param ref      脚本引用
     * @return 保存后的脚本引用（key 非空），入参为 null 时返回 null
     */
    public ScriptKeyRef save(String metaType, ScriptKeyRef ref) {
        if (ref == null) {
            return null;
        }
        if (ref.isNew()) {
            ref.bindKey(ScriptKeyGeneratorContext.getInstance().generate(metaType));
            repository().save(metaType, ref);
            evictAndBroadcast(ref.key());
            log.debug("脚本新建完成, metaType:{}, key:{}", metaType, ref.key());
            return ref;
        }
        repository().save(metaType, ref);
        evictAndBroadcast(ref.key());
        log.debug("脚本覆盖完成, metaType:{}, key:{}", metaType, ref.key());
        return ref;
    }

    /**
     * 保存草稿并返回（新建时 key 已回填）。
     * <p>
     * 草稿解决的是这个场景：<b>新建业务对象时脚本就需要有地方暂存，而业务对象最终可能不保存</b>。
     * 草稿与正式脚本共用同一张表、同一套列，只有状态不同，因此：
     * <ul>
     *     <li>key 在创建草稿时就已固定，编辑正文、后续晋升都不换 key，业务对象里存的 key 永不失效；</li>
     *     <li>业务对象一旦带着这个 key 落库（KEY 模式引用，或 CONTENT 模式持久化正文），
     *     框架就地把它晋升为正式脚本（见 {@link #persist(Object)}）；</li>
     *     <li>始终没被引用的草稿由 {@link #deleteExpiredDrafts(long)} 按存活时长清理，
     *     不会在库里堆积。</li>
     * </ul>
     * 对已存在的 key 再次调用只覆盖正文并保留原状态，正式脚本不会因此退化为草稿。
     *
     * @param metaType 元信息类型，可为 null
     * @param ref      脚本引用
     * @return 保存后的脚本引用（key 非空），入参为 null 时返回 null
     */
    public ScriptKeyRef saveDraft(String metaType, ScriptKeyRef ref) {
        if (ref == null) {
            return null;
        }
        if (ref.isNew()) {
            ref.bindKey(ScriptKeyGeneratorContext.getInstance().generate(metaType));
        }
        repository().saveDraft(metaType, ref);
        evictAndBroadcast(ref.key());
        log.debug("脚本草稿保存完成, metaType:{}, key:{}", metaType, ref.key());
        return ref;
    }

    /**
     * 只覆盖已存在脚本的正文，不改状态、不改 key。
     * <p>
     * 给「脚本已经存在，只想改内容」的调用方用（旧框架 {@code save()} 的语义就是这一条：
     * 不负责创建，只负责改）。key 不存在时返回 false，调用方自己决定是报错还是转成新建。
     *
     * @param metaType 元信息类型，可为 null
     * @param ref      脚本引用
     * @return true 表示命中了已有脚本
     */
    public boolean update(String metaType, ScriptKeyRef ref) {
        if (ref == null || ref.key() == null || ref.key().isBlank()) {
            return false;
        }
        boolean updated = repository().updateContent(metaType, ref);
        if (updated) {
            evictAndBroadcast(ref.key());
        }
        return updated;
    }

    /**
     * 查询某脚本行声明的元数据类型。
     * <p>
     * 只在兼容旧接口时用得到（旧接口以 key 为主键，元数据却挂在 type 上）；
     * 新接口按 type 取元数据，不需要这一步反查。
     *
     * @param key 脚本 key
     * @return 元数据类型，不存在或未声明时返回 null
     */
    public String metaTypeOf(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        return repository().getMetaType(key);
    }

    /**
     * 把草稿晋升为正式脚本（只改状态，不改 key、不改正文）
     *
     * @param key 脚本 key
     * @return true 表示本次确实发生了状态变更；key 不存在或已是正式脚本时返回 false
     */
    public boolean promote(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        boolean promoted = repository().markReady(key);
        if (promoted) {
            evictAndBroadcast(key);
            log.debug("脚本草稿已晋升, key:{}", key);
        }
        return promoted;
    }

    /**
     * 删除超过存活时长仍未被引用的草稿。
     * <p>
     * 正式脚本不受影响：判定条件是「状态是草稿且更新时间早于截止时刻」。
     * 清理会顺手清空本地正文缓存 —— 被删掉的行曾经可能被读取并缓存过。
     *
     * @param ttlMillis 存活时长（毫秒），{@code <=0} 表示不清理，直接返回 0
     * @return 删除行数
     */
    public int deleteExpiredDrafts(long ttlMillis) {
        if (ttlMillis <= 0) {
            return 0;
        }
        long before = System.currentTimeMillis() - ttlMillis;
        int deleted = repository().deleteDraftsBefore(before);
        if (deleted > 0) {
            this.cache.clear();
            log.info("清理过期脚本草稿 {} 条, 截止时间:{}", deleted, before);
        }
        return deleted;
    }

    /**
     * 删除目标对象（含子对象与集合元素）上 REF 模式脚本字段对应的脚本。
     * <p>
     * KEY 模式是「引用」，不在这里删除：同一个 key 可能被多个业务对象共享，
     * 脚本生命周期由业务自己掌握。CONTENT 模式的字段里没有 key，
     * 由拦截器带着历史 key 直接调 {@link #delete(String)}。
     *
     * @param target 业务对象（聚合根）
     */
    public void delete(Object target) {
        for (ScriptRefField field : ScriptRefFieldScanner.scan(target)) {
            if (field.isRefMode()) {
                delete(field.ref().key());
            }
        }
    }

    /**
     * 读取脚本（key 失效时返回 null，不抛异常）
     *
     * @param key 脚本 key
     * @return 脚本引用，不存在返回 null
     */
    public ScriptKeyRef load(String key) {
        if (key == null) {
            return null;
        }
        ScriptKeyRef cached = this.cache.get(key);
        if (cached != null) {
            return cached;
        }
        ScriptKeyRef ref = repository().getByKey(key);
        if (ref == null) {
            log.warn("脚本不存在,已降级为空正文, key:{}", key);
            return null;
        }
        this.cache.put(ref);
        return ref;
    }

    /**
     * 脚本是否存在（走缓存，不产生「降级」告警）
     *
     * @param key 脚本 key
     * @return 是否存在
     */
    public boolean contains(String key) {
        if (key == null) {
            return false;
        }
        if (this.cache.get(key) != null) {
            return true;
        }
        ScriptKeyRef ref = repository().getByKey(key);
        if (ref != null) {
            this.cache.put(ref);
            return true;
        }
        return false;
    }

    /**
     * 删除脚本
     *
     * @param key 脚本 key
     */
    public void delete(String key) {
        if (key == null) {
            return;
        }
        repository().delete(key);
        evictAndBroadcast(key);
        log.debug("脚本删除完成, key:{}", key);
    }

    /**
     * 批量写入前的归一化：过滤空记录、生成新 key、按 key 去重并校验正文一致。
     *
     * @param records      原始记录
     * @param generateKeys 是否允许为新脚本生成 key（save=true，replace=false）
     * @return 去重后的记录（保持首次出现顺序）
     */
    private List<ScriptRecord> prepareBatch(Collection<ScriptRecord> records, boolean generateKeys) {
        Map<String, ScriptRecord> byKey = new LinkedHashMap<>();
        if (records == null) {
            return List.of();
        }
        for (ScriptRecord record : records) {
            if (record == null || record.ref() == null) {
                continue;
            }
            ScriptKeyRef ref = record.ref();
            if (ref.key() == null) {
                if (!generateKeys) {
                    throw new IllegalArgumentException("replace 要求每个脚本都已持久化(key 不能为空), 正文:"
                            + preview(ref.content()));
                }
                ref.bindKey(ScriptKeyGeneratorContext.getInstance().generate(record.metaType()));
            } else if (ref.key().isBlank()) {
                throw new IllegalArgumentException("脚本 key 不能为空白字符串, 正文:" + preview(ref.content()));
            }
            ScriptRecord previous = byKey.putIfAbsent(ref.key(), record);
            if (previous != null && !sameContent(previous.ref(), ref)) {
                throw new IllegalStateException("同一 key 对应多个不同正文, key:" + ref.key());
            }
        }
        return List.copyOf(byKey.values());
    }

    /**
     * 过滤空 key 并去重
     */
    private Set<String> normalizeKeys(Collection<String> keys) {
        Set<String> normalized = new LinkedHashSet<>();
        if (keys == null) {
            return normalized;
        }
        for (String key : keys) {
            if (key != null && !key.isBlank()) {
                normalized.add(key);
            }
        }
        return normalized;
    }

    private boolean sameContent(ScriptKeyRef first, ScriptKeyRef second) {
        String firstContent = first.content() == null ? "" : first.content();
        String secondContent = second.content() == null ? "" : second.content();
        return firstContent.equals(secondContent);
    }

    private String preview(String content) {
        if (content == null) {
            return "null";
        }
        return content.length() <= 64 ? content : content.substring(0, 64) + "...";
    }

    /**
     * 对象是否可能持有脚本字段（浅层判断，供监听器短路）
     *
     * @param target 目标对象
     * @return 是否可能持有脚本字段
     */
    public boolean holdsScript(Object target) {
        return target != null && ScriptRefFieldScanner.hasScriptField(target.getClass());
    }

    /**
     * KEY 模式引用校验（仅在 keyStrict 开启时查库）
     */
    private void validateKeyReference(ScriptRefField field) {
        if (!this.keyStrict) {
            return;
        }
        if (!contains(field.key())) {
            throw new IllegalStateException("KEY 模式引用的脚本不存在, 字段:" + field.describe()
                    + ", key:" + field.key()
                    + "。请先保存脚本, 或关闭 codingapi.script.key-strict");
        }
    }

    /**
     * 写入/删除后：本地缓存立即失效，并广播给其它实例。
     * <p>
     * 刻意不「写缓存」而是「失效缓存」：写操作发生在事务提交前，
     * 若事务回滚，写进缓存的内容就成了库里不存在的脏数据；
     * 失效最多多一次库查询，不会返回错误内容。
     */
    private void evictAndBroadcast(String key) {
        this.cache.evict(key);
        for (ScriptCacheSynchronizer synchronizer : this.synchronizers) {
            try {
                synchronizer.publish(key);
            } catch (RuntimeException e) {
                log.warn("脚本缓存失效广播失败, key:{}, 其它实例可能读到旧正文", key, e);
            }
        }
    }

    private ScriptKeyRefRepository repository() {
        if (this.scriptKeyRefRepository == null) {
            throw new IllegalStateException("ScriptKeyRefRepository 未注册,请调用 ScriptKeyRefContext#register(...)");
        }
        return this.scriptKeyRefRepository;
    }
}
