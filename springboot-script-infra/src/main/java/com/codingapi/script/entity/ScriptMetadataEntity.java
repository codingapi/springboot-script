package com.codingapi.script.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
@Entity
@Table(name = "t_script_metadata")
public class ScriptMetadataEntity {
    /**
     * 类型
     */
    @Id
    private String type;
    /**
     * 脚本描述信息
     */
    private String description;
    /**
     * 脚本函数名称
     */
    private String method;
    /**
     * 返回数据类型
     */
    private String returnType;
    /**
     * 绑定数据类型
     */
    private String binds;
    /**
     * 请求参数对象
     */
    private String requests;
    /**
     * 标记参数
     */
    private String tag;
    /**
     * 备注信息
     */
    private String remark;
}
