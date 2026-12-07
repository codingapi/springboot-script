package com.codingapi.script.metadata;

import com.codingapi.script.annotation.ScriptBind;
import com.codingapi.script.annotation.ScriptType;
import com.codingapi.script.domain.OrderLine;
import org.springframework.stereotype.Component;

/**
 * 第二份声明：验证多个类型并存，且不受第一份影响
 */
@Component
@ScriptType(type = "order-line", method = "notify", description = "订单行脚本")
public class OrderLineScriptDeclaration {

    @ScriptBind("line")
    private OrderLine line;

}
