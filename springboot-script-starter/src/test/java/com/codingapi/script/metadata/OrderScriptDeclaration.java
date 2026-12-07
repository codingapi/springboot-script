package com.codingapi.script.metadata;

import com.codingapi.script.annotation.ScriptBind;
import com.codingapi.script.annotation.ScriptRequest;
import com.codingapi.script.annotation.ScriptType;
import com.codingapi.script.domain.Order;
import org.springframework.stereotype.Component;

/**
 * 订单脚本类型声明：元数据只来自这里，与脚本正文完全解耦
 * （新增业务对象不再需要先造一段空脚本）
 */
@Component
@ScriptType(type = "order", method = "execute", returnType = String.class, description = "订单脚本")
public class OrderScriptDeclaration {

    @ScriptBind
    private Order order;

    @ScriptRequest("operator")
    private String operator;

}
