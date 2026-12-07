package com.codingapi.script.controller.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 草稿发布结果
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScriptPublishVO {

    /**
     * 脚本 key（晋升不换 key）
     */
    private String key;

    /**
     * 本次是否真的发生了「草稿 → 正式」的状态变更。
     * false 表示脚本本来就是正式状态（重复发布是幂等的）。
     */
    private boolean promoted;
}
