package com.codingapi.example.modern;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CONTENT 模式的三个关键语义，都在这里钉住：
 * 列表自带正文、改正文不换 key、删对象级联删脚本。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ModernExampleApplicationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("启动即有演示数据，业务列表直接带正文，可按字段执行")
    void demoDataCarriesContent() throws Exception {
        MvcResult listResult = mockMvc.perform(get("/demo/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].scriptKey").isNotEmpty())
                .andExpect(jsonPath("$[0].content").value(org.hamcrest.Matchers.containsString("execute")))
                .andReturn();

        JsonNode orders = objectMapper.readTree(listResult.getResponse().getContentAsString());
        long id = orders.get(0).get("id").asLong();

        mockMvc.perform(post("/demo/orders/" + id + "/run").param("operator", "lorne"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.result").value(org.hamcrest.Matchers.containsString("lorne")));
    }

    @Test
    @DisplayName("新建订单：正文挂对象上，落库后 key 回填，新接口按 key 可读")
    void createBackfillsKey() throws Exception {
        MvcResult created = mockMvc.perform(post("/demo/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"新建订单","quantity":1,"script":"def execute(String operator) { return 'hi-' + operator }"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scriptKey").isNotEmpty())
                .andReturn();

        JsonNode order = objectMapper.readTree(created.getResponse().getContentAsString());
        String key = order.get("scriptKey").asText();

        mockMvc.perform(get("/api/script/" + key))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content").value(org.hamcrest.Matchers.containsString("hi-")));
    }

    @Test
    @DisplayName("改正文不换 key：change 返回新值对象，列里 key 不变")
    void changeKeepsKey() throws Exception {
        MvcResult listResult = mockMvc.perform(get("/demo/orders")).andReturn();
        JsonNode orders = objectMapper.readTree(listResult.getResponse().getContentAsString());
        long id = orders.get(0).get("id").asLong();
        String keyBefore = orders.get(0).get("scriptKey").asText();

        MvcResult changed = mockMvc.perform(put("/demo/orders/" + id + "/script")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"script\":\"def execute(String operator) { return 'v2-' + operator }\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value(org.hamcrest.Matchers.containsString("v2-")))
                .andReturn();

        String keyAfter = objectMapper.readTree(changed.getResponse().getContentAsString())
                .get("scriptKey").asText();
        assertThat(keyAfter).isEqualTo(keyBefore);

        mockMvc.perform(post("/demo/orders/" + id + "/run").param("operator", "x"))
                .andExpect(jsonPath("$.result").value("v2-x"));
    }

    @Test
    @DisplayName("删除业务对象：CONTENT 模式级联删除脚本行")
    void deleteCascadesScript() throws Exception {
        MvcResult created = mockMvc.perform(post("/demo/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"待删除","quantity":1,"script":"def execute(String operator) { return 'del' }"}
                                """))
                .andReturn();
        JsonNode order = objectMapper.readTree(created.getResponse().getContentAsString());
        long id = order.get("id").asLong();
        String key = order.get("scriptKey").asText();

        mockMvc.perform(delete("/demo/orders/" + id)).andExpect(status().isOk());

        mockMvc.perform(get("/api/script/" + key))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errCode").value("script.null"));
    }
}
