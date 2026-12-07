package com.codingapi.script.strategy;

import com.codingapi.script.schema.GroovyType;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 类型修正上下文。
 * <p>
 * 与旧框架同名同语义，去掉了 {@code GroovyScript} 参数（新框架没有脚本实例这一层）。
 */
public class GroovyTypeFixStrategyContext {

    @Getter
    private final static GroovyTypeFixStrategyContext instance = new GroovyTypeFixStrategyContext();

    private final List<GroovyTypeFixStrategy> strategies = new CopyOnWriteArrayList<>();

    private GroovyTypeFixStrategyContext() {
    }

    /**
     * 添加修正策略
     *
     * @param strategy 修正策略
     */
    public void addFixStrategy(GroovyTypeFixStrategy strategy) {
        if (strategy != null) {
            this.strategies.add(strategy);
        }
    }

    /**
     * 依次应用所有命中策略
     *
     * @param clazz      被扫描的类
     * @param groovyType 已扫描出的类型结构
     */
    public void fix(Class<?> clazz, GroovyType groovyType) {
        if (clazz == null || groovyType == null) {
            return;
        }
        for (GroovyTypeFixStrategy strategy : this.strategies) {
            if (strategy.support(clazz)) {
                strategy.fix(clazz, groovyType);
            }
        }
    }

    /**
     * 已注册的策略数量
     *
     * @return 数量
     */
    public int size() {
        return this.strategies.size();
    }

    /**
     * 清空策略（主要供测试与热重载使用）
     */
    public void clear() {
        this.strategies.clear();
    }

    /**
     * 当前策略快照
     *
     * @return 策略列表
     */
    public List<GroovyTypeFixStrategy> list() {
        return new ArrayList<>(this.strategies);
    }
}
