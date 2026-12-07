package com.codingapi.script.autoconfigure;

import com.codingapi.script.controller.GroovyScriptCompatController;
import com.codingapi.script.controller.ScriptController;
import com.codingapi.script.controller.ScriptExceptionHandler;
import com.codingapi.script.controller.ScriptMetadataController;
import com.codingapi.script.executor.ScriptExecutor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 接口层是包扫描进来的，所以「扫没扫到」必须有用例守着：
 * 一旦控制器丢了，症状是所有 HTTP 接口 404，而不是启动失败。
 * <p>
 * 用 {@link WebApplicationContextRunner} 起最小 Web 上下文，不碰数据库、不共享静态上下文。
 */
public class ScriptWebAutoConfigurationTest {

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ScriptWebAutoConfiguration.class))
            .withBean(ScriptExecutor.class)
            .withBean(ObjectMapper.class);

    @Test
    public void shouldScanAllControllers() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(ScriptController.class);
            assertThat(context).hasSingleBean(ScriptMetadataController.class);
            assertThat(context).hasSingleBean(ScriptExceptionHandler.class);
            // 旧兼容层默认开启
            assertThat(context).hasSingleBean(GroovyScriptCompatController.class);
        });
    }

    @Test
    public void legacyApiOff_shouldSkipOnlyCompatController() {
        runner.withPropertyValues("codingapi.script.web.legacy-api=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(GroovyScriptCompatController.class);
                    assertThat(context).hasSingleBean(ScriptController.class);
                    assertThat(context).hasSingleBean(ScriptMetadataController.class);
                });
    }

    @Test
    public void webOff_shouldScanNothing() {
        runner.withPropertyValues("codingapi.script.web.enable=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(ScriptController.class);
                    assertThat(context).doesNotHaveBean(ScriptMetadataController.class);
                    assertThat(context).doesNotHaveBean(ScriptExceptionHandler.class);
                    assertThat(context).doesNotHaveBean(GroovyScriptCompatController.class);
                });
    }

    @Test
    public void withoutScriptExecutor_shouldScanNothing() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ScriptWebAutoConfiguration.class))
                .withBean(ObjectMapper.class)
                .run(context -> assertThat(context).doesNotHaveBean(ScriptController.class));
    }
}
