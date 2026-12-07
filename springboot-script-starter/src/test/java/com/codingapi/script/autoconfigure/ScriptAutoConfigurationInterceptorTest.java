package com.codingapi.script.autoconfigure;

import com.codingapi.script.listener.ScriptEntityInterceptor;
import org.hibernate.cfg.SessionEventSettings;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

/**
 * 会话拦截器装配：业务方已配置拦截器时告警并替换，未配置时直接写入
 */
public class ScriptAutoConfigurationInterceptorTest {

    private Map<String, Object> customize(Map<String, Object> properties) {
        new ScriptAutoConfiguration().scriptPersistenceCustomizer().customize(properties);
        return properties;
    }

    @Test
    public void shouldRegisterInterceptorWhenAbsent() {
        Map<String, Object> properties = customize(new HashMap<>());

        Assertions.assertEquals(ScriptEntityInterceptor.class.getName(),
                properties.get(SessionEventSettings.INTERCEPTOR));
    }

    @Test
    public void shouldReplaceExistingInterceptor() {
        Map<String, Object> properties = new HashMap<>();
        properties.put(SessionEventSettings.INTERCEPTOR, "com.acme.MyInterceptor");

        Map<String, Object> result = customize(properties);

        Assertions.assertEquals(ScriptEntityInterceptor.class.getName(),
                result.get(SessionEventSettings.INTERCEPTOR),
                "框架会替换业务方已配置的拦截器, 因此必须告警");
    }
}
