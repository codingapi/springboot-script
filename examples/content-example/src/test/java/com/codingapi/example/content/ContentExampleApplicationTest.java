package com.codingapi.example.content;

import com.codingapi.example.content.api.OrderDemoController.CreateOrderRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CONTENT 模式的关键语义都在这里钉住：正文随对象、列里是 key、改正文复用同一个 key、
 * 清空即解绑、删对象级联删脚本。
 * <p>
 * 这里直接查 {@code t_order.script} 那一列，是因为 CONTENT 模式下<b>业务侧本来就拿不到 key</b>
 * —— 想验证「key 没变」，只能看库。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ContentExampleApplicationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("启动即有演示数据，业务列表直接带正文（没有 key 字段），可按正文执行")
    void demoDataCarriesContent() throws Exception {
        MvcResult listResult = mockMvc.perform(get("/demo/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].content").value(org.hamcrest.Matchers.containsString("execute")))
                .andExpect(jsonPath("$[0].scriptKey").doesNotExist())
                .andReturn();

        JsonNode orders = objectMapper.readTree(listResult.getResponse().getContentAsString());
        long id = orders.get(0).get("id").asLong();

        mockMvc.perform(post("/demo/orders/" + id + "/run").param("operator", "lorne"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.result").value(org.hamcrest.Matchers.containsString("lorne")));
    }

    @Test
    @DisplayName("新建订单：正文落库成脚本行，那一列存的是 key，按 key 能读回正文")
    void createWritesKeyIntoColumn() throws Exception {
        long id = create("新建订单", "def execute(String operator) { return 'hi-' + operator }");

        String key = scriptColumnOf(id);
        assertThat(key).isNotBlank();

        mockMvc.perform(get("/api/script/" + key))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content").value(org.hamcrest.Matchers.containsString("hi-")));
    }

    @Test
    @DisplayName("改正文复用历史 key：列的 key 不变，脚本行数不增加")
    void changeReusesHistoryKey() throws Exception {
        long id = create("要改脚本", "def execute(String operator) { return 'v1-' + operator }");
        String keyBefore = scriptColumnOf(id);
        long scriptsBefore = scriptCount();

        // 连改两次，每次都应该是「覆盖同一个 key 指向的那一行」
        change(id, "def execute(String operator) { return 'v2-' + operator }");
        assertThat(scriptColumnOf(id)).isEqualTo(keyBefore);

        change(id, "def execute(String operator) { return 'v3-' + operator }");
        assertThat(scriptColumnOf(id)).isEqualTo(keyBefore);
        assertThat(scriptCount()).isEqualTo(scriptsBefore);

        mockMvc.perform(post("/demo/orders/" + id + "/run").param("operator", "x"))
                .andExpect(jsonPath("$.result").value("v3-x"));
    }

    @Test
    @DisplayName("清空正文即解绑：把那一列置空，同时删掉脚本行")
    void blankContentUnbinds() throws Exception {
        long id = create("要清空脚本", "def execute(String operator) { return 'bye' }");
        String key = scriptColumnOf(id);
        assertThat(key).isNotBlank();
        long scriptsBefore = scriptCount();

        change(id, "");

        assertThat(scriptColumnOf(id)).isNull();
        assertThat(scriptCount()).isEqualTo(scriptsBefore - 1);
        mockMvc.perform(get("/api/script/" + key)).andExpect(jsonPath("$.success").value(false));
    }

    @Test
    @DisplayName("删除业务对象：级联删除脚本行")
    void deleteCascadesScript() throws Exception {
        long id = create("待删除", "def execute(String operator) { return 'del' }");
        String key = scriptColumnOf(id);
        long scriptsBefore = scriptCount();

        mockMvc.perform(delete("/demo/orders/" + id)).andExpect(status().isOk());

        assertThat(scriptCount()).isEqualTo(scriptsBefore - 1);
        mockMvc.perform(get("/api/script/" + key)).andExpect(jsonPath("$.success").value(false));
    }

    private long create(String name, String script) throws Exception {
        MvcResult result = mockMvc.perform(post("/demo/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateOrderRequest(name, 1, script))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private void change(long id, String script) throws Exception {
        mockMvc.perform(put("/demo/orders/" + id + "/script")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"script\":\"" + script + "\"}"))
                .andExpect(status().isOk());
    }

    /**
     * 那一列里现在是什么：新数据是 key，清空后是 null
     */
    private String scriptColumnOf(long id) {
        List<String> rows = jdbcTemplate.queryForList(
                "select script from t_order where id = ?", String.class, id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /**
     * 脚本表里 type 为 order 的行数：验证「复用历史 key」时它不应该增长
     */
    private long scriptCount() {
        Long count = jdbcTemplate.queryForObject(
                "select count(*) from t_script_key where meta_type = 'order'", Long.class);
        return count == null ? 0 : count;
    }
}
