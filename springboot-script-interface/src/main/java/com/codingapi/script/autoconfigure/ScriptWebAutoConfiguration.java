package com.codingapi.script.autoconfigure;

import com.codingapi.script.controller.GroovyScriptCompatController;
import com.codingapi.script.controller.ScriptController;
import com.codingapi.script.controller.ScriptExceptionHandler;
import com.codingapi.script.controller.ScriptMetadataController;
import com.codingapi.script.executor.ScriptExecutor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

/**
 * 脚本接口层自动装配：只在 Web 应用且脚本执行器就绪时生效。
 * <p>
 * 用显式 Bean 注册而不是包扫描，避免把框架内部的控制器变成「不可关闭」的隐式行为
 * （{@code codingapi.script.web.enable=false} 可整体关闭）。
 */
@AutoConfiguration(afterName = "com.codingapi.script.autoconfigure.ScriptAutoConfiguration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = "org.springframework.web.servlet.DispatcherServlet")
@ConditionalOnBean(ScriptExecutor.class)
@ConditionalOnProperty(prefix = "codingapi.script.web", name = "enable", havingValue = "true", matchIfMissing = true)
public class ScriptWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ScriptMetadataController scriptMetadataController() {
        return new ScriptMetadataController();
    }

    @Bean
    @ConditionalOnMissingBean
    public ScriptController scriptController(ScriptExecutor scriptExecutor, ObjectMapper objectMapper) {
        return new ScriptController(scriptExecutor, objectMapper);
    }

    /**
     * 旧框架接口兼容层（{@code /api/groovy-script/*}），默认开启。
     * <p>
     * 迁移完成后可以关掉：{@code codingapi.script.web.legacy-api=false}。
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "codingapi.script.web", name = "legacy-api",
            havingValue = "true", matchIfMissing = true)
    public GroovyScriptCompatController groovyScriptCompatController(ScriptExecutor scriptExecutor) {
        return new GroovyScriptCompatController(scriptExecutor);
    }

    @Bean
    @ConditionalOnMissingBean
    public ScriptExceptionHandler scriptExceptionHandler() {
        return new ScriptExceptionHandler();
    }
}
