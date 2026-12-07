package com.codingapi.script.autoconfigure;

import com.codingapi.script.controller.ScriptController;
import com.codingapi.script.executor.ScriptExecutor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.ComponentScan;

/**
 * 脚本接口层自动装配：只在 Web 应用且脚本执行器就绪时生效。
 * <p>
 * 用包扫描而不是逐个 {@code @Bean} 声明控制器：接口层的类都是
 * {@code @RestController} / {@code @RestControllerAdvice}，加一个控制器就要回来改装配类的做法
 * 是纯体力活，而且容易漏。扫描范围用 {@code basePackageClasses} 指定，
 * 将来接口层挪包，这里跟着走。
 * <p>
 * 整体开关仍然是显式的：{@code codingapi.script.web.enable=false} 时本类整段不生效，
 * 控制器一个都不会进容器（旧兼容层另有 {@code codingapi.script.web.legacy-api}）。
 * <p>
 * 代价：{@code @ComponentScan} 与 {@code @ConditionalOnMissingBean} 不能共存，
 * 控制器因此不再「业务方声明同名 Bean 即可替换」。要替换就关掉本装配自己写。
 */
@AutoConfiguration(after = ScriptAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = "org.springframework.web.servlet.DispatcherServlet")
@ConditionalOnBean(ScriptExecutor.class)
@ConditionalOnProperty(prefix = "codingapi.script.web", name = "enable", havingValue = "true", matchIfMissing = true)
@ComponentScan(basePackageClasses = ScriptController.class)
public class ScriptWebAutoConfiguration {

}
