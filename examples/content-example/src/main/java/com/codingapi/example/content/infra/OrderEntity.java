package com.codingapi.example.content.infra;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.convert.ScriptContentConverter;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * CONTENT 模式的实体。
 * <p>
 * 和 KEY 模式的实体相比只多了一个 {@code @Convert}，但它只负责<b>读</b>方向
 * （列里的 key → 字段里的正文）：
 * <ul>
 *     <li>读：{@code ScriptContentConverter} 按 key 取回正文（命中缓存就不查库）；</li>
 *     <li>写：转换器拿不到「这一行的历史 key」，所以落库时由拦截器按主键回查后把 key 写回
 *     state，转换器的 {@code convertToDatabaseColumn} 只是原样放行。</li>
 * </ul>
 * 两个方向分工在两个地方，看着别扭，但这是 Hibernate 6 里唯一能同时覆盖读写的组合：
 * {@code Interceptor#onLoad} 已经不再被调用，读方向只剩转换器可以介入。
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

    @GroovyScript(type = "order", mode = ScriptMode.CONTENT)
    @Convert(converter = ScriptContentConverter.class)
    private String script;
}
