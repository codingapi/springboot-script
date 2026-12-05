package com.codingapi.script.metadata;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.annotation.ScriptType;
import com.codingapi.script.autoconfigure.ScriptProperties;
import com.codingapi.script.context.GroovyMetadataContext;
import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.repository.ScriptMetadataRepository;
import com.codingapi.script.metadata.ScriptDeclarationScanner;
import com.codingapi.script.scanner.GroovyMetadataScanner;
import com.codingapi.script.scanner.ScriptRefFieldScanner;
import com.codingapi.script.scanner.ScriptMetadataScanner;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.EntityType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 启动时注册脚本元数据。
 * <p>
 * 做三件事：
 * <ol>
 *     <li>收集 {@code @ScriptType} 声明类（Spring Bean + 配置的扫描包）；</li>
 *     <li>扫描成 {@link ScriptMetadata}，登记到 {@link ScriptMetadataContext} 并持久化（幂等覆盖）；</li>
 *     <li>用 JPA 元模型反查所有 {@code @GroovyScript(type = ...)} 字段，校验引用的 type 是否真实存在
 *     —— 拼错 type 时在启动阶段就暴露，而不是等到线上执行脚本才拿到空方法名。</li>
 * </ol>
 */
public class ScriptMetadataRegistrar implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ScriptMetadataRegistrar.class);

    private final ApplicationContext applicationContext;

    private final ScriptMetadataRepository scriptMetadataRepository;

    private final ScriptProperties scriptProperties;

    private final ObjectProvider<EntityManagerFactory> entityManagerFactoryProvider;

    public ScriptMetadataRegistrar(ApplicationContext applicationContext,
                                   ScriptMetadataRepository scriptMetadataRepository,
                                   ScriptProperties scriptProperties,
                                   ObjectProvider<EntityManagerFactory> entityManagerFactoryProvider) {
        this.applicationContext = applicationContext;
        this.scriptMetadataRepository = scriptMetadataRepository;
        this.scriptProperties = scriptProperties;
        this.entityManagerFactoryProvider = entityManagerFactoryProvider;
    }

    @Override
    public void run(ApplicationArguments args) {
        ScriptMetadataContext context = ScriptMetadataContext.getInstance();
        context.register(this.scriptMetadataRepository);

        Map<String, String> declared = new LinkedHashMap<>();
        for (Class<?> candidate : collectDeclarations()) {
            if (!ScriptMetadataScanner.isDeclaration(candidate)) {
                continue;
            }
            ScriptMetadata metadata = ScriptMetadataScanner.scan(candidate);
            String previous = declared.putIfAbsent(metadata.getType(), candidate.getName());
            if (previous != null) {
                throw new IllegalStateException("脚本类型 type 重复声明: " + metadata.getType()
                        + ", 已由 " + previous + " 声明, 当前 " + candidate.getName());
            }
            context.save(metadata);
            GroovyMetadataContext.getInstance().register(metadata.getType(), GroovyMetadataScanner.scan(candidate));
            log.info("脚本元数据注册完成, type:{}, method:{}, 声明类:{}",
                    metadata.getType(), metadata.getMethod(), candidate.getName());
        }

        validateEntityReferences(context);
    }

    /**
     * 收集元数据声明类：容器内 Bean + 配置的扫描包
     */
    private Set<Class<?>> collectDeclarations() {
        Set<Class<?>> candidates = new LinkedHashSet<>();
        Collection<Object> beans = this.applicationContext.getBeansWithAnnotation(ScriptType.class).values();
        for (Object bean : beans) {
            candidates.add(AopUtils.getTargetClass(bean));
        }
        List<String> packages = this.scriptProperties.getMetadataScanPackages();
        candidates.addAll(ScriptDeclarationScanner.scan(packages));
        return candidates;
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
        if (this.scriptProperties.isMetadataStrict()) {
            throw new IllegalStateException(message + "。请补充 @ScriptType(type = ...) 声明, "
                    + "或关闭 codingapi.script.metadata-strict");
        }
        log.warn(message + "。这些字段的脚本仍可落库, 但无法获取元数据(方法名/出入参)");
    }
}
