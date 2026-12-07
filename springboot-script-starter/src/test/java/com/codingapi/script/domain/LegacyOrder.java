package com.codingapi.script.domain;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import lombok.Getter;
import lombok.Setter;

/**
 * 三模混用的业务对象，三种脚本字段挂在同一个聚合上：
 * <ul>
 *     <li>{@code script}：{@code String}，值是 key（KEY 模式，存量写法）；</li>
 *     <li>{@code refScript}：值对象携带正文与 key（REF 模式）；</li>
 *     <li>{@code bodyScript}：{@code String}，值是正文，key 由框架写回数据库列（CONTENT 模式）。</li>
 * </ul>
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
     * REF 模式：值对象同时携带正文与 key，保存时直接搬运，不需要查历史
     */
    @GroovyScript(type = "order", mode = ScriptMode.REF)
    private ScriptKeyRef refScript;

    /**
     * CONTENT 模式：字段值是正文，落库时框架把 key 写回列，更新时复用历史 key
     */
    @GroovyScript(type = "order", mode = ScriptMode.CONTENT)
    private String bodyScript;

}
