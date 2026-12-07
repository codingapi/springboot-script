package com.codingapi.example.modern.declaration;

import com.codingapi.example.modern.domain.Order;
import com.codingapi.script.annotation.ScriptBind;
import com.codingapi.script.annotation.ScriptRequest;
import com.codingapi.script.annotation.ScriptType;
import org.springframework.stereotype.Component;

/**
 * 脚本类型声明 —— 与 KEY 示例的唯一差别是绑定类型是 CONTENT 模式的 {@link Order}。
 * <p>
 * 两个示例的 type 都叫 {@code order}、方法都叫 {@code execute}，
 * 但脚本正文可以完全一样：执行时注入什么对象由声明决定，与字段声明方式无关。
 */
@Component
@ScriptType(type = "order", method = "execute", returnType = String.class,
        description = "订单结算脚本（CONTENT 模式示例）")
public class OrderScriptDeclaration {

    @ScriptBind
    private Order order;

    @ScriptRequest("operator")
    private String operator;
}
