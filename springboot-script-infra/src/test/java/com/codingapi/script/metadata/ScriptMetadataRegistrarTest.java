package com.codingapi.script.metadata;

import com.codingapi.script.annotation.ScriptField;
import com.codingapi.script.context.GroovyMetadataContext;
import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.schema.GroovyMetadata;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationContext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 元数据注册：provider 收集、type 重复检测、schema 生成。
 * <p>
 * 元数据只进内存上下文，不落库 —— 落库链路已移除。
 */
public class ScriptMetadataRegistrarTest {

    static class ManualData {
        @ScriptField(description = "手动绑定的字段")
        String code;
    }

    @AfterEach
    public void tearDown() {
        ScriptMetadataContext.getInstance().clear();
        GroovyMetadataContext.getInstance().clear();
    }

    private ObjectProvider<EntityManagerFactory> noEntityManagerFactory() {
        ObjectProvider<EntityManagerFactory> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        return provider;
    }

    private ScriptMetadataRegistrar registrar(ApplicationContext context) {
        return new ScriptMetadataRegistrar(context, false, noEntityManagerFactory());
    }

    private ApplicationContext context(List<ScriptMetadataProvider> providers) {
        ApplicationContext context = mock(ApplicationContext.class);
        Map<String, ScriptMetadataProvider> beans = new LinkedHashMap<>();
        for (ScriptMetadataProvider provider : providers) {
            beans.put(provider.getClass().getName() + beans.size(), provider);
        }
        when(context.getBeansOfType(ScriptMetadataProvider.class)).thenReturn(beans);
        return context;
    }

    @Test
    public void shouldRegisterMetadataFromProvider() {
        ScriptMetadataProvider provider = () -> List.of(ScriptMetadata.builder("manual-order")
                .method("manualRun")
                .returnType(String.class)
                .binds(Map.of("order", ManualData.class))
                .build());

        registrar(context(List.of(provider))).run(null);

        ScriptMetadata metadata = ScriptMetadataContext.getInstance().getByType("manual-order");
        Assertions.assertNotNull(metadata);
        Assertions.assertEquals("manualRun", metadata.getMethod());
        Assertions.assertEquals(String.class, metadata.getReturnType());

        GroovyMetadata schema = GroovyMetadataContext.getInstance().getByType("manual-order");
        Assertions.assertNotNull(schema, "元数据要产出编辑器 schema");
        Assertions.assertEquals("manualRun", schema.getMainMethod());
        Assertions.assertEquals(1, schema.getBinds().size());
        Assertions.assertNotNull(schema.getType("ManualData"), "绑定类型要被反射展开");
    }

    @Test
    public void shouldRegisterNothingWhenNoProvider() {
        registrar(context(List.of())).run(null);

        Assertions.assertTrue(ScriptMetadataContext.getInstance().list().isEmpty());
        Assertions.assertNull(GroovyMetadataContext.getInstance().getByType("order"));
    }

    @Test
    public void shouldRegisterEveryMetadataOfOneProvider() {
        ScriptMetadataProvider provider = () -> List.of(
                ScriptMetadata.builder("first").method("run").build(),
                ScriptMetadata.builder("second").method("exec").build());

        registrar(context(List.of(provider))).run(null);

        Assertions.assertEquals("run", ScriptMetadataContext.getInstance().getByType("first").getMethod());
        Assertions.assertEquals("exec", ScriptMetadataContext.getInstance().getByType("second").getMethod());
    }

    @Test
    public void shouldTolerateNullFromProvider() {
        ScriptMetadataProvider provider = () -> null;

        registrar(context(List.of(provider))).run(null);

        Assertions.assertTrue(ScriptMetadataContext.getInstance().list().isEmpty());
    }

    @Test
    public void shouldFailWhenProviderReturnsBlankType() {
        ScriptMetadataProvider provider = () -> List.of(ScriptMetadata.builder(" ").build());

        ScriptMetadataRegistrar registrar = registrar(context(List.of(provider)));
        Assertions.assertThrows(IllegalStateException.class, () -> registrar.run(null));
    }

    @Test
    public void shouldFailWhenProviderReturnsNullMetadata() {
        ScriptMetadataProvider provider = () -> {
            List<ScriptMetadata> list = new ArrayList<>();
            list.add(null);
            return list;
        };

        ScriptMetadataRegistrar registrar = registrar(context(List.of(provider)));
        Assertions.assertThrows(IllegalStateException.class, () -> registrar.run(null));
    }

    @Test
    public void shouldFailWhenTwoProvidersDefineSameType() {
        ScriptMetadataProvider first = () -> List.of(ScriptMetadata.builder("dup").build());
        ScriptMetadataProvider second = () -> List.of(ScriptMetadata.builder("dup").build());

        ScriptMetadataRegistrar registrar = registrar(context(List.of(first, second)));
        IllegalStateException error = Assertions.assertThrows(IllegalStateException.class, () -> registrar.run(null));
        Assertions.assertTrue(error.getMessage().contains("dup"));
    }

    @Test
    public void shouldBeIdempotentOnRepeatedRun() {
        ScriptMetadataProvider provider = () -> List.of(ScriptMetadata.builder("order").method("execute").build());
        ApplicationContext context = context(List.of(provider));
        ScriptMetadataRegistrar registrar = registrar(context);

        registrar.run(null);
        registrar.run(null);

        Assertions.assertEquals(1, ScriptMetadataContext.getInstance().list().size());
        Assertions.assertEquals("execute", ScriptMetadataContext.getInstance().getByType("order").getMethod());
    }
}
