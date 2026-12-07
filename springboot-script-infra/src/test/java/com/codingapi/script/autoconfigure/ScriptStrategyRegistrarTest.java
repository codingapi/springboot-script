package com.codingapi.script.autoconfigure;

import com.codingapi.script.schema.GroovyMetadata;
import com.codingapi.script.schema.GroovyType;
import com.codingapi.script.strategy.GroovyMetadataGenerateStrategy;
import com.codingapi.script.strategy.GroovyMetadataGenerateStrategyContext;
import com.codingapi.script.strategy.GroovyTypeFixStrategy;
import com.codingapi.script.strategy.GroovyTypeFixStrategyContext;
import com.codingapi.script.strategy.ScriptTypeMapping;
import com.codingapi.script.strategy.ScriptTypeMappingContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 策略 Bean → 静态上下文的桥接：容器里声明策略，启动后扫描器就能用上
 */
public class ScriptStrategyRegistrarTest {

    @Configuration
    static class StrategyConfig {

        @Bean
        public GroovyMetadataGenerateStrategy generateStrategy() {
            return new GroovyMetadataGenerateStrategy() {
                @Override
                public boolean support(String type, Class<?> declaration) {
                    return false;
                }

                @Override
                public GroovyMetadata generate(String type, Class<?> declaration) {
                    return null;
                }
            };
        }

        @Bean
        public GroovyTypeFixStrategy fixStrategy() {
            return new GroovyTypeFixStrategy() {
                @Override
                public boolean support(Class<?> clazz) {
                    return false;
                }

                @Override
                public void fix(Class<?> clazz, GroovyType groovyType) {
                }
            };
        }

        @Bean
        public ScriptTypeMapping typeMapping() {
            return new ScriptTypeMapping() {
                @Override
                public boolean support(Class<?> target) {
                    return false;
                }

                @Override
                public Class<?> mapping(Class<?> target) {
                    return target;
                }
            };
        }

        @Bean
        public ScriptStrategyRegistrar scriptStrategyRegistrar(
                ObjectProvider<GroovyMetadataGenerateStrategy> generateStrategies,
                ObjectProvider<GroovyTypeFixStrategy> fixStrategies,
                ObjectProvider<ScriptTypeMapping> mappings) {
            return new ScriptStrategyRegistrar(generateStrategies, fixStrategies, mappings);
        }
    }

    @AfterEach
    public void tearDown() {
        GroovyMetadataGenerateStrategyContext.getInstance().clear();
        GroovyTypeFixStrategyContext.getInstance().clear();
        ScriptTypeMappingContext.getInstance().clear();
    }

    @Test
    public void shouldCollectStrategyBeansIntoContext() {
        try (AnnotationConfigApplicationContext context =
                     new AnnotationConfigApplicationContext(StrategyConfig.class)) {
            Assertions.assertNotNull(context.getBean(ScriptStrategyRegistrar.class));

            Assertions.assertEquals(1, GroovyMetadataGenerateStrategyContext.getInstance().size());
            Assertions.assertEquals(1, GroovyTypeFixStrategyContext.getInstance().size());
            Assertions.assertEquals(1, ScriptTypeMappingContext.getInstance().size());
        }
    }
}
