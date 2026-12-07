package com.codingapi.script.metadata;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.context.GroovyMetadataContext;
import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.scanner.GroovyMetadataScanner;
import com.codingapi.script.scanner.ScriptRefFieldScanner;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.EntityType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 启动时注册脚本元数据。
 * <p>
 * 做三件事：
 * <ol>
 *     <li>收集容器里所有 {@link ScriptMetadataProvider} 定义的元数据（同 type 重复直接失败）；</li>
 *     <li>把元数据登记到 {@link ScriptMetadataContext}（纯内存），同时生成编辑器 schema；</li>
 *     <li>用 JPA 元模型反查所有 {@code @GroovyScript(type = ...)} 字段，校验引用的 type 是否真实存在
 *     —— 拼错 type 时在启动阶段就暴露，而不是等到线上执行脚本才拿到空方法名。</li>
 * </ol>
 */
@Slf4j
public class ScriptMetadataRegistrar implements ApplicationRunner {

    private final ApplicationContext applicationContext;

    /**
     * 元数据严格校验：引用了未注册的 type 时是否启动失败。
     * <p>
     * 只收基本类型，不依赖 {@code ScriptProperties} —— 配置类在 starter 模块，
     * 本类在 infra 模块，直接引用会形成 starter → infra → starter 的环。
     */
    private final boolean metadataStrict;

    private final ObjectProvider<EntityManagerFactory> entityManagerFactoryProvider;

    public ScriptMetadataRegistrar(ApplicationContext applicationContext,
                                   boolean metadataStrict,
                                   ObjectProvider<EntityManagerFactory> entityManagerFactoryProvider) {
        this.applicationContext = applicationContext;
        this.metadataStrict = metadataStrict;
        this.entityManagerFactoryProvider = entityManagerFactoryProvider;
    }

    @Override
    public void run(ApplicationArguments args) {
        ScriptMetadataContext context = ScriptMetadataContext.getInstance();

        for (ScriptMetadata metadata : collectProvided()) {
            context.register(metadata);
            GroovyMetadataContext.getInstance().register(metadata.getType(), GroovyMetadataScanner.scan(metadata));
            log.info("脚本元数据注册完成, type:{}, method:{}", metadata.getType(), metadata.getMethod());
        }

        validateEntityReferences(context);
    }

    /**
     * 收集所有 provider 定义的元数据；同一个 type 被两个 provider 定义属于配置歧义，直接失败
     */
    private List<ScriptMetadata> collectProvided() {
        List<ScriptMetadata> provided = new ArrayList<>();
        Map<String, String> owners = new LinkedHashMap<>();
        for (ScriptMetadataProvider provider : this.applicationContext
                .getBeansOfType(ScriptMetadataProvider.class).values()) {
            List<ScriptMetadata> metadataList = provider.provide();
            if (metadataList == null) {
                continue;
            }
            for (ScriptMetadata metadata : metadataList) {
                if (metadata == null || metadata.getType() == null || metadata.getType().isBlank()) {
                    throw new IllegalStateException("ScriptMetadataProvider " + provider.getClass().getName()
                            + " 返回了没有 type 的元数据");
                }
                String previous = owners.putIfAbsent(metadata.getType(), provider.getClass().getName());
                if (previous != null) {
                    throw new IllegalStateException("脚本类型 type 重复定义: " + metadata.getType()
                            + ", 已由 " + previous + " 定义, 当前 " + provider.getClass().getName());
                }
                provided.add(metadata);
            }
        }
        return provided;
    }

    /**
     * 校验实体上的脚本字段声明，并核对 {@code @GroovyScript(type)} 引用的元数据是否存在。
     * <p>
     * 启动期做两件事：
     * <ol>
     *     <li>模式与字段类型不匹配（{@code mode=KEY} 打在值对象上、{@code mode=CONTENT} 打在 String 上、
     *     注解打在其它类型上）直接失败 —— 这类错误与运行数据无关，越早暴露越好；</li>
     *     <li>引用了未注册的 type 时告警（{@code metadata-strict=true} 则失败）。</li>
     * </ol>
     * 同时输出 CONTENT / KEY 字段数量，便于存量迁移时确认「哪些字段还在 KEY 模式」。
     */
    private void validateEntityReferences(ScriptMetadataContext context) {
        EntityManagerFactory entityManagerFactory = this.entityManagerFactoryProvider.getIfAvailable();
        if (entityManagerFactory == null) {
            return;
        }
        Set<String> missing = new TreeSet<>();
        int[] contentFields = {0};
        int[] keyFields = {0};
        for (EntityType<?> entityType : entityManagerFactory.getMetamodel().getEntities()) {
            Class<?> javaType = entityType.getJavaType();
            ReflectionUtils.doWithFields(javaType, field -> {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                    return;
                }
                ScriptMode mode = ScriptRefFieldScanner.resolveMode(field);
                if (mode == null) {
                    return;
                }
                if (mode == ScriptMode.CONTENT) {
                    contentFields[0]++;
                } else {
                    keyFields[0]++;
                }
                GroovyScript annotation = field.getAnnotation(GroovyScript.class);
                if (annotation == null || annotation.type().isBlank()) {
                    return;
                }
                String type = annotation.type();
                if (!context.exists(type)) {
                    missing.add(type + " (" + javaType.getName() + "#" + field.getName() + ")");
                }
            });
        }
        log.info("脚本字段声明校验通过, CONTENT 字段:{}, KEY 字段:{}", contentFields[0], keyFields[0]);
        if (missing.isEmpty()) {
            return;
        }
        String message = "脚本元数据缺失, 以下字段引用了未注册的 type: " + String.join(", ", missing);
        if (this.metadataStrict) {
            throw new IllegalStateException(message + "。请补充 ScriptMetadataProvider 定义, "
                    + "或关闭 codingapi.script.metadata-strict");
        }
        log.warn(message + "。这些字段的脚本仍可落库, 但无法获取元数据(方法名/出入参)");
    }
}
