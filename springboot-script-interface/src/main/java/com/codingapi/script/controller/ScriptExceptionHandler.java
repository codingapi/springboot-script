package com.codingapi.script.controller;

import com.codingapi.springboot.framework.dto.response.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/**
 * 脚本接口异常：统一翻成旧框架的响应信封。
 * <p>
 * 三条约束：
 * <ol>
 *     <li>错误也是 <b>HTTP 200</b> —— 旧框架的 {@code ServletExceptionHandler} 就是这么做的，
 *     前端靠 {@code success} 判断，把它改成 4xx 会被旧前端当成网络错误；</li>
 *     <li>原因放 {@code errMessage}，不放到 Spring 默认的错误体里；</li>
 *     <li>只作用于脚本自己的三个控制器（{@code assignableTypes}），
 *     不用全局 {@code @RestControllerAdvice} 去吞使用方业务接口的异常。</li>
 * </ol>
 */
@RestControllerAdvice(assignableTypes = {
        ScriptController.class,
        ScriptMetadataController.class,
        GroovyScriptCompatController.class
})
public class ScriptExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ScriptExceptionHandler.class);

    /**
     * 业务校验类异常：元数据缺失、正文为空、参数不合法
     */
    @ExceptionHandler({IllegalStateException.class, IllegalArgumentException.class})
    public Response handleIllegalState(RuntimeException e) {
        log.warn("脚本接口调用失败: {}", e.getMessage());
        return Response.buildFailure(ScriptErrorCodes.EXECUTE_ERROR, message(e, "脚本操作失败"));
    }

    /**
     * 请求体不合法：JSON 解析失败、缺必填参数
     */
    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class})
    public Response handleBadRequest(Exception e) {
        log.warn("脚本接口请求体不合法: {}", e.getMessage());
        return Response.buildFailure(ScriptErrorCodes.REQUEST_ERROR, message(e, "请求体不合法"));
    }

    /**
     * 控制器里显式抛出的状态异常（例如使用方自定义扩展时）也压平成 200 信封
     */
    @ExceptionHandler(ResponseStatusException.class)
    public Response handleResponseStatus(ResponseStatusException e) {
        log.warn("脚本接口状态异常: {}", e.getMessage());
        String errCode = e.getStatusCode() == HttpStatus.NOT_FOUND
                ? ScriptErrorCodes.SCRIPT_NULL
                : ScriptErrorCodes.REQUEST_ERROR;
        return Response.buildFailure(errCode, message(e, "脚本操作失败"));
    }

    private String message(Exception e, String fallback) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? fallback : message;
    }
}
