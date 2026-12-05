package com.codingapi.script.controller;

import com.codingapi.script.context.GroovyMetadataContext;
import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.controller.pojo.ScriptMetadataVO;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.schema.GroovyMetadata;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * 脚本元数据接口：脚本列表、类型选择、编辑器类型结构
 * <p>
 * 与旧框架的差别：{@code type} 是路径参数而不是从某个 {@code GroovyScript} 里取 key，
 * 所以「一个脚本都还没建」时也能拿到完整的类型约束。
 */
@RestController
@RequestMapping("/api/script/metadata")
@AllArgsConstructor
public class ScriptMetadataController {

    /**
     * 全部脚本类型
     *
     * @return 元数据列表
     */
    @GetMapping
    public List<ScriptMetadataVO> list() {
        return ScriptMetadataContext.getInstance().list().stream()
                .map(ScriptMetadataVO::of)
                .toList();
    }

    /**
     * 按类型获取元数据
     *
     * @param type 元数据类型
     * @return 元数据
     */
    @GetMapping("/{type}")
    public ScriptMetadataVO get(@PathVariable String type) {
        ScriptMetadata metadata = ScriptMetadataContext.getInstance().getByType(type);
        if (metadata == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "脚本元数据不存在: " + type);
        }
        return ScriptMetadataVO.of(metadata);
    }

    /**
     * 按类型获取编辑器 schema（绑定对象字段、可调函数、参数说明）
     *
     * @param type 元数据类型
     * @return 编辑器 schema
     */
    @GetMapping("/{type}/schema")
    public GroovyMetadata schema(@PathVariable String type) {
        GroovyMetadata metadata = GroovyMetadataContext.getInstance().getByType(type);
        if (metadata == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "脚本类型结构不存在: " + type);
        }
        return metadata;
    }
}
