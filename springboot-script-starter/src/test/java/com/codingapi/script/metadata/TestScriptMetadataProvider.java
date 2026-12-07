package com.codingapi.script.metadata;

import com.codingapi.script.domain.Order;
import com.codingapi.script.domain.OrderLine;
import com.codingapi.script.domain.ScriptMetadata;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 集成测试用的元数据定义：三个脚本类型聚合在一处。
 * <p>
 * 元数据与脚本正文完全解耦 —— 新增业务对象不再需要先造一段空脚本。
 */
@Component
public class TestScriptMetadataProvider implements ScriptMetadataProvider {

    @Override
    public List<ScriptMetadata> provide() {
        return List.of(
                // 完整声明：主函数 + 返回类型 + 绑定对象 + 请求参数
                ScriptMetadata.builder("order")
                        .method("execute")
                        .returnType(String.class)
                        .description("订单脚本")
                        .binds(Map.of("order", Order.class))
                        .requests(Map.of("operator", String.class))
                        .build(),
                // 第二个类型：验证多个类型并存，且不受第一个影响
                ScriptMetadata.builder("order-line")
                        .method("notify")
                        .description("订单行脚本")
                        .binds(Map.of("line", OrderLine.class))
                        .build(),
                // 只声明类型、不声明主函数：执行时退化为「整段脚本当作主体运行」
                ScriptMetadata.builder("plain-run")
                        .description("无主函数的脚本")
                        .build());
    }
}
