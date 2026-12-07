package com.codingapi.script.controller;

/**
 * 脚本接口错误码。
 * <p>
 * 旧框架只约定「{@code errCode} 是给前端做分支判断的稳定标识、{@code errMessage} 是给人看的描述」，
 * 没有集中定义过错误码常量。这里把它们收敛到一处，<b>新旧接口共用同一套码</b>，
 * 前端迁移时不需要维护两套错误分支。
 * <p>
 * 新增错误码请沿用 {@code script.<对象>.<原因>} 的命名，便于前端按前缀归类。
 */
public final class ScriptErrorCodes {

    /**
     * 脚本不存在（旧框架原样沿用的码，前端已依赖，不要改名）
     */
    public static final String SCRIPT_NULL = "script.null";

    /**
     * 脚本 key 为空
     */
    public static final String KEY_NULL = "script.key.null";

    /**
     * 脚本编译失败（语法错误）
     */
    public static final String COMPILE_ERROR = "script.compile.error";

    /**
     * 元数据缺失：字段没有声明 {@code @GroovyScript(type)}，或该 type 没有被 {@code ScriptMetadataProvider} 定义
     */
    public static final String METADATA_NULL = "script.metadata.null";

    /**
     * 脚本执行失败：正文为空、方法不存在、返回值类型不匹配等
     */
    public static final String EXECUTE_ERROR = "script.execute.error";

    /**
     * 请求体不合法：JSON 解析失败、缺必填字段
     */
    public static final String REQUEST_ERROR = "script.request.error";

    private ScriptErrorCodes() {
    }
}
