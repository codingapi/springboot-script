package com.codingapi.script.domain;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import lombok.Getter;
import lombok.Setter;

/**
 * 存量风格的业务对象：脚本字段是 {@code String}，值就是脚本 key（KEY 模式）。
 * <p>
 * 同一个对象上还挂了一个 CONTENT 模式字段，用来验证两种模式可以在一个聚合里混用。
 */
@Setter
@Getter
public class LegacyOrder {

    private long id;

    private String name;

    /**
     * 旧框架写法：字段值是 key，业务侧自己拿 key 去执行
     */
    @GroovyScript(type = "order")
    private String script;

    /**
     * 新写法：字段值是正文，key 由框架维护
     */
    @GroovyScript(type = "order", mode = ScriptMode.CONTENT)
    private ScriptKeyRef contentScript;

}
