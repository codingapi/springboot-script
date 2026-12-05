package com.codingapi.script.autoconfigure;

import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.listener.ScriptEntityInterceptor;
import com.codingapi.script.repository.ScriptKeyRefRepository;
import com.codingapi.script.repository.ScriptKeyRefRepositoryImpl;
import org.hibernate.cfg.SessionEventSettings;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcOperations;

import javax.sql.DataSource;

/**
 * 脚本能力的自动装配。
 * <p>
 * 三件事：
 * <ol>
 *     <li>脚本仓储（JDBC 实现）；</li>
 *     <li>把仓储注册进 {@code ScriptKeyRefContext}，业务侧不需要再手工 register；</li>
 *     <li>注册 Hibernate 会话拦截器 —— 这是「业务零改动」的关键，实体、仓储、服务都不用调整。</li>
 * </ol>
 * 拦截器默认开启；{@code codingapi.script.entity-interceptor=false} 可关闭，
 * 关闭后仍可用 {@code ScriptRepositorySupport} 或 {@code ScriptKeyRefContext} 手工控制时机。
 */
@AutoConfiguration(after = {JdbcTemplateAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
@ConditionalOnClass(name = "org.hibernate.SessionFactory")
@ConditionalOnBean({DataSource.class})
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
    public ScriptContextRegistrar scriptContextRegistrar(ScriptKeyRefRepository scriptKeyRefRepository) {
        return new ScriptContextRegistrar(scriptKeyRefRepository);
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
     * 启动时把仓储注入脚本上下文（上下文是静态单例，供框架内部各层取用）
     */
    public static class ScriptContextRegistrar implements InitializingBean {

        private final ScriptKeyRefRepository repository;

        public ScriptContextRegistrar(ScriptKeyRefRepository repository) {
            this.repository = repository;
        }

        @Override
        public void afterPropertiesSet() {
            ScriptKeyRefContext.getInstance().register(this.repository);
        }
    }
}
