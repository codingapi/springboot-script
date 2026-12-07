package com.codingapi.script.entity;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.convert.ScriptContentConverter;
import com.codingapi.script.convert.ScriptKeyRefConverter;
import com.codingapi.script.domain.ScriptKeyRef;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/**
 * 三模实体：同一个表里三种脚本字段并存。
 * <ul>
 *     <li>{@code script}：普通 varchar，值就是 key（KEY 模式，零改动）；</li>
 *     <li>{@code ref_script}：同样是 varchar，由转换器把正文与 key 互转（REF 模式）；</li>
 *     <li>{@code body_script}：普通 varchar，实体上放正文，列里放 key —— 换值由拦截器完成（CONTENT 模式）。</li>
 * </ul>
 * 三列在数据库层面完全同构（都是存 key 的 varchar），所以模式切换只是字段声明改动，不用改表。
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
     * REF 模式：值对象携带正文，落库时转成 key
     */
    @GroovyScript(type = "order", mode = ScriptMode.REF)
    @Convert(converter = ScriptKeyRefConverter.class)
    private ScriptKeyRef refScript;

    /**
     * CONTENT 模式：实体上是正文，列里是 key —— 没有转换器，换值由拦截器回写 state 完成
     * <p>
     * 字段长度按 key 来定（key 是 32 位随机串），不是按正文来定：正文存在脚本表里。
     */
    @GroovyScript(type = "order", mode = ScriptMode.CONTENT)
    @Convert(converter = ScriptContentConverter.class)
    @Column(name = "body_script", length = 64)
    private String bodyScript;

}
