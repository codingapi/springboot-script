package com.codingapi.script.controller.pojo;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.Data;

/**
 * 脚本保存请求：不带 key 视为新建（由框架生成），带 key 则覆盖正文
 */
@Data
public class ScriptSaveRequest {

    /**
     * 元数据类型
     */
    private String type;

    /**
     * 脚本 key，为空表示新建
     */
    private String key;

    /**
     * 脚本正文
     * <p>
     * 兼容旧字段名 {@code script}（旧接口 {@code POST /api/groovy-script/save} 的请求体）。
     */
    @JsonAlias("script")
    private String content;
}
