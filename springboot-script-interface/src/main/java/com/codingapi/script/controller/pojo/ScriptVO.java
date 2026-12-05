package com.codingapi.script.controller.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 脚本内容视图
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScriptVO {

    /**
     * 脚本 key
     */
    private String key;

    /**
     * 脚本正文
     */
    private String content;
}
