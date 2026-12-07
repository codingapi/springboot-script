package com.codingapi.script.entity;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.convert.ScriptKeyRefConverter;
import com.codingapi.script.domain.ScriptKeyRef;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
@Entity
@Table(name = "t_order")
public class OrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    private String name;

    /**
     * 脚本列：库里存 key，字段上是 {@link ScriptKeyRef} 值对象。
     * <p>
     * 这里的注解是可选的，只用于告诉框架「这个字段的脚本属于哪个 type」；
     * 不加注解时脚本照样落库，只是 meta_type 为空。
     */
    @GroovyScript(type = "order", mode = ScriptMode.REF)
    @Convert(converter = ScriptKeyRefConverter.class)
    private ScriptKeyRef script;

}
