package com.codingapi.script.controller.pojo;

import com.codingapi.script.domain.ScriptMetadata;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 脚本元数据视图（供脚本列表、类型选择使用）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScriptMetadataVO {

    /**
     * 类型
     */
    private String type;

    /**
     * 描述
     */
    private String description;

    /**
     * 主函数名称
     */
    private String method;

    /**
     * 返回类型
     */
    private String returnType;

    /**
     * 绑定数据
     */
    private List<FieldVO> binds;

    /**
     * 请求参数
     */
    private List<FieldVO> requests;

    /**
     * 标记
     */
    private String tag;

    /**
     * 备注
     */
    private String remark;

    public static ScriptMetadataVO of(ScriptMetadata metadata) {
        if (metadata == null) {
            return null;
        }
        ScriptMetadataVO vo = new ScriptMetadataVO();
        vo.setType(metadata.getType());
        vo.setDescription(metadata.getDescription());
        vo.setMethod(metadata.getMethod());
        vo.setReturnType(metadata.getReturnType() == null ? null : metadata.getReturnType().getSimpleName());
        vo.setBinds(fields(metadata.getBinds()));
        vo.setRequests(fields(metadata.getRequests()));
        vo.setTag(metadata.getTag());
        vo.setRemark(metadata.getRemark());
        return vo;
    }

    private static List<FieldVO> fields(Map<String, Class<?>> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return values.entrySet().stream()
                .map(entry -> new FieldVO(entry.getKey(),
                        entry.getValue() == null ? null : entry.getValue().getSimpleName()))
                .toList();
    }
}
