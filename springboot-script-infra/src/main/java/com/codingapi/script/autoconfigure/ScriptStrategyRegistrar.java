package com.codingapi.script.autoconfigure;

import com.codingapi.script.strategy.GroovyMetadataGenerateStrategy;
import com.codingapi.script.strategy.GroovyMetadataGenerateStrategyContext;
import com.codingapi.script.strategy.GroovyTypeFixStrategy;
import com.codingapi.script.strategy.GroovyTypeFixStrategyContext;
import com.codingapi.script.strategy.ScriptTypeMapping;
import com.codingapi.script.strategy.ScriptTypeMappingContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 把容器里的策略 Bean 收集到三个静态上下文。
 * <p>
 * 为什么需要这一步：上下文是静态单例（framework 不依赖 Spring，扫描器是静态方法），
 * 而策略通常写成 {@code @Bean}。这里做一个单向桥接 —— 容器 → 上下文，不反向依赖。
 * <p>
 * 收集时机是 {@link InitializingBean}，早于 {@code ScriptMetadataRegistrar}（{@code ApplicationRunner}），
 * 所以启动扫描时策略一定已经就绪。{@code orderedStream()} 保证 {@code @Order} 生效，
 * 因为「先注册先匹配」的语义依赖顺序。
 */
@Slf4j
public class ScriptStrategyRegistrar implements InitializingBean {

    private final ObjectProvider<GroovyMetadataGenerateStrategy> generateStrategies;

    private final ObjectProvider<GroovyTypeFixStrategy> fixStrategies;

    private final ObjectProvider<ScriptTypeMapping> mappings;

    public ScriptStrategyRegistrar(ObjectProvider<GroovyMetadataGenerateStrategy> generateStrategies,
                                   ObjectProvider<GroovyTypeFixStrategy> fixStrategies,
                                   ObjectProvider<ScriptTypeMapping> mappings) {
        this.generateStrategies = generateStrategies;
        this.fixStrategies = fixStrategies;
        this.mappings = mappings;
    }

    @Override
    public void afterPropertiesSet() {
        int generate = 0;
        for (GroovyMetadataGenerateStrategy strategy : this.generateStrategies.orderedStream().toList()) {
            GroovyMetadataGenerateStrategyContext.getInstance().addGenerateStrategy(strategy);
            generate++;
        }
        int fix = 0;
        for (GroovyTypeFixStrategy strategy : this.fixStrategies.orderedStream().toList()) {
            GroovyTypeFixStrategyContext.getInstance().addFixStrategy(strategy);
            fix++;
        }
        int mapping = 0;
        for (ScriptTypeMapping strategy : this.mappings.orderedStream().toList()) {
            ScriptTypeMappingContext.getInstance().addMapping(strategy);
            mapping++;
        }
        if (generate + fix + mapping > 0) {
            log.info("脚本元数据扩展策略注册完成, 生成:{}, 类型修正:{}, 类型映射:{}", generate, fix, mapping);
        }
    }
}
