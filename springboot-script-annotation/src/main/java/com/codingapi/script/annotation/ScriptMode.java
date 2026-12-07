package com.codingapi.script.annotation;

/**
 * 脚本字段的存储模式。
 * <p>
 * 三种模式共用同一张脚本表、同一套列结构（业务表里那一列始终是脚本 key），
 * 区别只在「业务字段里放的是什么」：
 * <ul>
 *     <li>{@link #KEY}：字段值是脚本 key，与旧框架 {@code @GroovyScript String} 语义完全一致，
 *     存量代码与存量数据零改动。这列是<b>引用</b>：框架不回填、不写正文、删除业务对象时也不删脚本；</li>
 *     <li>{@link #CONTENT}：字段值是真实脚本正文，业务侧永远不需要接触 key。
 *     字段类型仍是 {@code String}，所以这列必须由框架回写 key ——
 *     保存时先按这一行的旧值（历史 key）覆盖，没有历史 key 才新建；</li>
 *     <li>{@link #REF}：字段是值对象 {@code ScriptKeyRef}，同时携带正文与 key。
 *     key 跟着正文一起回读，保存时直接搬运，不需要任何历史查询。</li>
 * </ul>
 * 模式是<b>逐字段</b>声明的，不做全局切换，同一个聚合里可以混用，
 * 因此存量字段可以按模块、按表逐步迁移到 CONTENT / REF。
 * <p>
 * 关键性质：数据库列里始终是 key，与模式无关。所以字段类型从 {@code String} 换成
 * {@code ScriptKeyRef}（或反向）不需要改表、不需要洗数据，只改字段声明即可。
 * <p>
 * <b>没有「自动」这个模式。</b>注解不写 {@code mode} 时取默认值 {@link #KEY}；
 * {@code ScriptKeyRef} 类型的字段即使完全不写注解，也按 {@link #REF} 处理
 * （类型本身已经表达了意图，见 {@link #infer(Class)}）。
 * {@code String} 上 {@code KEY} 与 {@code CONTENT} 类型完全一样、无法靠类型区分，
 * 所以 {@code CONTENT} <b>必须显式声明</b> —— 这也正是取消自动推断模式的原因：
 * 让「想写正文却漏了 mode」在启动期当场失败，而不是静默落成一个 key 引用。
 */
public enum ScriptMode {

    /**
     * key 模式：字段值是脚本 key。
     * <p>
     * 只支持 {@code String} 字段，也是注解不写 {@code mode} 时的默认值。
     * 框架把它当作<b>引用</b>处理：不回填 key、不写脚本正文、删除业务对象时也不级联删除脚本
     * （脚本可能被多个业务对象共享，生命周期由业务自己掌握）。
     */
    KEY,

    /**
     * 正文模式：字段值是脚本正文，但字段类型仍是 {@code String}。
     * <p>
     * 只支持 {@code String} 字段。字段里没有 key，所以框架在落库时把 key 写回那一列：
     * <ul>
     *     <li>插入：没有历史 key，生成新 key 并写脚本行，列里存这个 key；</li>
     *     <li>更新：先用这一行的旧 key 覆盖脚本正文，<b>key 不变</b>；旧 key 失效时按原 key 重建脚本行；</li>
     *     <li>删除业务对象时级联删除脚本（脚本从属于聚合）。</li>
     * </ul>
     * 代价是不能像 {@link #REF} 那样「零查询」完成更新：历史 key 来自同一行的旧列值，
     * 依赖 JPA 拦截器才能拿到；{@code ScriptRepositorySupport}（非 JPA 路径）不支持本模式。
     */
    CONTENT,

    /**
     * 引用模式（值对象）：字段是 {@code ScriptKeyRef}，同时携带正文与 key。
     * <p>
     * 只支持 {@code ScriptKeyRef} 字段（值对象见 {@code com.codingapi.script.domain.ScriptKeyRef}）。
     * key 跟着正文一起回读、一起写回，与 {@link #CONTENT} 的落库结果完全一致，
     * 但不需要历史查询，也不依赖拦截器时机 —— 需要完全掌控写入时机时优先用这个模式。
     * 删除业务对象时级联删除脚本。
     * <p>
     * 本模式可由字段类型推断出来：字段是 {@code ScriptKeyRef} 时注解可以省略；
     * 但要额外声明 {@link GroovyScript#type()} 又不想写 {@code mode} 是不行的
     * （默认值是 {@link #KEY}），这种情况必须显式写 {@code mode = ScriptMode.REF}。
     */
    REF;

    /**
     * 值对象全名。
     * <p>
     * 用类名而不是 {@code ScriptKeyRef.class} 做判断，是因为注解模块必须保持零依赖
     * （framework 依赖 annotation，反向引用会形成环）。
     */
    private static final String REF_TYPE = "com.codingapi.script.domain.ScriptKeyRef";

    /**
     * 按字段类型推断模式，仅用于「没有声明 mode」的场景。
     * <p>
     * 只有 {@code ScriptKeyRef} 能推断出结果（{@link #REF}）；
     * {@code String} 无法区分 {@link #KEY} 与 {@link #CONTENT}，一律返回 {@link #KEY}
     * 只是为了让「不写注解的 String 字段」仍按旧语义处理，不会推断出 {@link #CONTENT} ——
     * 想用正文模式必须显式声明。
     *
     * @param fieldType 字段声明类型
     * @return 推断出的模式，类型不受支持时返回 {@code null}
     */
    public static ScriptMode infer(Class<?> fieldType) {
        if (fieldType == null) {
            return null;
        }
        if (fieldType.getName().equals(REF_TYPE)) {
            return REF;
        }
        if (fieldType == String.class) {
            return KEY;
        }
        return null;
    }

    /**
     * 解析字段的最终模式，并把「声明与类型冲突」挡在执行之前
     *
     * @param declared  注解上声明的模式；字段没有注解时传 {@code null}，按类型推断
     * @param fieldType 字段声明类型
     * @param describe  字段描述（类型#字段名），仅用于异常信息
     * @return 最终模式
     */
    public static ScriptMode resolve(ScriptMode declared, Class<?> fieldType, String describe) {
        String typeName = fieldType == null ? "null" : fieldType.getName();
        if (declared == null) {
            ScriptMode inferred = infer(fieldType);
            if (inferred == null) {
                throw new IllegalStateException("@GroovyScript 字段类型不支持: " + describe
                        + " (" + typeName + "), "
                        + "只支持 String (KEY / CONTENT 模式) 与 ScriptKeyRef (REF 模式)");
            }
            return inferred;
        }
        if (declared == KEY || declared == CONTENT) {
            if (fieldType == String.class) {
                return declared;
            }
            if (fieldType != null && fieldType.getName().equals(REF_TYPE)) {
                // 最常见的写法错误：值对象字段上只写了 type，忘了 mode
                throw new IllegalStateException("@GroovyScript(mode = " + declared + ") 字段类型必须是 String: " + describe
                        + " (" + typeName + ")。ScriptKeyRef 字段请写成 mode = ScriptMode.REF（或删掉注解，靠类型推断）");
            }
            throw new IllegalStateException("@GroovyScript 字段类型不支持: " + describe + " (" + typeName + "), "
                    + "mode = " + declared + " 只支持 String；注解整体只支持 String (KEY / CONTENT) 与 ScriptKeyRef (REF)");
        }
        if (fieldType == null || !fieldType.getName().equals(REF_TYPE)) {
            throw new IllegalStateException("@GroovyScript(mode = REF) 字段类型必须是 ScriptKeyRef: " + describe
                    + " (" + typeName + ")");
        }
        return REF;
    }

    /**
     * 字段值是否为脚本 key（KEY 模式的列值就是 key，CONTENT / REF 模式下 key 由框架维护）
     *
     * @return 是否为 key 模式
     */
    public boolean isKey() {
        return this == KEY;
    }

    /**
     * 字段值是否为脚本正文（正文由框架在落库时换成 key）
     *
     * @return 是否为正文语义
     */
    public boolean isContentLike() {
        return this == CONTENT || this == REF;
    }
}
