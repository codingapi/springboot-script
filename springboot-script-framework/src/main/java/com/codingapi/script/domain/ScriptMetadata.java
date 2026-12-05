package com.codingapi.script.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

import java.util.Map;

@Setter
@Getter
@AllArgsConstructor
public class ScriptMetadata {
    /**
     * 类型
     */
    private final String type;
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
    private Class<?> returnType;
    /**
     * 绑定数据类型
     */
    private Map<String, Class<?>> binds;
    /**
     * 请求参数对象
     */
    private Map<String, Class<?>> requests;
    /**
     * 标记参数
     */
    private String tag;
    /**
     * 备注信息
     */
    private String remark;

    public ScriptMetadata(String type) {
        this.type = type;
    }

    public static Builder builder(String key) {
        return new Builder(key);
    }

    public static class Builder {
        private final ScriptMetadata script;

        public Builder(String key) {
            this.script = new ScriptMetadata(key);
        }

        public Builder description(String description) {
            this.script.description = description;
            return this;
        }

        public Builder tag(String tag) {
            this.script.tag = tag;
            return this;
        }

        public Builder method(String method) {
            this.script.method = method;
            return this;
        }

        public Builder remark(String remark) {
            this.script.remark = remark;
            return this;
        }

        public Builder returnType(Class<?> returnType) {
            this.script.returnType = returnType;
            return this;
        }

        public Builder binds(Map<String, Class<?>> binds) {
            this.script.binds = binds;
            return this;
        }

        public Builder requests(Map<String, Class<?>> requests) {
            this.script.requests = requests;
            return this;
        }

        public ScriptMetadata build() {
            return this.script;
        }

    }
}
