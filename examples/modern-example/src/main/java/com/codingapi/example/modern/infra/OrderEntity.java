package com.codingapi.example.modern.infra;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.convert.ScriptKeyRefConverter;
import com.codingapi.script.domain.ScriptKeyRef;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * REF 模式的实体。
 * <p>
 * 和 KEY 模式的实体相比只多了一个 {@code @Convert}：
 * 转换器负责「字段值 ↔ key」双向映射，读的时候顺便按 key 把正文取回来（走缓存）。
 * 写库不归它管 —— 脚本行由框架的拦截器通过 JDBC 写，避免 flush 期间追加的写动作被丢弃。
 */
@Getter
@Setter
@Entity
@Table(name = "t_order")
public class OrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    private String name;

    private int quantity;

    @GroovyScript(type = "order", mode = ScriptMode.REF)
    @Convert(converter = ScriptKeyRefConverter.class)
    private ScriptKeyRef script;
}
