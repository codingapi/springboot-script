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
 * 用显式 Bean 注册而不是包扫描，三个理由：
 * <ul>
 *     <li>包扫描是「整包接管」，一旦接口层多一个非控制器组件（拦截器、切面、内部协作类），
 *     会被顺带拉进容器，装配边界从「四个 Bean」退化成「这个包里的所有东西」；</li>
 *     <li>{@code @ComponentScan} 与 {@code @ConditionalOnMissingBean} 不能叠加，
 *     控制器会失去「业务方声明同名 Bean 即可替换」的能力；</li>
 *     <li>逐个声明时，{@code legacy-api} 这类开关能落在 {@code @Bean} 方法上，
 *     不需要把配置注解塞进 interface 模块。</li>
 * </ul>
 * 代价是新增控制器要回来加一行，接受这个代价 —— 控制器数量稳定，且这行代码是最直观的装配清单。
 */
@AutoConfiguration(after = ScriptAutoConfiguration.class)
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
