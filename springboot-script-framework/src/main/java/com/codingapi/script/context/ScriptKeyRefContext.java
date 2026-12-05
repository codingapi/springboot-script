package com.codingapi.script.context;

import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.repository.ScriptKeyRefRepository;
import com.codingapi.script.scanner.ScriptRefFieldScanner;
import lombok.Getter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 脚本数据上下文：key 生命周期的唯一权威。
 * <p>
 * 写入策略刻意做成「每次都写」：key 已存在就整行覆盖，不做脏检查。
 * 脏检查要靠调用方（仓储/转换器/监听器）在正确时机触发，一旦漏掉就是静默丢数据；
 * 相比之下多一次 update 的代价可以忽略。
 * <p>
 * 触发时机有三种，互不排斥：
 * <ol>
 *     <li>JPA 实体监听器（默认开启，业务代码零改动）：insert/update 前回填 key 并写入，delete 前清理脚本；</li>
 *     <li>{@code ScriptRepositorySupport}（可选）：在仓储里显式调用，适合非 JPA 场景或需要完全掌控时机的场景；</li>
 *     <li>直接调用本上下文的方法。</li>
 * </ol>
 */
public class ScriptKeyRefContext {

    private static final Logger log = LoggerFactory.getLogger(ScriptKeyRefContext.class);

    @Getter
    private final static ScriptKeyRefContext instance = new ScriptKeyRefContext();

    private ScriptKeyRefRepository scriptKeyRefRepository;

    private ScriptKeyRefContext() {
    }

    public void register(ScriptKeyRefRepository scriptKeyRefRepository) {
        this.scriptKeyRefRepository = scriptKeyRefRepository;
    }

    /**
     * 扫描目标对象（含子对象与集合元素）上的脚本字段并持久化
     *
     * @param target 业务对象（聚合根）
     */
    public void persist(Object target) {
        for (var field : ScriptRefFieldScanner.scan(target)) {
            persist(field.metaType(), field.ref());
        }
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
            log.debug("脚本新建完成, metaType:{}, key:{}", metaType, ref.key());
            return ref;
        }
        repository().save(metaType, ref);
        log.debug("脚本覆盖完成, metaType:{}, key:{}", metaType, ref.key());
        return ref;
    }

    /**
     * 删除目标对象（含子对象与集合元素）上脚本字段对应的脚本
     *
     * @param target 业务对象（聚合根）
     */
    public void delete(Object target) {
        for (var field : ScriptRefFieldScanner.scan(target)) {
            delete(field.ref().key());
        }
    }

    /**
     * 读取脚本（key 失效时降级为空正文，不抛异常）
     *
     * @param key 脚本 key
     * @return 脚本引用，key 为空返回 null
     */
    public ScriptKeyRef load(String key) {
        if (key == null) {
            return null;
        }
        ScriptKeyRef ref = repository().getByKey(key);
        if (ref == null) {
            log.warn("脚本不存在,已降级为空正文, key:{}", key);
        }
        return ref;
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
        log.debug("脚本删除完成, key:{}", key);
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

    private ScriptKeyRefRepository repository() {
        if (this.scriptKeyRefRepository == null) {
            throw new IllegalStateException("ScriptKeyRefRepository 未注册,请调用 ScriptKeyRefContext#register(...)");
        }
        return this.scriptKeyRefRepository;
    }
}
