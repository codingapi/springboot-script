package com.codingapi.example.legacy.domain;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptField;
import com.codingapi.script.annotation.ScriptMode;
import lombok.Data;

/**
 * 存量风格的订单。
 * <p>
 * 和旧框架唯一的变化是 {@code @GroovyScript} 上多了一个 {@code type}：
 * 旧框架的元数据（方法名、返回类型、绑定、参数）跟着脚本行存在库里，
 * 新框架按 {@code type} 从 {@code ScriptMetadataProvider} 里取
 * （{@link com.codingapi.example.legacy.metadata.OrderScriptMetadataProvider}）。
 * <p>
 * 字段类型仍然是 {@code String}，列里存的是 key —— 表结构和存量数据都不用动。
 */
@Data
public class LegacyOrder {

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
     * 不写 {@code mode = KEY} 也行（{@code String} 会被推断成 KEY），
     * 显式写是为了以后有人把字段改成 {@code ScriptKeyRef} 时编译期就报错。
     */
    @GroovyScript(type = "order", mode = ScriptMode.KEY)
    private String script;
}
