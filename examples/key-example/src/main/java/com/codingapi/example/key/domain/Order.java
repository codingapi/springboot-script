package com.codingapi.example.key.domain;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptField;
import com.codingapi.script.annotation.ScriptMode;
import lombok.Data;

/**
 * KEY 模式的订单：脚本字段就是脚本 key。
 * <p>
 * 这是存量项目升级到新框架的形态 —— 字段类型、列、数据都不用动，唯一的改动是
 * {@code @GroovyScript} 上多了一个 {@code type}：旧框架的元数据（方法名、返回类型、绑定、参数）
 * 跟着脚本行存在库里，新框架按 {@code type} 从 {@code ScriptMetadataProvider} 里取
 * （{@link com.codingapi.example.key.metadata.OrderScriptMetadataProvider}）。
 * <p>
 * 另外两个示例（{@code content-example} / {@code ref-example}）的字段声明不同，
 * 但库里同样是「一个存 key 的 varchar」—— 三者可以逐字段互换，不需要改表。
 */
@Data
public class Order {

    private long id;

    /**
     * {@code @ScriptField} 决定这个字段出不出现在编辑器提示里。
     * 不标也能执行（脚本照样能读 {@code order.name}），只是维护界面拿不到字段说明。
     */
    @ScriptField(description = "订单名称")
    private String name;

    @ScriptField(description = "商品数量")
    private int quantity;

    /**
     * KEY 模式：业务侧只有 key，正文由框架按 key 取回。
     * <p>
     * {@code String} 上注解的默认模式就是 KEY，所以 {@code mode} 可以不写；
     * 这里显式写出来是为了让读者一眼看出这个字段用的是哪种模式 ——
     * 毕竟同一个 {@code String} 也能是 CONTENT（正文），只靠类型分不出来。
     */
    @GroovyScript(type = "order", mode = ScriptMode.KEY)
    private String script;
}
