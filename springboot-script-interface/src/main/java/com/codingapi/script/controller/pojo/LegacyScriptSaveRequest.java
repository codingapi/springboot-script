package com.codingapi.script.controller.pojo;

import lombok.Data;

/**
 * 旧接口保存请求（{@code POST /api/groovy-script/save}）。
 * <p>
 * 字段名保持旧框架的 {@code key} + {@code script}，不改名、不加 type：
 * 旧客户端不用改一行代码。新接口用 {@link ScriptSaveRequest}，额外支持 {@code type} 与草稿。
 */
@Data
public class LegacyScriptSaveRequest {

    /**
     * 脚本 key（旧接口要求必填，不支持通过接口新建）
     */
    private String key;

    /**
     * 脚本正文
     */
    private String script;
}
