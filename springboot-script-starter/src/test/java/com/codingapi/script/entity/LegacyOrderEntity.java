package com.codingapi.script.entity;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.convert.ScriptKeyRefConverter;
import com.codingapi.script.domain.ScriptKeyRef;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/**
 * 双模实体：同一个表里两种脚本字段并存
 * <ul>
 *     <li>{@code script} 是普通 varchar，值就是 key（KEY 模式，零改动）；</li>
 *     <li>{@code content_script} 同样是 varchar，但由转换器把正文与 key 互转（CONTENT 模式）。</li>
 * </ul>
 * 两列在数据库层面完全同构，所以「字段类型从 String 换成 ScriptKeyRef」不需要改表。
 */
@Setter
@Getter
@Entity
@Table(name = "t_legacy_order")
public class LegacyOrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    private String name;

    /**
     * KEY 模式：不加 {@code @Convert}，列值原样就是 key
     */
    @GroovyScript(type = "order", mode = ScriptMode.KEY)
    private String script;

    /**
     * CONTENT 模式：值对象携带正文，落库时转成 key
     */
    @GroovyScript(type = "order", mode = ScriptMode.CONTENT)
    @Convert(converter = ScriptKeyRefConverter.class)
    private ScriptKeyRef contentScript;

}
