package com.codingapi.script.metadata;

import com.codingapi.script.annotation.ScriptType;
import org.springframework.stereotype.Component;

/**
 * 只声明类型、不声明主函数：执行时退化为「整段脚本当作主体运行」
 */
@Component
@ScriptType(type = "plain-run", description = "无主函数的脚本")
public class PlainRunScriptDeclaration {
}
