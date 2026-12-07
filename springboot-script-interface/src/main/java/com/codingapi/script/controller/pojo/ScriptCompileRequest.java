package com.codingapi.script.controller.pojo;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.Data;

/**
 * 语法校验请求
 */
@Data
public class ScriptCompileRequest {

    /**
     * 脚本正文
     * <p>
     * 兼容旧字段名 {@code script}：旧编辑器直接改接口地址即可继续工作。
     */
    @JsonAlias("script")
    private String content;

    /**
     * 是否把编译结果放入缓存（旧接口的字段，默认 false）
     */
    private boolean cache;
}
