package com.codingapi.script.domain;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
public class Order {

    private long id;

    private String name;

    /**
     * 脚本字段：领域对象始终持有真实脚本正文，key 由框架在持久化时维护
     * <p>
     * 注解只为提供 metadata 的 type，去掉注解也能工作（type 为空）。
     */
    @GroovyScript(type = "order", mode = ScriptMode.REF)
    private ScriptKeyRef script;

    /**
     * 子对象，内部还有脚本字段，用于验证深度扫描
     */
    private OrderLine line;

}
