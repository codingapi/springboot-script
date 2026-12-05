package com.codingapi.script.convert;

import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.entity.ScriptMetadataEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 元数据与库表实体互转。
 * <p>
 * 绑定数据与请求参数是 {@code Map<String, Class<?>>}，落库用 {@code 名称=类全名;名称=类全名}
 * 的扁平格式：不引入 JSON 依赖、肉眼可读、diff 友好。类名里不会出现 {@code =} 与 {@code ;}。
 */
public class ScriptMetadataConvertor {

    private static final Logger log = LoggerFactory.getLogger(ScriptMetadataConvertor.class);

    private static final String ENTRY_SEPARATOR = ";";

    private static final String KEY_VALUE_SEPARATOR = "=";

    public static ScriptMetadataEntity convert(ScriptMetadata domain) {
        if (domain == null) {
            return null;
        }
        ScriptMetadataEntity entity = new ScriptMetadataEntity();
        entity.setType(domain.getType());
        entity.setDescription(domain.getDescription());
        entity.setRemark(domain.getRemark());
        entity.setTag(domain.getTag());
        entity.setMethod(domain.getMethod());
        entity.setReturnType(domain.getReturnType() != null ? domain.getReturnType().getName() : null);
        entity.setBinds(toText(domain.getBinds()));
        entity.setRequests(toText(domain.getRequests()));
        return entity;
    }

    public static ScriptMetadata convert(ScriptMetadataEntity entity) {
        if (entity == null) {
            return null;
        }
        return ScriptMetadata.builder(entity.getType())
                .description(entity.getDescription())
                .remark(entity.getRemark())
                .tag(entity.getTag())
                .method(entity.getMethod())
                .returnType(loadClass(entity.getReturnType(), entity.getType()))
                .binds(toClassMap(entity.getBinds(), entity.getType()))
                .requests(toClassMap(entity.getRequests(), entity.getType()))
                .build();
    }

    /**
     * 名称 → 类型 转文本
     *
     * @param map 名称 → 类型
     * @return 文本，空返回 null
     */
    public static String toText(Map<String, Class<?>> map) {
        if (map == null || map.isEmpty()) {
            return null;
        }
        StringBuilder builder = new StringBuilder();
        for (Map.Entry<String, Class<?>> entry : map.entrySet()) {
            if (builder.length() > 0) {
                builder.append(ENTRY_SEPARATOR);
            }
            builder.append(entry.getKey()).append(KEY_VALUE_SEPARATOR).append(entry.getValue().getName());
        }
        return builder.toString();
    }

    /**
     * 文本转 名称 → 类型，类不存在时跳过并告警（类型被删除不应让整个元数据不可读）
     *
     * @param text 文本
     * @param type 元数据类型（仅用于日志）
     * @return 名称 → 类型，空返回 null
     */
    public static Map<String, Class<?>> toClassMap(String text, String type) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Map<String, Class<?>> result = new LinkedHashMap<>();
        for (String entry : text.split(ENTRY_SEPARATOR)) {
            if (entry.isBlank()) {
                continue;
            }
            int index = entry.indexOf(KEY_VALUE_SEPARATOR);
            if (index <= 0) {
                continue;
            }
            String name = entry.substring(0, index);
            Class<?> clazz = loadClass(entry.substring(index + 1), type);
            if (clazz != null) {
                result.put(name, clazz);
            }
        }
        return result.isEmpty() ? null : result;
    }

    private static Class<?> loadClass(String className, String type) {
        if (className == null || className.isBlank()) {
            return null;
        }
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException e) {
            log.warn("脚本元数据引用的类型不存在, type:{}, class:{}", type, className);
            return null;
        }
    }
}
