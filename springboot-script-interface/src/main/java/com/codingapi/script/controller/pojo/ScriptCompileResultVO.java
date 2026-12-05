package com.codingapi.script.controller.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 语法校验结果
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScriptCompileResultVO {

    /**
     * 是否通过
     */
    private boolean success;

    /**
     * 失败原因
     */
    private String message;

    public static ScriptCompileResultVO success() {
        return new ScriptCompileResultVO(true, null);
    }

    public static ScriptCompileResultVO fail(String message) {
        return new ScriptCompileResultVO(false, message);
    }
}
