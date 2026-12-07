package com.codingapi.example.modern.metadata;

import com.codingapi.example.modern.domain.Order;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.metadata.ScriptMetadataProvider;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 脚本元数据定义 —— 与 KEY 示例的唯一差别是绑定类型是 CONTENT 模式的 {@link Order}。
 * <p>
 * 两个示例的 type 都叫 {@code order}、方法都叫 {@code execute}，
 * 但脚本正文可以完全一样：执行时注入什么对象由元数据决定，与字段声明方式无关。
 * <p>
 * 元数据是手动定义的：框架不再扫描声明类，所有类型定义聚合在这里，
 * 哪些类型注册了、绑定了什么对象，一眼能看全。
 */
@Component
public class OrderScriptMetadataProvider implements ScriptMetadataProvider {

    @Override
    public List<ScriptMetadata> provide() {
        return List.of(ScriptMetadata.builder("order")
                .method("execute")
                .returnType(String.class)
                .description("订单结算脚本（CONTENT 模式示例）")
                .binds(Map.of("order", Order.class))
                .requests(Map.of("operator", String.class))
                .build());
    }
}
