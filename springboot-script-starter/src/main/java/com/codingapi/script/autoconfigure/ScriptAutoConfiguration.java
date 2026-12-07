package com.codingapi.script.autoconfigure;

import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.draft.ScriptDraftCleaner;
import com.codingapi.script.executor.ScriptExecutor;
import com.codingapi.script.listener.ScriptEntityInterceptor;
import com.codingapi.script.metadata.ScriptMetadataRegistrar;
import com.codingapi.script.repository.HibernateScriptRowAccessor;
import com.codingapi.script.repository.ScriptKeyRefRepository;
import com.codingapi.script.repository.ScriptKeyRefRepositoryImpl;
import jakarta.persistence.EntityManagerFactory;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.SessionEventSettings;
import org.hibernate.engine.spi.SessionFactoryImplementor;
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
import org.springframework.orm.jpa.EntityManagerFactoryInfo;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcOperations;

import javax.sql.DataSource;

/**
 * 脚本能力的自动装配。
 * <p>
 * 四件事：
 * <ol>
 *     <li>脚本仓储（JDBC 实现，不依赖业务侧是否扫描到框架包）；</li>
 *     <li>把仓储注册进 {@code ScriptKeyRefContext}；元数据上下文是纯内存的，无需注入仓储；</li>
 *     <li>注册 Hibernate 会话拦截器 —— 这是「业务零改动」的关键，实体、仓储、服务都不用调整；</li>
 *     <li>启动时收集 {@code ScriptMetadataProvider} 定义的元数据并注册，同时校验字段引用。</li>
 * </ol>
 * 拦截器默认开启；{@code codingapi.script.entity-interceptor=false} 可关闭，
 * 关闭后仍可用 {@code ScriptRepositorySupport} 或 {@code ScriptKeyRefContext} 手工控制时机。
 */
@Slf4j
@AutoConfiguration(after = {JdbcTemplateAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
@ConditionalOnClass(name = "org.hibernate.SessionFactory")
@ConditionalOnBean({DataSource.class})
@EnableConfigurationProperties(ScriptProperties.class)
public class ScriptAutoConfiguration {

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
                                                           ScriptProperties scriptProperties,
                                                           ObjectProvider<EntityManagerFactory> entityManagerFactory) {
        return new ScriptMetadataRegistrar(applicationContext,
                scriptProperties.isMetadataStrict(), entityManagerFactory);
    }

    @Bean
    public ScriptContextRegistrar scriptContextRegistrar(ScriptKeyRefRepository scriptKeyRefRepository,
                                                         ScriptProperties scriptProperties,
                                                         JdbcOperations jdbcOperations,
                                                         ObjectProvider<EntityManagerFactory> entityManagerFactory) {
        return new ScriptContextRegistrar(scriptKeyRefRepository, scriptProperties,
                jdbcOperations, entityManagerFactory);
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
     * 启动时把仓储注入上下文（上下文是静态单例，供框架内部各层取用），
     * 并给实体拦截器装一个「按主键回查脚本列」的读取口（CONTENT 模式的历史 key 靠它）
     */
    public static class ScriptContextRegistrar implements InitializingBean {

        private final ScriptKeyRefRepository scriptKeyRefRepository;

        private final ScriptProperties scriptProperties;

        private final JdbcOperations jdbcOperations;

        private final ObjectProvider<EntityManagerFactory> entityManagerFactoryProvider;

        public ScriptContextRegistrar(ScriptKeyRefRepository scriptKeyRefRepository,
                                      ScriptProperties scriptProperties,
                                      JdbcOperations jdbcOperations,
                                      ObjectProvider<EntityManagerFactory> entityManagerFactoryProvider) {
            this.scriptKeyRefRepository = scriptKeyRefRepository;
            this.scriptProperties = scriptProperties;
            this.jdbcOperations = jdbcOperations;
            this.entityManagerFactoryProvider = entityManagerFactoryProvider;
        }

        @Override
        public void afterPropertiesSet() {
            ScriptKeyRefContext.getInstance().register(this.scriptKeyRefRepository);
            ScriptKeyRefContext.getInstance().setCacheSize(this.scriptProperties.getCacheSize());
            ScriptKeyRefContext.getInstance().setKeyStrict(this.scriptProperties.isKeyStrict());
            registerRowAccessor();
        }

        /**
         * CONTENT 模式需要按主键回查业务行列里的历史 key。
         * <p>
         * 容器里拿不到 Hibernate 的 {@code SessionFactory} 也不该让应用起不来：
         * 抛错只会出现在「用了 CONTENT 模式」的那次保存上（拦截器会给出明确提示），
         * 只用 KEY / REF 的应用不受影响。
         */
        private void registerRowAccessor() {
            EntityManagerFactory entityManagerFactory = this.entityManagerFactoryProvider.getIfAvailable();
            if (entityManagerFactory == null) {
                log.info("未检测到 JPA, CONTENT 模式(历史 key 回查)不可用");
                return;
            }
            try {
                // JPA 暴露出来的 EMF 可能是 Spring 的代理，代理只实现 SessionFactory 接口，
                // 拿不到 Hibernate 的映射元数据；EntityManagerFactoryInfo 能直接取到原生实现。
                EntityManagerFactory nativeEmf = entityManagerFactory instanceof EntityManagerFactoryInfo info
                        ? info.getNativeEntityManagerFactory() : entityManagerFactory;
                SessionFactory sessionFactory = nativeEmf.unwrap(SessionFactory.class);
                if (sessionFactory instanceof SessionFactoryImplementor implementor) {
                    ScriptEntityInterceptor.setRowAccessor(
                            new HibernateScriptRowAccessor(implementor, this.jdbcOperations));
                } else {
                    log.warn("SessionFactory 不是 Hibernate 实现, CONTENT 模式(历史 key 回查)不可用");
                }
            } catch (RuntimeException e) {
                log.warn("Hibernate 映射元数据不可用, CONTENT 模式(历史 key 回查)不可用", e);
            }
        }
    }
}
