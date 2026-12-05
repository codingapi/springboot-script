package com.codingapi.script.autoconfigure;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 脚本框架配置
 */
@Setter
@Getter
@ConfigurationProperties(prefix = "codingapi.script")
public class ScriptProperties {

    /**
     * 元数据严格校验：{@code @GroovyScript(type)} 引用了未注册的 type 时启动失败。
     * 默认关闭（仅告警），便于存量字段分步补齐声明。
     */
    private boolean metadataStrict = false;

    /**
     * 额外的元数据声明类扫描包。
     * <p>
     * 默认只扫描 Spring 容器里标注了 {@code @ScriptType} 的 Bean；
     * 若声明类不是 Bean（纯 POJO 或位于第三方 jar），把包名配到这里即可。
     */
    private List<String> metadataScanPackages = new ArrayList<>();

    /**
     * 脚本正文 LRU 缓存条目上限，<=0 使用默认值 1000
     */
    private int cacheSize = 1000;

    /**
     * KEY 模式严格校验：{@code @GroovyScript} 的 {@code String} 字段引用了库里不存在的 key 时，
     * 保存业务对象直接失败。
     * <p>
     * 默认关闭 —— KEY 模式是「引用」，存量场景里业务行可能先落库、脚本后补；
     * 关闭时只把字段值当 key 原样存下（与旧框架行为一致）。
     */
    private boolean keyStrict = false;

}
