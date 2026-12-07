package com.codingapi.script.autoconfigure;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.util.List;

/**
 * 免配置的契约：注册之后，JPA 的默认扫描包 = 业务包 + 框架包。
 * <p>
 * 只起一个最小上下文（无 DataSource、无 EntityManagerFactory），
 * 验证的是注册动作本身；「注册的包真的被拿来扫实体」是
 * {@code JpaBaseConfiguration#getPackagesToScan()} 的既有行为，不重复测。
 */
public class ScriptJpaPackageRegistrarTest {

    @Configuration
    @Import(ScriptJpaPackageRegistrar.class)
    static class RegistrarConfig {
    }

    @Test
    public void shouldRegisterInfraPackages() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(RegistrarConfig.class)) {
            List<String> packages = AutoConfigurationPackages.get(context.getBeanFactory());

            Assertions.assertTrue(packages.contains("com.codingapi.script.entity"),
                    "实体包必须注册，否则业务方要自己写 @EntityScan");
            Assertions.assertTrue(packages.contains("com.codingapi.script.repository"),
                    "仓储包必须注册，否则将来加 Spring Data 接口时业务方要指定路径");
        }
    }

    @Test
    public void shouldAppendInsteadOfReplaceBusinessPackages() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            // 模拟 @SpringBootApplication 的 @AutoConfigurationPackage 先注册自己的包
            AutoConfigurationPackages.register(context, "com.acme.order");
            context.register(RegistrarConfig.class);
            context.refresh();

            Assertions.assertEquals(
                    List.of("com.acme.order", "com.codingapi.script.entity", "com.codingapi.script.repository"),
                    AutoConfigurationPackages.get(context.getBeanFactory()),
                    "应追加而不是覆盖业务包");
        }
    }
}
