package com.codingapi.script.domain;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import lombok.Getter;
import lombok.Setter;

/**
 * 子对象：自身带脚本字段，同时反向引用父对象（环形引用，扫描时必须能正常终止）
 */
@Setter
@Getter
public class OrderLine {

    private String title;

    @GroovyScript(type = "orderLine", mode = ScriptMode.REF)
    private ScriptKeyRef note;

    private Order order;

}
