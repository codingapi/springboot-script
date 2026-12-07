package com.codingapi.example.legacy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 示例的验收标准只有一条：**照抄这个工程的写法，东西能跑起来**。
 * <p>
 * 所以这里验的是「使用者视角的链路」，不是框架内部实现：
 * 建对象 → 落库 → 按 key 执行 → 旧接口能读能改。
 */
@SpringBootTest
@AutoConfigureMockMvc
class LegacyExampleApplicationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("启动即有演示数据，且脚本可按 key 执行")
    void demoDataIsRunnable() throws Exception {
        MvcResult listResult = mockMvc.perform(get("/demo/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].scriptKey").isNotEmpty())
                .andReturn();

        JsonNode orders = objectMapper.readTree(listResult.getResponse().getContentAsString());
        assertThat(orders.size()).isGreaterThanOrEqualTo(2);

        long id = orders.get(0).get("id").asLong();
        mockMvc.perform(post("/demo/orders/" + id + "/run").param("operator", "lorne"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.result").value(org.hamcrest.Matchers.containsString("lorne")));
    }

    @Test
    @DisplayName("新建订单：脚本先入草稿，业务对象落库时被晋升，key 不变")
    void draftIsPromotedOnSave() throws Exception {
        String body = """
                {"name":"示例订单","quantity":3,"script":"def execute(String operator) { return 'ok-' + operator }"}
                """;
        MvcResult created = mockMvc.perform(post("/demo/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scriptKey").isNotEmpty())
                .andReturn();

        JsonNode order = objectMapper.readTree(created.getResponse().getContentAsString());
        String key = order.get("scriptKey").asText();
        long id = order.get("id").asLong();

        // 已经晋升为正式脚本：新接口按 key 能读到正文
        mockMvc.perform(get("/api/script/" + key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content").value(org.hamcrest.Matchers.containsString("ok-")));

        mockMvc.perform(post("/demo/orders/" + id + "/run").param("operator", "bob"))
                .andExpect(jsonPath("$.result").value("ok-bob"));
    }

    @Test
    @DisplayName("旧接口能读能改同一批脚本：getScript / getMetadata / save")
    void legacyApiWorksOnSameData() throws Exception {
        MvcResult listResult = mockMvc.perform(get("/demo/orders")).andReturn();
        JsonNode orders = objectMapper.readTree(listResult.getResponse().getContentAsString());
        String key = orders.get(0).get("scriptKey").asText();

        mockMvc.perform(get("/api/groovy-script/getScript").param("key", key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.containsString("execute")));

        mockMvc.perform(get("/api/groovy-script/getMetadata").param("key", key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.mainMethod").value("execute"));

        mockMvc.perform(post("/api/groovy-script/save")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"key\":\"" + key + "\",\"script\":\"def execute(String operator) { return 'legacy-' + operator }\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        // 改完立刻能读到新正文（缓存已失效）
        mockMvc.perform(get("/api/groovy-script/getScript").param("key", key))
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.containsString("legacy-")));
    }
}
