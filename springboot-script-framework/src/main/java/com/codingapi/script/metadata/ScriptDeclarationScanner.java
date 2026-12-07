package com.codingapi.script.metadata;

import com.codingapi.script.annotation.ScriptType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 元数据声明类扫描：按包名找 {@link ScriptType} 标注的类。
 * <p>
 * 用于声明类不是 Spring Bean 的场景（纯 POJO、第三方 jar），
 * 避免为了注册元数据强行把声明类塞进容器。
 */
@Slf4j
public final class ScriptDeclarationScanner {

    private ScriptDeclarationScanner() {
    }

    /**
     * 扫描包下的声明类
     *
     * @param basePackages 包名列表，可为空
     * @return 声明类集合（去重，保持扫描顺序）
     */
    public static Set<Class<?>> scan(List<String> basePackages) {
        Set<Class<?>> candidates = new LinkedHashSet<>();
        if (basePackages == null || basePackages.isEmpty()) {
            return candidates;
        }
        ClassPathScanningCandidateComponentProvider provider =
                new ClassPathScanningCandidateComponentProvider(false);
        provider.addIncludeFilter(new AnnotationTypeFilter(ScriptType.class, true));
        for (String basePackage : basePackages) {
            if (basePackage == null || basePackage.isBlank()) {
                continue;
            }
            provider.findCandidateComponents(basePackage).forEach(definition -> {
                try {
                    candidates.add(Class.forName(definition.getBeanClassName()));
                } catch (ClassNotFoundException e) {
                    log.warn("元数据声明类加载失败, class:{}", definition.getBeanClassName());
                }
            });
        }
        return candidates;
    }
}
