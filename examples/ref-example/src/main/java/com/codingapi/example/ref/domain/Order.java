package com.codingapi.example.ref.domain;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptField;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.domain.ScriptKeyRef;
import lombok.Getter;
import lombok.Setter;

/**
 * REF 模式的订单：脚本字段是值对象，业务侧拿到的始终是正文。
 * <p>
 * 和 KEY 模式的差别不在存储（列里同样是一个 varchar key），而在<b>谁持有正文</b>：
 * 这里业务对象手上就有正文，读列表、做校验、导出都不必再回表；
 * key 只是持久化细节，由框架在保存时回填。
 * <p>
 * 和 CONTENT 模式的差别在<b>key 从哪来</b>：CONTENT 的 {@code String} 里没有 key，
 * 保存时框架得按主键回查历史 key（一次 select）；这里 key 跟着值对象一起来，不需要查询。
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
     * REF 模式。
     * <p>
     * 值对象不可变：改正文必须 {@code change(content)} 换一个新实例。
     * 这不是风格偏好 —— Hibernate 对带 {@code AttributeConverter} 的属性靠 equals 做脏检查，
     * 原地改字段会让新旧值是同一个引用，被判定为「未变更」而漏掉 UPDATE。
     */
    @GroovyScript(type = "order", mode = ScriptMode.REF)
    private ScriptKeyRef script;
}
