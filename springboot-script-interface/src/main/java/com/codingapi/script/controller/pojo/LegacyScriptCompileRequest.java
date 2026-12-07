package com.codingapi.script.controller.pojo;

import lombok.Data;

/**
 * 旧接口编译请求（{@code POST /api/groovy-script/compile}）。
 * <p>
 * 字段名保持旧框架的 {@code script} + {@code cache}：
 * {@code cache=true} 表示把编译结果放进缓存（编辑器保存前预热）。
 */
@Data
public class LegacyScriptCompileRequest {

    /**
     * 脚本正文
     */
    private String script;

    /**
     * 是否缓存编译结果
     */
    private boolean cache;
}
