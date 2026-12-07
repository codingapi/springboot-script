package com.codingapi.script.controller;

import com.codingapi.script.annotation.ScriptBind;
import com.codingapi.script.annotation.ScriptType;
import com.codingapi.script.context.GroovyMetadataContext;
import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.controller.pojo.ScriptExecuteRequest;
import lombok.Data;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 接口层：元数据查询、脚本读写、语法校验、试运行
 */
public class ScriptControllerTest {

    @Data
    public static class BindOrder {
        private String name;
    }

    @ScriptType(type = "order", method = "execute", description = "订单脚本")
    public static class OrderDeclaration {
        @ScriptBind
        private BindOrder order;
    }

    private InMemoryScriptRepository repository;

    private MockMvc mockMvc;

    @BeforeEach
    public void setUp() {
        this.repository = new InMemoryScriptRepository();
        ScriptKeyRefContext.getInstance().register(this.repository);

        ScriptMetadataContext.getInstance().clear();
        ScriptMetadataContext.getInstance().register(
                com.codingapi.script.scanner.ScriptMetadataScanner.scan(OrderDeclaration.class));
        GroovyMetadataContext.getInstance().clear();
        GroovyMetadataContext.getInstance().register("order",
                com.codingapi.script.scanner.GroovyMetadataScanner.scan(OrderDeclaration.class));

        this.mockMvc = MockMvcBuilders.standaloneSetup(
                        new ScriptMetadataController(),
                        new GroovyScriptCompatController(new com.codingapi.script.executor.ScriptExecutor()),
                        new ScriptController(new com.codingapi.script.executor.ScriptExecutor(),
                                new com.fasterxml.jackson.databind.ObjectMapper()))
                .setControllerAdvice(new ScriptExceptionHandler())
                .build();
    }

    @Test
    public void shouldListMetadata() throws Exception {
        // 列表用 MultiResponse：data.total + data.list
        mockMvc.perform(MockMvcRequestBuilders.get("/api/script/metadata"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].type").value("order"))
                .andExpect(jsonPath("$.data.list[0].method").value("execute"))
                .andExpect(jsonPath("$.data.list[0].binds[0].name").value("order"))
                .andExpect(jsonPath("$.data.list[0].binds[0].dataType").value("BindOrder"));
    }

    @Test
    public void shouldGetMetadataByType() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/script/metadata/order"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.description").value("订单脚本"));

        // 未知类型不是 404，而是 200 + success=false
        mockMvc.perform(MockMvcRequestBuilders.get("/api/script/metadata/unknown"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errCode").value(ScriptErrorCodes.METADATA_NULL));
    }

    @Test
    public void shouldReturnEditorSchema() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/script/metadata/order/schema"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.mainMethod").value("execute"))
                .andExpect(jsonPath("$.data.binds[0].name").value("order"));
    }

    @Test
    public void shouldCreateScriptWithoutKey() throws Exception {
        String body = mockMvc.perform(MockMvcRequestBuilders.post("/api/script")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"order\",\"content\":\"def execute() { 1 }\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content").value("def execute() { 1 }"))
                .andReturn().getResponse().getContentAsString();

        String key = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(body).get("data").get("key").asText();
        Assertions.assertFalse(key.isBlank());
        Assertions.assertEquals(1, repository.rows.size());

        mockMvc.perform(MockMvcRequestBuilders.get("/api/script/" + key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").value("def execute() { 1 }"));
    }

    @Test
    public void shouldOverwriteExistingKey() throws Exception {
        this.repository.rows.put("k1", "def execute() { 1 }");

        mockMvc.perform(MockMvcRequestBuilders.post("/api/script")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"order\",\"key\":\"k1\",\"content\":\"def execute() { 2 }\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("k1"));

        Assertions.assertEquals(1, repository.rows.size());
        Assertions.assertEquals("def execute() { 2 }", repository.rows.get("k1"));
    }

    @Test
    public void shouldReadBackUnknownKeyAsFailureEnvelope() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/script/none"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errCode").value(ScriptErrorCodes.SCRIPT_NULL));
    }

    @Test
    public void shouldValidateSyntax() throws Exception {
        // 校验没有 data：通过就是 success=true
        mockMvc.perform(MockMvcRequestBuilders.post("/api/script/compile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"def execute() { 1 }\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").doesNotExist());

        mockMvc.perform(MockMvcRequestBuilders.post("/api/script/compile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"def execute( {\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errCode").value(ScriptErrorCodes.COMPILE_ERROR));
    }

    @Test
    public void shouldExecuteWithConvertedBinds() throws Exception {
        ScriptExecuteRequest request = new ScriptExecuteRequest();
        request.setType("order");
        request.setContent("def execute() { return order.name }");
        Map<String, Object> binds = new HashMap<>();
        binds.put("order", Map.of("name", "A-1"));
        request.setBinds(binds);

        String json = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(request);

        mockMvc.perform(MockMvcRequestBuilders.post("/api/script/execute")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value("A-1"));
    }

    @Test
    public void shouldFailFastOnMissingMetadata() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.post("/api/script/execute")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"unknown\",\"content\":\"1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errMessage").isNotEmpty());
    }

    @Test
    public void shouldSaveDraftThenPublish() throws Exception {
        String body = mockMvc.perform(MockMvcRequestBuilders.post("/api/script/draft")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"order\",\"content\":\"def execute() { 1 }\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        String key = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(body).get("data").get("key").asText();
        Assertions.assertTrue(this.repository.drafts.contains(key), "草稿状态应被记录");

        mockMvc.perform(MockMvcRequestBuilders.post("/api/script/" + key + "/publish"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value(key))
                .andExpect(jsonPath("$.data.promoted").value(true));

        mockMvc.perform(MockMvcRequestBuilders.post("/api/script/" + key + "/publish"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.promoted").value(false));
    }

    @Test
    public void shouldReadDraftContentViaSameKey() throws Exception {
        String body = mockMvc.perform(MockMvcRequestBuilders.post("/api/script/draft")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"order\",\"content\":\"def execute() { 2 }\"}"))
                .andReturn().getResponse().getContentAsString();

        String key = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(body).get("data").get("key").asText();

        mockMvc.perform(MockMvcRequestBuilders.get("/api/script/" + key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").value("def execute() { 2 }"));
    }

    @Test
    public void shouldReturnFailureWhenPublishingUnknownKey() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.post("/api/script/none/publish"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errCode").value(ScriptErrorCodes.SCRIPT_NULL));
    }

    @Test
    public void shouldKeepLegacyApiWorking() throws Exception {
        ScriptKeyRefContext.getInstance().save("order",
                com.codingapi.script.domain.ScriptKeyRef.of("k1", "def execute() { 1 }"));

        // 旧读接口：query 参数 key，data 直接是正文
        mockMvc.perform(MockMvcRequestBuilders.get("/api/groovy-script/getScript").param("key", "k1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value("def execute() { 1 }"));

        // 旧元数据接口：结构仍是 mainMethod / returnType / ...
        mockMvc.perform(MockMvcRequestBuilders.get("/api/groovy-script/getMetadata").param("key", "k1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.mainMethod").value("execute"));

        // 旧保存接口：字段名是 script
        mockMvc.perform(MockMvcRequestBuilders.post("/api/groovy-script/save")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"k1\",\"script\":\"def execute() { 2 }\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        Assertions.assertEquals("def execute() { 2 }", this.repository.rows.get("k1"));

        // 旧编译接口：字段名是 script + cache
        mockMvc.perform(MockMvcRequestBuilders.post("/api/groovy-script/compile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"script\":\"def execute() { 1 }\",\"cache\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    public void shouldReturnLegacyFailureEnvelopeForUnknownKey() throws Exception {
        // 旧框架的错误也是 HTTP 200 + success=false，前端靠 success 判断
        mockMvc.perform(MockMvcRequestBuilders.get("/api/groovy-script/getScript").param("key", "none"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errCode").value("script.null"));

        mockMvc.perform(MockMvcRequestBuilders.post("/api/groovy-script/save")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"none\",\"script\":\"def execute() { 1 }\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errCode").value("script.null"));
    }

    @Test
    public void shouldAcceptLegacyScriptFieldOnNewEndpoints() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.post("/api/script")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"order\",\"key\":\"k9\",\"script\":\"def execute() { 9 }\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("k9"));

        Assertions.assertEquals("def execute() { 9 }", this.repository.rows.get("k9"));
    }

    /**
     * 新旧接口必须共用同一套响应信封：字段名一致、错误码一致、状态码都是 200
     */
    @Test
    public void shouldUseSameEnvelopeOnNewAndLegacyApis() throws Exception {
        // 旧接口失败
        mockMvc.perform(MockMvcRequestBuilders.get("/api/groovy-script/getScript").param("key", "none"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errCode").value(ScriptErrorCodes.SCRIPT_NULL))
                .andExpect(jsonPath("$.errMessage").isNotEmpty());

        // 新接口同一个语义，同样的字段名与错误码
        mockMvc.perform(MockMvcRequestBuilders.get("/api/script/none"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errCode").value(ScriptErrorCodes.SCRIPT_NULL))
                .andExpect(jsonPath("$.errMessage").isNotEmpty());
    }

    /**
     * 内存仓储：接口层不需要真库
     */
    static class InMemoryScriptRepository implements com.codingapi.script.repository.ScriptKeyRefRepository {

        private final Map<String, String> rows = new LinkedHashMap<>();

        /**
         * 草稿 key 集合（内存实现不模拟时间，只模拟状态）
         */
        private final java.util.Set<String> drafts = new java.util.LinkedHashSet<>();

        private final Map<String, String> metaTypes = new LinkedHashMap<>();

        @Override
        public void save(String metaType, com.codingapi.script.domain.ScriptKeyRef ref) {
            this.rows.put(ref.key(), ref.content());
            if (metaType != null) {
                this.metaTypes.put(ref.key(), metaType);
            }
            this.drafts.remove(ref.key());
        }

        @Override
        public void saveDraft(String metaType, com.codingapi.script.domain.ScriptKeyRef ref) {
            boolean existed = this.rows.containsKey(ref.key());
            this.rows.put(ref.key(), ref.content());
            if (metaType != null) {
                this.metaTypes.put(ref.key(), metaType);
            }
            // 已存在的正式脚本不会因为再次保存而退化为草稿
            if (!existed) {
                this.drafts.add(ref.key());
            }
        }

        @Override
        public boolean updateContent(String metaType, com.codingapi.script.domain.ScriptKeyRef ref) {
            if (!this.rows.containsKey(ref.key())) {
                return false;
            }
            this.rows.put(ref.key(), ref.content());
            if (metaType != null) {
                this.metaTypes.put(ref.key(), metaType);
            }
            return true;
        }

        @Override
        public String getMetaType(String key) {
            return this.metaTypes.get(key);
        }

        @Override
        public boolean markReady(String key) {
            return this.drafts.remove(key);
        }

        @Override
        public int deleteDraftsBefore(long time) {
            int deleted = 0;
            for (String key : new java.util.ArrayList<>(this.drafts)) {
                this.drafts.remove(key);
                this.rows.remove(key);
                deleted++;
            }
            return deleted;
        }

        @Override
        public com.codingapi.script.domain.ScriptKeyRef getByKey(String key) {
            String content = this.rows.get(key);
            return content == null ? null : com.codingapi.script.domain.ScriptKeyRef.of(key, content);
        }

        @Override
        public void delete(String key) {
            this.rows.remove(key);
        }
    }
}
