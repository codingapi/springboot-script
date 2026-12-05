package com.codingapi.script.domain;

import com.codingapi.script.annotation.GroovyScript;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
public class Order {

    private long id;

    private String name;

    @GroovyScript(type = "order")
    private String script;

}
