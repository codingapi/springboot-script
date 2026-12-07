package com.codingapi.script.autoconfigure;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.context.annotation.Import;

/**
 * JPA 侧装配：只做一件事 —— 注册框架的实体包与仓储包。
 * <p>
 * 与 {@link ScriptAutoConfiguration} 分开，是因为条件不同：那边要 DataSource 与 Hibernate，
 * 这边只要 Spring Data JPA 在场（注册扫描包不需要连接、也不需要实体管理器）。
 * {@code before = HibernateJpaAutoConfiguration} 表明意图：扫描包必须在
 * {@code EntityManagerFactory} 建出来之前就位，否则实体不会被纳入持久化单元。
 * <p>
 * 用字符串写类名，是为了在业务方排除掉 JPA 的情况下整段装配直接不生效，
 * 而不是因为类缺失抛异常。
 */
@AutoConfiguration(before = HibernateJpaAutoConfiguration.class)
@ConditionalOnClass(name = "org.springframework.data.jpa.repository.JpaRepository")
@Import(ScriptJpaPackageRegistrar.class)
public class ScriptJpaAutoConfiguration {

}
