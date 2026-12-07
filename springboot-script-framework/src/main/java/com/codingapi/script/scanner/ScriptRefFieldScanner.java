package com.codingapi.script.scanner;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.domain.ScriptKeyRef;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 脚本字段扫描器（支持 CONTENT / KEY 双模）。
 * <p>
 * 识别规则：
 * <ol>
 *     <li>字段类型是 {@link ScriptKeyRef} → CONTENT 模式，注解可选（类型已表达意图）；</li>
 *     <li>字段类型是 {@code String} 且带 {@code @GroovyScript} → KEY 模式，
 *     与旧框架 {@code @GroovyScript String} 语义一致；字符串字段不加注解不会被误判为脚本；</li>
 *     <li>注解打在其它类型上、或 {@code mode} 与字段类型冲突（{@code KEY} 配值对象、
 *     {@code CONTENT} 配 String）→ 立即 fail-fast，不留「注解了却收不到值」的静默失效；</li>
 *     <li>支持父类型声明、子对象、集合元素、Map value 里的脚本字段；</li>
 *     <li>对象图遍历按 <b>对象身份</b> 去重并限制深度，双向关联、自引用、环形聚合都不会无限递归；</li>
 *     <li>不进入 JPA 延迟代理与持久化集合（它们各自有独立的实体回调），避免扫描动作触发懒加载。</li>
 * </ol>
 */
public final class ScriptRefFieldScanner {

    /**
     * 对象图最大遍历深度，防御病态聚合（正常聚合 3~4 层足够）
     */
    private static final int MAX_DEPTH = 8;

    /**
     * 类型 → 是否直接声明了脚本字段（浅层判断，用于监听器快速短路）
     */
    private static final Map<Class<?>, Boolean> SCRIPT_FIELD_TYPES = new ConcurrentHashMap<>();

    /**
     * 不应被遍历的类型前缀（JDK、容器、框架基础设施）
     */
    private static final String[] SKIPPED_PACKAGES = {
            "java.", "javax.", "jakarta.", "jdk.", "sun.", "com.sun.",
            "org.springframework.", "org.apache.groovy.", "groovy.",
            "org.slf4j."
    };

    /**
     * 延迟代理/持久化集合的类名特征，扫描时不进入，避免触发额外查询
     */
    private static final String[] LAZY_MARKERS = {
            "$HibernateProxy", "org.hibernate.", "org.eclipse.persistence."
    };

    private ScriptRefFieldScanner() {
    }

    /**
     * 深度扫描（含子对象、集合元素、父类字段）
     *
     * @param target 目标对象
     * @return 脚本字段列表，字段值为 null 的跳过
     */
    public static List<ScriptRefField> scan(Object target) {
        Traversal traversal = new Traversal(true);
        traversal.visit(target, 0);
        return traversal.result;
    }

    /**
     * 只扫描目标对象自身（含父类）的字段，不进入子对象
     *
     * @param target 目标对象
     * @return 脚本字段列表
     */
    public static List<ScriptRefField> scanShallow(Object target) {
        Traversal traversal = new Traversal(false);
        traversal.visit(target, 0);
        return traversal.result;
    }

    /**
     * 判断单个字段是不是脚本字段，并顺带校验模式与类型是否匹配。
     * <p>
     * 启动期校验用：不读字段值，只验证声明，把错误提前到应用启动阶段。
     *
     * @param field 字段
     * @return 模式；不是脚本字段时返回 {@code null}
     */
    public static ScriptMode resolveMode(Field field) {
        GroovyScript annotation = field.getAnnotation(GroovyScript.class);
        if (annotation == null && field.getType() != ScriptKeyRef.class) {
            return null;
        }
        ScriptMode declared = annotation == null ? ScriptMode.AUTO : annotation.mode();
        return ScriptMode.resolve(declared, field.getType(), describe(field));
    }

    /**
     * 类型（含父类型）上是否直接声明了脚本字段。
     * <p>
     * 结果按类型缓存，用于实体监听器在每次 insert/update/delete 时快速短路，
     * 避免对无关实体做反射扫描。
     *
     * @param type 目标类型
     * @return 是否存在脚本字段
     */
    public static boolean hasScriptField(Class<?> type) {
        if (type == null) {
            return false;
        }
        return SCRIPT_FIELD_TYPES.computeIfAbsent(type, clazz -> {
            boolean[] found = {false};
            ReflectionUtils.doWithFields(clazz, field -> {
                if (!found[0] && resolveMode(field) != null) {
                    found[0] = true;
                }
            });
            return found[0];
        });
    }

    private static String describe(Field field) {
        return field.getDeclaringClass().getName() + "#" + field.getName();
    }

    /**
     * 一次扫描的遍历状态：已访问节点（对象身份）、已收集引用、结果集
     */
    private static final class Traversal {

        private final boolean deep;
        private final Set<Object> visitedNodes = Collections.newSetFromMap(new IdentityHashMap<>());
        private final Set<Object> visitedRefs = Collections.newSetFromMap(new IdentityHashMap<>());
        private final List<ScriptRefField> result = new ArrayList<>();

        private Traversal(boolean deep) {
            this.deep = deep;
        }

        private void visit(Object target, int depth) {
            if (target == null || depth > MAX_DEPTH) {
                return;
            }
            if (!this.visitedNodes.add(target)) {
                // 环形引用：同一对象再次出现，直接返回
                return;
            }
            if (target instanceof Iterable<?> iterable) {
                if (this.deep) {
                    iterable.forEach(child -> visit(child, depth + 1));
                }
                return;
            }
            if (target instanceof Map<?, ?> map) {
                if (this.deep) {
                    map.values().forEach(child -> visit(child, depth + 1));
                }
                return;
            }
            if (target.getClass().isArray()) {
                if (this.deep && target instanceof Object[] array) {
                    for (Object child : array) {
                        visit(child, depth + 1);
                    }
                }
                return;
            }
            if (!isTraversable(target.getClass())) {
                return;
            }
            collectFields(target, depth);
        }

        private void collectFields(Object target, int depth) {
            ReflectionUtils.doWithFields(target.getClass(), field -> {
                if (skipField(field)) {
                    return;
                }
                ScriptMode mode = resolveMode(field);
                if (mode == null) {
                    // 普通字段：只在需要深度扫描时继续向下
                    if (this.deep) {
                        visit(readValue(field, target), depth + 1);
                    }
                    return;
                }
                Object value = readValue(field, target);
                GroovyScript annotation = field.getAnnotation(GroovyScript.class);
                String metaType = metaType(annotation);
                if (mode == ScriptMode.CONTENT) {
                    if (value != null && this.visitedRefs.add(value)) {
                        this.result.add(ScriptRefField.content(field, metaType, (ScriptKeyRef) value));
                    }
                    return;
                }
                // KEY 模式：字段值就是 key，空值视为「未配置脚本」，不参与持久化
                if (value instanceof String key && !key.isBlank()) {
                    this.result.add(ScriptRefField.key(field, metaType, key));
                }
            });
        }

        private Object readValue(Field field, Object target) {
            try {
                field.setAccessible(true);
                return field.get(target);
            } catch (ReflectiveOperationException | RuntimeException e) {
                // JDK 模块限制或代理对象访问失败，视为无值
                return null;
            }
        }

        private boolean skipField(Field field) {
            int modifiers = field.getModifiers();
            return Modifier.isStatic(modifiers) || Modifier.isTransient(modifiers) || field.isSynthetic();
        }

        /**
         * 注解上的元数据类型，未注解或留空都视为不关联元数据
         */
        private String metaType(GroovyScript annotation) {
            if (annotation == null || annotation.type().isBlank()) {
                return null;
            }
            return annotation.type();
        }

        /**
         * 是否值得继续向下遍历（过滤 JDK 类型、延迟代理与持久化集合）
         */
        private boolean isTraversable(Class<?> type) {
            if (type.isEnum() || type.isPrimitive()) {
                return false;
            }
            String name = type.getName();
            for (String marker : LAZY_MARKERS) {
                if (name.contains(marker)) {
                    return false;
                }
            }
            for (String skipped : SKIPPED_PACKAGES) {
                if (name.startsWith(skipped)) {
                    return false;
                }
            }
            return true;
        }
    }
}
