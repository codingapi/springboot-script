package com.codingapi.example.content.domain;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptField;
import com.codingapi.script.annotation.ScriptMode;
import lombok.Getter;
import lombok.Setter;

/**
 * CONTENT 模式的订单：脚本字段就是一段 {@code String} 正文。
 * <p>
 * 字段类型和 KEY 模式一模一样（都是 {@code String}），差别全在<b>值是什么</b>：
 * 这里放正文，而库里那列放的还是 key —— key 由框架在落库时写回，业务侧看不见、也不需要。
 * <p>
 * 代价是保存时框架得先知道「这一行原来的 key 是什么」，所以每次保存多一次按主键回查
 * （{@code select script from t_order where id = ?}）；换来的是业务代码里彻底没有 key。
 */
@Setter
@Getter
public class Order {

    private long id;

    /** 标了 {@code @ScriptField} 的字段才会出现在编辑器提示里 */
    @ScriptField(description = "订单名称")
    private String name;

    @ScriptField(description = "商品数量")
    private int quantity;

    /**
     * 正文模式：字段值是脚本正文。
     * <p>
     * 必须显式写 {@code mode = CONTENT}：{@code String} 上 KEY 与 CONTENT 类型无法区分，
     * 注解的默认值是 KEY —— 漏写就把正文当成 key 存进库里了，而这种情况启动期看不出来。
     * <p>
     * 改正文直接赋值即可（{@code String} 靠值比较做脏检查）；清空（{@code null} 或空串）
     * 表示解除绑定，框架会把这一行的 key 置空，并删掉它原来指向的脚本行。
     */
    @GroovyScript(type = "order", mode = ScriptMode.CONTENT)
    private String script;
}
