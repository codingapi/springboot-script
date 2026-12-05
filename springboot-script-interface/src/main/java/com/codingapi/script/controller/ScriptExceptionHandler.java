package com.codingapi.script.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/**
 * 脚本接口异常：把框架内部的 fail-fast 异常翻成 400 + 可读原因，
 * 前端编辑器才能把「元数据缺失」「正文为空」直接展示给使用者。
 */
@RestControllerAdvice
public class ScriptExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ScriptExceptionHandler.class);

    @ExceptionHandler({IllegalStateException.class, IllegalArgumentException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleIllegalState(RuntimeException e) {
        log.warn("脚本接口调用失败: {}", e.getMessage());
        return Map.of("message", e.getMessage() == null ? "脚本操作失败" : e.getMessage());
    }
}
