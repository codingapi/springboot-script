package com.codingapi.script.convert;

import com.alibaba.fastjson.JSON;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.entity.ScriptMetadataEntity;
import lombok.SneakyThrows;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.Map;

public class ScriptMetadataConvertor {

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
        entity.setBinds(domain.getBinds() != null ? JSON.toJSONString(domain.getBinds()) : null);
        entity.setRequests(domain.getRequests() != null ? JSON.toJSONString(domain.getRequests()) : null);
        return entity;
    }

    @SneakyThrows
    public static ScriptMetadata convert(ScriptMetadataEntity entity) {
        if (entity == null) {
            return null;
        }

        return ScriptMetadata.builder(entity.getType())
                .description(entity.getDescription())
                .remark(entity.getRemark())
                .tag(entity.getTag())
                .method(entity.getMethod())
                .returnType(entity.getReturnType() != null ? Class.forName(entity.getReturnType()) : null)
                .binds(toClassMap(entity.getBinds()))
                .requests(toClassMap(entity.getRequests()))
                .build();
    }

    @SneakyThrows
    public static Map<String, Class<?>> toClassMap(String content) {
        if (!StringUtils.hasText(content)) {
            return null;
        }
        Map<String, Object> value = JSON.parseObject(content, Map.class);
        if (value == null || value.isEmpty()) {
            return null;
        }
        Map<String, Class<?>> data = new HashMap<>();

        for (String key : value.keySet()) {
            Object clazzValue = value.get(key);
            if (clazzValue instanceof String) {
                data.put(key, Class.forName((String) clazzValue));
            }
            if (clazzValue instanceof Class<?>) {
                data.put(key, (Class) clazzValue);
            }
        }

        return data;
    }

}
