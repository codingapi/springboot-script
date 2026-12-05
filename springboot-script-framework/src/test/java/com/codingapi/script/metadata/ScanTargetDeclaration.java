package com.codingapi.script.metadata;

import com.codingapi.script.annotation.ScriptRequest;
import com.codingapi.script.annotation.ScriptType;

/**
 * 非 Bean 的声明类，供包扫描用例使用
 */
@ScriptType(type = "scan-notify", method = "send")
public class ScanTargetDeclaration {

    @ScriptRequest("message")
    private String message;

}
