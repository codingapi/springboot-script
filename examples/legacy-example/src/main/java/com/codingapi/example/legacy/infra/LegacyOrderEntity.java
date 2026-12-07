package com.codingapi.example.legacy.infra;

import com.codingapi.script.annotation.GroovyScript;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * KEY 模式的实体：脚本列是普通 {@code String}，不需要 {@code @Convert}。
 */
@Getter
@Setter
@Entity
@Table(name = "t_order")
public class LegacyOrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    private String name;

    private int quantity;

    /**
     * 列里存 key。框架的实体拦截器只在「引用了草稿」时才动手，
     * 其余情况完全不管这个字段 —— 存量项目因此可以零改动接入。
     */
    @GroovyScript(type = "order")
    private String script;
}
