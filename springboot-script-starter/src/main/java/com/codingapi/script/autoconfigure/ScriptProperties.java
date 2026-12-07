package com.codingapi.script.autoconfigure;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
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

    /**
     * 草稿相关配置
     */
    private Draft draft = new Draft();

    /**
     * 草稿配置。
     * <p>
     * 草稿用于「新建业务对象时脚本需要暂存，但业务对象最终可能不保存」的场景：
     * 脚本先以 {@code DRAFT} 状态落库并拿到<b>最终</b> key，业务对象一旦引用就晋升为正式脚本，
     * 始终没人引用的草稿按存活时长自动清理。
     */
    @Setter
    @Getter
    public static class Draft {

        /**
         * 草稿存活时长：超过该时长仍未被业务对象引用的草稿会被删除。
         * <p>
         * 默认 24 小时；{@code 0} 或负数表示不清理（需要自己兜底，
         * 否则放弃创建的业务对象会在库里留下无主脚本）。
         */
        private Duration ttl = Duration.ofHours(24);

        /**
         * 清理任务执行间隔，默认 10 分钟
         */
        private Duration cleanInterval = Duration.ofMinutes(10);

        /**
         * 是否启用自动清理，默认开启。关闭后仍可手工调用
         * {@code ScriptKeyRefContext#deleteExpiredDrafts} 或 {@code ScriptDraftCleaner#clean}
         */
        private boolean cleanEnabled = true;
    }

}
