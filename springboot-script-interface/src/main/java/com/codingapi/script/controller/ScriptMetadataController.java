package com.codingapi.script.controller;

import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.controller.pojo.ScriptMetadataVO;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.schema.GroovyMetadata;
import com.codingapi.springboot.framework.dto.response.MultiResponse;
import com.codingapi.springboot.framework.dto.response.Response;
import com.codingapi.springboot.framework.dto.response.SingleResponse;
import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 脚本元数据接口：脚本列表、类型选择、编辑器类型结构
 * <p>
 * 与旧框架的差别：{@code type} 是路径参数而不是从某个 {@code GroovyScript} 里取 key，
 * 所以「一个脚本都还没建」时也能拿到完整的类型约束。
 * <p>
 * 响应体沿用 {@code com.codingapi.springboot.framework.dto.response}：
 * 列表用 {@link MultiResponse}（{@code data.total} + {@code data.list}），
 * 单个用 {@link SingleResponse}，失败是 HTTP 200 + {@code success=false}。
 */
@RestController
@RequestMapping("/api/script/metadata")
@AllArgsConstructor
public class ScriptMetadataController {

    /**
     * 全部脚本类型
     *
     * @return {@code data.list} 为元数据列表，{@code data.total} 为总数
     */
    @GetMapping
    public Response list() {
        List<ScriptMetadataVO> list = ScriptMetadataContext.getInstance().list().stream()
                .map(ScriptMetadataVO::of)
                .toList();
        return MultiResponse.of(list);
    }

    /**
     * 按类型获取元数据
     *
     * @param type 元数据类型
     * @return {@code data} 为元数据
     */
    @GetMapping("/{type}")
    public Response get(@PathVariable String type) {
        ScriptMetadata metadata = ScriptMetadataContext.getInstance().getByType(type);
        if (metadata == null) {
            return Response.buildFailure(ScriptErrorCodes.METADATA_NULL, "脚本元数据不存在:" + type);
        }
        return SingleResponse.of(ScriptMetadataVO.of(metadata));
    }

    /**
     * 按类型获取编辑器 schema（绑定对象字段、可调函数、参数说明）
     * <p>
     * schema 按需现算：元数据里只有 {@code Class} 引用，这里反射展开一次、序列化完即可回收。
     *
     * @param type 元数据类型
     * @return {@code data} 为编辑器 schema
     */
    @GetMapping("/{type}/schema")
    public Response schema(@PathVariable String type) {
        GroovyMetadata metadata = ScriptMetadataContext.getInstance().schema(type);
        if (metadata == null) {
            return Response.buildFailure(ScriptErrorCodes.METADATA_NULL, "脚本类型结构不存在:" + type);
        }
        return SingleResponse.of(metadata);
    }
}
