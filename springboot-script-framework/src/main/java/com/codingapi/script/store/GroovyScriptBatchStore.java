package com.codingapi.script.store;

import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.repository.ScriptRecord;
import com.codingapi.script.scanner.ScriptRefField;
import com.codingapi.script.scanner.ScriptRefFieldScanner;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 对象图的脚本批量存储入口（<b>只接受 REF 模式</b>）。
 * <p>
 * 为什么只接受 REF：{@code ScriptKeyRef} 同时携带正文与 key，保存不需要历史 key 回查、
 * 不需要目标模式参数，也不存在「转换后字段类型装不下另一种结构」的问题。
 * 对象图里一旦出现 {@code KEY} / {@code CONTENT} 字段（即使当前值为 null），
 * 所有操作都会在写库前失败，避免静默跳过或把正文当 key。
 * <p>
 * 与 Hibernate 拦截器的分工：
 * <ul>
 *     <li>JPA 实体继续走拦截器，KEY / CONTENT / REF 三种模式行为不变；</li>
 *     <li>本类面向文档型存储（如 {@code @Lob} JSON 聚合）与非 JPA 场景，
 *     由调用方在事务内显式触发，不参与 flush。</li>
 * </ul>
 * 所有方法都使用调用方当前事务：批量写与删除不是独立事务，失败由调用方整体回滚。
 *
 * @param <T> 对象图根类型
 */
public final class GroovyScriptBatchStore<T> {

    private final T target;

    private GroovyScriptBatchStore(T target) {
        this.target = target;
    }

    /**
     * 绑定要操作的对象图（可以是单个对象、集合或数组）
     *
     * @param target 对象图根
     * @param <T>    根类型
     * @return 存储入口
     */
    public static <T> GroovyScriptBatchStore<T> on(T target) {
        if (target == null) {
            throw new IllegalArgumentException("目标对象不能为空");
        }
        return new GroovyScriptBatchStore<>(target);
    }

    /**
     * 批量保存一组对象图（等价于对集合执行一次 {@link #save()}）
     *
     * @param targets 对象图集合
     * @param <T>     元素类型
     * @return 原集合（元素上的 ref 已回填 key）
     */
    public static <T> Collection<T> saveAll(Collection<T> targets) {
        if (targets == null) {
            throw new IllegalArgumentException("目标对象集合不能为空");
        }
        on(targets).save();
        return targets;
    }

    /**
     * upsert：新脚本生成 key 并写行，已有 key 覆盖正文；返回同一对象图。
     *
     * @return 原对象图（新 ref 已回填 key）
     */
    public T save() {
        context().saveAll(records(refFields()));
        return this.target;
    }

    /**
     * 严格覆盖：所有 ref 必须带 key 且脚本行已存在，只改正文、保留原状态。
     * <p>
     * 任一 key 缺失会在写库前失败，不会悄悄新建脚本行。
     *
     * @return 原对象图
     */
    public T replace() {
        context().replaceAll(records(refFields()));
        return this.target;
    }

    /**
     * 删除当前对象图引用的脚本（空 ref、无 key 的 ref 自动跳过）
     *
     * @return 删除数量
     */
    public int delete() {
        return context().deleteAll(keys(refFields()));
    }

    /**
     * 整组替换：保存当前对象图，删除旧对象图中「已消失」的 key。
     * <p>
     * 这是文档更新最常用的入口：节点/策略增删后，当前图 upsert，
     * 旧图独有的 key 批量删除，不会留下悬空脚本行。
     *
     * @param previous 旧对象图；为 null 时退化为 {@link #save()}
     * @return 原对象图（当前图）
     */
    public T sync(Object previous) {
        if (previous == null) {
            return save();
        }
        List<ScriptRefField> currentFields = refFields();
        Set<String> currentKeys = keys(currentFields);
        Set<String> removedKeys = keys(refFields(previous));
        removedKeys.removeAll(currentKeys);

        context().saveAll(records(currentFields));

        // 保存过程中可能生成新 key，重新收集一次当前 key，避免生成值恰好落在待删集合里
        removedKeys.removeAll(keys(refFields()));
        context().deleteAll(removedKeys);
        return this.target;
    }

    /**
     * 按 key 显式批量删除（不扫描对象图）
     *
     * @param keys 脚本 key 集合
     * @return 删除数量
     */
    public static int deleteByKeys(Collection<String> keys) {
        return ScriptKeyRefContext.getInstance().deleteAll(keys);
    }

    private List<ScriptRefField> refFields() {
        return refFields(this.target);
    }

    /**
     * 扫描对象图并强制 REF-only：空值字段也要看见，否则 KEY / CONTENT 约束会随 null 隐式失效。
     */
    private List<ScriptRefField> refFields(Object object) {
        List<ScriptRefField> fields = ScriptRefFieldScanner.scanIncludingEmpty(object);
        for (ScriptRefField field : fields) {
            if (!field.isRefMode()) {
                throw new IllegalStateException("GroovyScriptBatchStore 只接受 REF 模式字段, 不支持 "
                        + field.mode() + ": " + field.describe());
            }
        }
        return fields.stream().filter(field -> field.ref() != null).toList();
    }

    private List<ScriptRecord> records(List<ScriptRefField> fields) {
        return fields.stream()
                .map(field -> new ScriptRecord(field.metaType(), field.ref()))
                .toList();
    }

    private Set<String> keys(List<ScriptRefField> fields) {
        Set<String> keys = new LinkedHashSet<>();
        for (ScriptRefField field : fields) {
            String key = field.ref() == null ? null : field.ref().key();
            if (key != null && !key.isBlank()) {
                keys.add(key);
            }
        }
        return keys;
    }

    private ScriptKeyRefContext context() {
        return ScriptKeyRefContext.getInstance();
    }
}