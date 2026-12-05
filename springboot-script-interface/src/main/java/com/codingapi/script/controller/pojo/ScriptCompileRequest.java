package com.codingapi.script.controller.pojo;

import lombok.Data;

/**
 * 语法校验请求
 */
@Data
public class ScriptCompileRequest {

    /**
     * 脚本正文
     */
    private String content;
}
