package com.codingapi.script.controller.pojo;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 编辑器「测试运行」请求。
 * <p>
 * binds 里是 JSON 值，按元数据声明的绑定类型反序列化成真实对象再注入脚本；
 * args 按主函数参数顺序传入。
 */
@Data
public class ScriptExecuteRequest {

    /**
     * 元数据类型
     */
    private String type;

    /**
     * 待执行的脚本正文
     */
    private String content;

    /**
     * 绑定数据
     */
    private Map<String, Object> binds;

    /**
     * 主函数参数
     */
    private List<Object> args;
}
