package com.codingapi.example.legacy.metadata;

import com.codingapi.example.legacy.domain.LegacyOrder;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.metadata.ScriptMetadataProvider;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 脚本元数据定义：一个 type 一份，与脚本实例无关。
 * <p>
 * 旧框架把这些信息（method / returnType / binds / requests）写在每一行脚本数据上，
 * 所以同一个 type 的两条脚本可以有不同的方法名。新框架把它们收到元数据里，
 * 好处是启动期能校验、编辑器 schema 可以推导；代价是「同一个 type 想跑不同方法」不再支持
 * —— 那种场景应该拆成两个 type。
 * <p>
 * 元数据是手动定义的：框架不再扫描声明类，所有类型定义聚合在这里。
 */
@Component
public class OrderScriptMetadataProvider implements ScriptMetadataProvider {

    @Override
    public List<ScriptMetadata> provide() {
        return List.of(ScriptMetadata.builder("order")
                .method("execute")
                .returnType(String.class)
                .description("订单结算脚本（KEY 模式示例）")
                // 脚本运行环境：Groovy 里直接按字段名访问，例如 order.name
                .binds(Map.of("order", LegacyOrder.class))
                // 主函数参数：名称即 Groovy 形参名
                .requests(Map.of("operator", String.class))
                .build());
    }
}
