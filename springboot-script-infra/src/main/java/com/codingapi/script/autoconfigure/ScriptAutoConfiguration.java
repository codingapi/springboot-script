package com.codingapi.script.autoconfigure;

import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.draft.ScriptDraftCleaner;
import com.codingapi.script.executor.ScriptExecutor;
import com.codingapi.script.listener.ScriptEntityInterceptor;
import com.codingapi.script.metadata.ScriptMetadataRegistrar;
import com.codingapi.script.repository.ScriptKeyRefRepository;
import com.codingapi.script.repository.ScriptKeyRefRepositoryImpl;
import com.codingapi.script.repository.ScriptMetadataRepository;
import com.codingapi.script.repository.ScriptMetadataRepositoryImpl;
import com.codingapi.script.strategy.GroovyMetadataGenerateStrategy;
import com.codingapi.script.strategy.GroovyTypeFixStrategy;
import com.codingapi.script.strategy.ScriptTypeMapping;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.cfg.SessionEventSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcOperations;

import javax.sql.DataSource;

/**
 * 脚本能力的自动装配。
 * <p>
 * 四件事：
 * <ol>
 *     <li>脚本仓储与元数据仓储（均为 JDBC 实现，不依赖业务侧是否扫描到框架包）；</li>
 *     <li>把仓储注册进 {@code ScriptKeyRefContext} / {@code ScriptMetadataContext}；</li>
 *     <li>注册 Hibernate 会话拦截器 —— 这是「业务零改动」的关键，实体、仓储、服务都不用调整；</li>
 *     <li>启动时扫描 {@code @ScriptType} 声明类注册元数据，并校验字段引用。</li>
 * </ol>
 * 拦截器默认开启；{@code codingapi.script.entity-interceptor=false} 可关闭，
 * 关闭后仍可用 {@code ScriptRepositorySupport} 或 {@code ScriptKeyRefContext} 手工控制时机。
 */
@AutoConfiguration(after = {JdbcTemplateAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
@ConditionalOnClass(name = "org.hibernate.SessionFactory")
@ConditionalOnBean({DataSource.class})
@EnableConfigurationProperties(ScriptProperties.class)
public class ScriptAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ScriptAutoConfiguration.class);

    /**
     * 会话级拦截器配置键
     */
    private static final String INTERCEPTOR = SessionEventSettings.INTERCEPTOR;

    @Bean
    @ConditionalOnMissingBean
    public ScriptKeyRefRepository scriptKeyRefRepository(JdbcOperations jdbcOperations) {
        return new ScriptKeyRefRepositoryImpl(jdbcOperations);
    }

    @Bean
    @ConditionalOnMissingBean
    public ScriptMetadataRepository scriptMetadataRepository(JdbcOperations jdbcOperations) {
        return new ScriptMetadataRepositoryImpl(jdbcOperations);
    }

    @Bean
    @ConditionalOnMissingBean
    public ScriptExecutor scriptExecutor() {
        return new ScriptExecutor();
    }

    /**
     * 草稿回收器：清理「一直没被业务对象引用」的过期草稿。
     * <p>
     * 默认开启；{@code codingapi.script.draft.clean-enabled=false} 可关闭，
     * {@code codingapi.script.draft.ttl} 控制存活时长（默认 24h）。
     */
    @Bean(initMethod = "start", destroyMethod = "stop")
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "codingapi.script.draft", name = "clean-enabled",
            havingValue = "true", matchIfMissing = true)
    public ScriptDraftCleaner scriptDraftCleaner(ScriptProperties scriptProperties) {
        ScriptProperties.Draft draft = scriptProperties.getDraft();
        return new ScriptDraftCleaner(ScriptKeyRefContext.getInstance(),
                draft.getTtl().toMillis(), draft.getCleanInterval().toMillis());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "codingapi.script", name = "metadata-registrar",
            havingValue = "true", matchIfMissing = true)
    public ScriptMetadataRegistrar scriptMetadataRegistrar(ApplicationContext applicationContext,
                                                           ScriptMetadataRepository scriptMetadataRepository,
                                                           ScriptProperties scriptProperties,
                                                           ObjectProvider<EntityManagerFactory> entityManagerFactory) {
        return new ScriptMetadataRegistrar(applicationContext, scriptMetadataRepository,
                scriptProperties, entityManagerFactory);
    }

    @Bean
    public ScriptContextRegistrar scriptContextRegistrar(ScriptKeyRefRepository scriptKeyRefRepository,
                                                         ScriptMetadataRepository scriptMetadataRepository,
                                                         ScriptProperties scriptProperties) {
        return new ScriptContextRegistrar(scriptKeyRefRepository, scriptMetadataRepository, scriptProperties);
    }

    /**
     * 收集容器里的元数据扩展策略（{@code @Bean}），桥接到 framework 的静态上下文。
     * <p>
     * 三种策略都是可选的：没有声明就不会注册任何东西，行为与之前完全一致。
     * 排序遵循 {@code @Order}/{@code Ordered}，因为「第一个命中的策略生效」依赖注册顺序。
     */
    @Bean
    @ConditionalOnMissingBean
    public ScriptStrategyRegistrar scriptStrategyRegistrar(
            ObjectProvider<GroovyMetadataGenerateStrategy> generateStrategies,
            ObjectProvider<GroovyTypeFixStrategy> fixStrategies,
            ObjectProvider<ScriptTypeMapping> mappings) {
        return new ScriptStrategyRegistrar(generateStrategies, fixStrategies, mappings);
    }

    @Bean
    @ConditionalOnProperty(prefix = "codingapi.script", name = "entity-interceptor",
            havingValue = "true", matchIfMissing = true)
    public HibernatePropertiesCustomizer scriptPersistenceCustomizer() {
        return properties -> {
            Object exist = properties.get(INTERCEPTOR);
            if (exist != null) {
                log.warn("检测到已配置的 {}, 脚本框架会替换它; 若两者都需要, 请自行组合拦截器", INTERCEPTOR);
            }
            properties.put(INTERCEPTOR, ScriptEntityInterceptor.class.getName());
        };
    }

    /**
     * 启动时把仓储注入上下文（上下文是静态单例，供框架内部各层取用）
     */
    public static class ScriptContextRegistrar implements InitializingBean {

        private final ScriptKeyRefRepository scriptKeyRefRepository;

        private final ScriptMetadataRepository scriptMetadataRepository;

        private final ScriptProperties scriptProperties;

        public ScriptContextRegistrar(ScriptKeyRefRepository scriptKeyRefRepository,
                                      ScriptMetadataRepository scriptMetadataRepository,
                                      ScriptProperties scriptProperties) {
            this.scriptKeyRefRepository = scriptKeyRefRepository;
            this.scriptMetadataRepository = scriptMetadataRepository;
            this.scriptProperties = scriptProperties;
        }

        @Override
        public void afterPropertiesSet() {
            ScriptKeyRefContext.getInstance().register(this.scriptKeyRefRepository);
            ScriptKeyRefContext.getInstance().setCacheSize(this.scriptProperties.getCacheSize());
            ScriptKeyRefContext.getInstance().setKeyStrict(this.scriptProperties.isKeyStrict());
            ScriptMetadataContext.getInstance().register(this.scriptMetadataRepository);
        }
    }
}
