package com.codingapi.script.autoconfigure;

import com.codingapi.script.entity.ScriptKeyRefEntity;
import com.codingapi.script.repository.ScriptKeyRefRepositoryImpl;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.type.AnnotationMetadata;

/**
 * 把 infra 的实体包、仓储包追加到 {@link AutoConfigurationPackages}。
 * <p>
 * 解决的问题：Spring Boot 扫描实体、Spring Data 扫描仓储时，默认基包只有
 * {@code @SpringBootApplication} 所在的那个包。框架的表在
 * {@code com.codingapi.script.entity}，业务应用的基包是 {@code com.acme.*}，
 * 两边不相交 —— 不注册的话，业务方必须自己写 {@code @EntityScan("com.codingapi.script.entity")}，
 * 漏写就会在运行期才发现「表不存在」或「实体没进元模型」。
 * <p>
 * 注册后 {@code JpaBaseConfiguration#getPackagesToScan()} 拿到的是
 * 「业务包 + 框架包」的并集，业务侧零配置（与 Spring Boot 自己的 starter 做法一致）。
 * <p>
 * 两个细节：
 * <ul>
 *     <li>{@code register} 是<strong>合并</strong>语义：业务包先由 {@code @SpringBootApplication}
 *     的 {@code @AutoConfigurationPackage} 注册，这里只追加，不会顶掉；</li>
 *     <li>包名从类上取（而非硬编码字符串），infra 之后挪包，注册会跟着走，不会静默失效。</li>
 * </ul>
 * 本类放在 starter 而不是 infra：{@code AutoConfigurationPackages} 是装配层 API，
 * 能力模块不引 autoconfigure，注册动作属于「引入即生效」的那一半。
 */
public class ScriptJpaPackageRegistrar implements ImportBeanDefinitionRegistrar {

    @Override
    public void registerBeanDefinitions(AnnotationMetadata metadata, BeanDefinitionRegistry registry) {
        AutoConfigurationPackages.register(registry,
                // 实体包：t_script_key / t_script_metadata 的表结构、JPA 元模型
                ScriptKeyRefEntity.class.getPackageName(),
                // 仓储包：框架自己的仓储实现所在包，将来若加 Spring Data 接口可被直接扫到
                ScriptKeyRefRepositoryImpl.class.getPackageName());
    }
}
