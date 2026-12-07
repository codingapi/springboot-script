package com.codingapi.example.legacy.declaration;

import com.codingapi.example.legacy.domain.LegacyOrder;
import com.codingapi.script.annotation.ScriptBind;
import com.codingapi.script.annotation.ScriptRequest;
import com.codingapi.script.annotation.ScriptType;
import org.springframework.stereotype.Component;

/**
 * 脚本类型声明：一个 type 一份，与脚本实例无关。
 * <p>
 * 旧框架把这些信息（method / returnType / binds / requests）写在每一行脚本数据上，
 * 所以同一个 type 的两条脚本可以有不同的方法名。新框架把它们收到这里，
 * 好处是编译期能校验、编辑器 schema 可以推导；代价是「同一个 type 想跑不同方法」不再支持
 * —— 那种场景应该拆成两个 type。
 * <p>
 * 声明类不必是 Bean，也可以用 {@code codingapi.script.metadata-scan-packages} 指定扫描包；
 * 这里加 {@code @Component} 只是为了让示例的扫描路径更直观。
 */
@Component
@ScriptType(type = "order", method = "execute", returnType = String.class,
        description = "订单结算脚本（KEY 模式示例）")
public class OrderScriptDeclaration {

    /**
     * 脚本运行环境：Groovy 里直接按字段名访问，例如 {@code order.name}。
     * <p>
     * 执行时必须由调用方通过 {@code binds} 传入同名对象，否则脚本里是 null。
     */
    @ScriptBind
    private LegacyOrder order;

    /**
     * 主函数参数：字段顺序即参数顺序，{@code @ScriptRequest("operator")} 里的是 Groovy 形参名。
     */
    @ScriptRequest("operator")
    private String operator;
}
