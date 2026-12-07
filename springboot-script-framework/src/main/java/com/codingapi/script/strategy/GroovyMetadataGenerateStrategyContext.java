package com.codingapi.script.strategy;

import com.codingapi.script.schema.GroovyMetadata;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 整体生成策略上下文。
 * <p>
 * 旧框架的入参是 {@code GroovyScript}（必须持有一个脚本 key），
 * 新框架的入参是 {@code type + 声明类} —— 因为元数据已经与脚本实例解耦，
 * 一个 type 的 schema 在「一个脚本都没建」时也应该能生成。
 */
public class GroovyMetadataGenerateStrategyContext {

    @Getter
    private final static GroovyMetadataGenerateStrategyContext instance = new GroovyMetadataGenerateStrategyContext();

    private final List<GroovyMetadataGenerateStrategy> strategies = new CopyOnWriteArrayList<>();

    private GroovyMetadataGenerateStrategyContext() {
    }

    /**
     * 添加生成策略（按注册顺序生效，先注册先匹配）
     *
     * @param strategy 生成策略
     */
    public void addGenerateStrategy(GroovyMetadataGenerateStrategy strategy) {
        if (strategy != null) {
            this.strategies.add(strategy);
        }
    }

    /**
     * 生成 schema：第一个命中且返回非 null 的策略生效
     *
     * @param type        元数据类型
     * @param declaration 声明类
     * @return 编辑器 schema；没有策略接管时返回 null，调用方继续走注解扫描
     */
    public GroovyMetadata generate(String type, Class<?> declaration) {
        for (GroovyMetadataGenerateStrategy strategy : this.strategies) {
            if (strategy.support(type, declaration)) {
                GroovyMetadata metadata = strategy.generate(type, declaration);
                if (metadata != null) {
                    return metadata;
                }
            }
        }
        return null;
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
    public List<GroovyMetadataGenerateStrategy> list() {
        return new ArrayList<>(this.strategies);
    }
}
