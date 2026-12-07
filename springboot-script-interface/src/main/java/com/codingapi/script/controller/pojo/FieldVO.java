package com.codingapi.script.controller.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 脚本绑定数据/请求参数的视图
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FieldVO {

    /**
     * 名称（脚本里访问的变量名）
     */
    private String name;

    /**
     * 类型简称
     */
    private String dataType;
}
