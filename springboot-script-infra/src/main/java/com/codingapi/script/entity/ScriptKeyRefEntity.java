package com.codingapi.script.entity;

import com.codingapi.script.context.ScriptKeyGeneratorContext;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "t_script_key")
@NoArgsConstructor
@AllArgsConstructor
public class ScriptKeyRefEntity {

    /**
     * 脚本key
     */
    @Id
    @Column(name = "id")
    private String key;

    /**
     * 元信息类型
     */
    private String metaType;

    /**
     * 脚本内容
     */
    private String content;

    public ScriptKeyRefEntity(String metaType, String content) {
        this.key = ScriptKeyGeneratorContext.getInstance().generate(metaType);
        this.content = content;
        this.metaType = metaType;
    }


}
