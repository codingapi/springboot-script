package com.codingapi.script.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * 脚本元数据表：按 type 存类型约束（主函数、返回类型、绑定数据、请求参数）。
 * <p>
 * 与脚本正文（{@code t_script_key}）分离，这是本设计的核心：
 * 旧框架把两者塞进同一个 {@code GroovyScript} 对象，导致「没脚本就没有元数据」。
 */
@Setter
@Getter
@Entity
@Table(name = "t_script_metadata")
public class ScriptMetadataEntity {
    /**
     * 类型
     */
    @Id
    @Column(length = 128)
    private String type;
    /**
     * 脚本描述信息
     */
    @Column(length = 512)
    private String description;
    /**
     * 脚本函数名称
     */
    @Column(length = 128)
    private String method;
    /**
     * 返回数据类型
     */
    @Column(length = 255)
    private String returnType;
    /**
     * 绑定数据类型
     */
    @Column(length = 1024)
    private String binds;
    /**
     * 请求参数对象
     */
    @Column(length = 1024)
    private String requests;
    /**
     * 标记参数
     */
    @Column(length = 128)
    private String tag;
    /**
     * 备注信息
     */
    @Column(length = 512)
    private String remark;
}
