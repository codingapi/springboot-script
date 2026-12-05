package com.codingapi.script.domain;

import com.codingapi.script.context.ScriptKeyGeneratorContext;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
public class ScriptKeyRef {

    /**
     * 脚本key
     */
    private String key;

    /**
     * 元信息类型
     */
    private String metaType;

    /**
     * 脚本内容
     */
    private String content;

    public ScriptKeyRef(String metaType, String content) {
        this.key = ScriptKeyGeneratorContext.getInstance().generate(metaType);
        this.content = content;
        this.metaType = metaType;
    }


}
