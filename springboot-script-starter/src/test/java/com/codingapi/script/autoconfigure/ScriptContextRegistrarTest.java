package com.codingapi.script.autoconfigure;

import com.codingapi.script.listener.ScriptEntityInterceptor;
import com.codingapi.script.repository.ScriptKeyRefRepository;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.orm.jpa.EntityManagerFactoryInfo;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * 启动注册：仓储注入上下文，并给拦截器装「按主键回查脚本列」的读取口。
 * <p>
 * 这里只覆盖三种「装不上」的降级路径 —— 它们不该让应用起不来，
 * 只用 KEY / REF 模式的应用完全不受影响。
 */
public class ScriptContextRegistrarTest {

    private final ScriptKeyRefRepository repository = mock(ScriptKeyRefRepository.class);

    private final JdbcOperations jdbcOperations = mock(JdbcOperations.class);

    private final ScriptProperties properties = new ScriptProperties();

    @AfterEach
    public void tearDown() {
        ScriptEntityInterceptor.setRowAccessor(null);
    }

    private ObjectProvider<EntityManagerFactory> provider(EntityManagerFactory entityManagerFactory) {
        return new ObjectProvider<>() {
            @Override
            public EntityManagerFactory getObject() {
                if (entityManagerFactory == null) {
                    throw new NoSuchBeanDefinitionException(EntityManagerFactory.class);
                }
                return entityManagerFactory;
            }

            @Override
            public EntityManagerFactory getObject(Object... args) {
                return getObject();
            }

            @Override
            public EntityManagerFactory getIfAvailable() {
                return entityManagerFactory;
            }

            @Override
            public EntityManagerFactory getIfUnique() {
                return entityManagerFactory;
            }
        };
    }

    @Test
    public void withoutJpa_shouldStillStart() {
        ScriptAutoConfiguration.ScriptContextRegistrar registrar = new ScriptAutoConfiguration.ScriptContextRegistrar(
                this.repository, this.properties, this.jdbcOperations, provider(null));

        Assertions.assertDoesNotThrow(registrar::afterPropertiesSet);
    }

    @Test
    public void whenSessionFactoryUnavailable_shouldStillStart() {
        EntityManagerFactory entityManagerFactory = mock(EntityManagerFactory.class);
        when(entityManagerFactory.unwrap(SessionFactory.class))
                .thenThrow(new IllegalStateException("no session factory"));

        ScriptAutoConfiguration.ScriptContextRegistrar registrar = new ScriptAutoConfiguration.ScriptContextRegistrar(
                this.repository, this.properties, this.jdbcOperations, provider(entityManagerFactory));

        Assertions.assertDoesNotThrow(registrar::afterPropertiesSet);
    }

    /**
     * Spring 的 JPA 代理只实现 SessionFactory 接口，拿不到 Hibernate 元数据 —— 也要能降级
     */
    @Test
    public void whenSessionFactoryIsNotHibernate_shouldStillStart() {
        EntityManagerFactory nativeEmf = mock(EntityManagerFactory.class);
        when(nativeEmf.unwrap(SessionFactory.class)).thenReturn(mock(SessionFactory.class));
        EntityManagerFactory proxy = mock(EntityManagerFactory.class,
                withSettings().extraInterfaces(EntityManagerFactoryInfo.class));
        when(((EntityManagerFactoryInfo) proxy).getNativeEntityManagerFactory()).thenReturn(nativeEmf);

        ScriptAutoConfiguration.ScriptContextRegistrar registrar = new ScriptAutoConfiguration.ScriptContextRegistrar(
                this.repository, this.properties, this.jdbcOperations, provider(proxy));

        Assertions.assertDoesNotThrow(registrar::afterPropertiesSet);
    }
}
