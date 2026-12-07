package com.codingapi.script.strategy;

import lombok.Getter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 类型映射上下文。
 * <p>
 * 与旧框架同名同语义，唯一变化是去掉了 {@code GroovyScript} 参数 ——
 * 新框架的 schema 生成以「声明类 + type」为锚点，不再依赖某个脚本实例。
 * <p>
 * 使用 {@link CopyOnWriteArrayList}：映射在启动期注册、在扫描期高频读取，
 * 运行期偶尔追加，读多写少。
 */
public class ScriptTypeMappingContext {

    @Getter
    private final static ScriptTypeMappingContext instance = new ScriptTypeMappingContext();

    private final List<ScriptTypeMapping> mappings = new CopyOnWriteArrayList<>();

    private ScriptTypeMappingContext() {
    }

    /**
     * 添加类型映射（按注册顺序生效，先注册先匹配）
     *
     * @param mapping 映射策略
     */
    public void addMapping(ScriptTypeMapping mapping) {
        if (mapping != null) {
            this.mappings.add(mapping);
        }
    }

    /**
     * 映射类型
     *
     * @param target 原始类型，可为 null
     * @return 目标类型；没有策略命中时原样返回
     */
    public Class<?> mapping(Class<?> target) {
        if (target == null) {
            return null;
        }
        for (ScriptTypeMapping mapping : this.mappings) {
            if (mapping.support(target)) {
                Class<?> mapped = mapping.mapping(target);
                return mapped == null ? target : mapped;
            }
        }
        return target;
    }

    /**
     * 已注册的映射数量
     *
     * @return 数量
     */
    public int size() {
        return this.mappings.size();
    }

    /**
     * 清空策略（主要供测试与热重载使用）
     */
    public void clear() {
        this.mappings.clear();
    }

    /**
     * 当前策略快照（排查「为什么类型被换掉了」时用）
     *
     * @return 策略列表
     */
    public List<ScriptTypeMapping> list() {
        return new ArrayList<>(this.mappings);
    }
}
