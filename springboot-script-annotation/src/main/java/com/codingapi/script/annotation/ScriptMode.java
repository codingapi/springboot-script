package com.codingapi.script.annotation;

/**
 * 脚本字段的存储模式。
 * <p>
 * 两种模式共用同一张脚本表、同一套列结构，区别只在「业务字段里放的是什么」：
 * <ul>
 *     <li>{@link #KEY}：字段值就是脚本 key，与旧框架 {@code @GroovyScript String} 语义完全一致，
 *     存量代码与存量数据零改动；</li>
 *     <li>{@link #CONTENT}：字段值是真实脚本正文，只在落库那一刻转换成 key，
 *     业务侧永远不需要接触 key。</li>
 * </ul>
 * 模式是<b>逐字段</b>声明的，不做全局切换，同一个聚合里可以混用，
 * 因此存量字段可以按模块、按表逐步迁移到 CONTENT。
 * <p>
 * 关键性质：数据库列里始终是 key，与模式无关。所以字段类型从 {@code String} 换成
 * {@code ScriptKeyRef}（或反向）不需要改表、不需要洗数据，只改字段声明即可。
 */
public enum ScriptMode {

    /**
     * 自动推断：{@code ScriptKeyRef} → {@link #CONTENT}，{@code String} → {@link #KEY}。
     * <p>
     * 默认值。显式声明只在「想提前失败」或「字段类型无法表达意图」时才需要。
     */
    AUTO,

    /**
     * key 模式：字段值是脚本 key。
     * <p>
     * 只支持 {@code String} 字段。框架把它当作<b>引用</b>处理：
     * 不回填 key、不写脚本正文、删除业务对象时也不级联删除脚本
     * （脚本可能被多个业务对象共享，生命周期由业务自己掌握）。
     */
    KEY,

    /**
     * 正文模式：字段值是脚本正文。
     * <p>
     * 只支持 {@code ScriptKeyRef} 字段（值对象同时携带 key，见
     * {@code com.codingapi.script.domain.ScriptKeyRef}）。框架在保存前写入脚本行并回填 key，
     * 删除业务对象时级联删除脚本（脚本从属于聚合）。
     */
    CONTENT;

    /**
     * 值对象全名。
     * <p>
     * 用类名而不是 {@code ScriptKeyRef.class} 做判断，是因为注解模块必须保持零依赖
     * （framework 依赖 annotation，反向引用会形成环）。
     */
    private static final String CONTENT_TYPE = "com.codingapi.script.domain.ScriptKeyRef";

    /**
     * 按字段类型推断模式
     *
     * @param fieldType 字段声明类型
     * @return 推断出的模式，类型不受支持时返回 {@code null}
     */
    public static ScriptMode infer(Class<?> fieldType) {
        if (fieldType == null) {
            return null;
        }
        if (fieldType.getName().equals(CONTENT_TYPE)) {
            return CONTENT;
        }
        if (fieldType == String.class) {
            return KEY;
        }
        return null;
    }

    /**
     * 解析字段的最终模式，并把「声明与类型冲突」挡在执行之前
     *
     * @param declared  注解上声明的模式，可为 {@link #AUTO}
     * @param fieldType 字段声明类型
     * @param describe  字段描述（类型#字段名），仅用于异常信息
     * @return 最终模式
     */
    public static ScriptMode resolve(ScriptMode declared, Class<?> fieldType, String describe) {
        ScriptMode mode = declared == null ? AUTO : declared;
        ScriptMode inferred = infer(fieldType);
        if (mode == AUTO) {
            if (inferred == null) {
                throw new IllegalStateException("@GroovyScript 字段类型不支持: " + describe
                        + " (" + (fieldType == null ? "null" : fieldType.getName()) + "), "
                        + "只支持 String (KEY 模式) 与 ScriptKeyRef (CONTENT 模式)");
            }
            return inferred;
        }
        if (mode == KEY) {
            if (fieldType != String.class) {
                throw new IllegalStateException("@GroovyScript(mode = KEY) 字段类型必须是 String: " + describe
                        + " (" + (fieldType == null ? "null" : fieldType.getName()) + ")");
            }
            return KEY;
        }
        if (mode == CONTENT && inferred != CONTENT) {
            throw new IllegalStateException("@GroovyScript(mode = CONTENT) 字段类型必须是 ScriptKeyRef: " + describe
                    + " (" + fieldType.getName() + ")。CONTENT 模式需要值对象携带 key, "
                    + "String 字段请使用 KEY 模式或把字段类型改为 ScriptKeyRef");
        }
        return mode;
    }
}
