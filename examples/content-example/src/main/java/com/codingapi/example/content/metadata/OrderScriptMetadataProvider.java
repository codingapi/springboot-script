package com.codingapi.example.content.metadata;

import com.codingapi.example.content.domain.Order;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.metadata.ScriptMetadataProvider;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 脚本元数据定义 —— 与另外两个示例的唯一差别是绑定类型是 CONTENT 模式的 {@link Order}。
 * <p>
 * 三个示例的 type 都叫 {@code order}、方法都叫 {@code execute}，脚本正文可以完全一样：
 * 执行时注入什么对象由元数据决定，与字段声明方式无关。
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
