package com.codingapi.script.scanner;

import com.codingapi.script.annotation.GroovyScript;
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
 * 脚本字段扫描器。
 * <p>
 * 规则：
 * <ol>
 *     <li>字段类型是 {@link ScriptKeyRef} 即视为脚本字段，注解 {@code @GroovyScript} 可选
 *     —— 注解只用于提供 metadata 的 type，不写注解时 type 为 null；</li>
 *     <li>命中的字段类型不是 {@link ScriptKeyRef} 直接 fail-fast，避免「注解了但收不到值」的静默失效
 *     （旧实现 {@code findFieldAnnotationValue(..., String.class)} 对值对象字段会递归进去而永远收集不到）；</li>
 *     <li>支持父类型声明（{@code ReflectionUtils.doWithFields} 本身会走父类链），
 *     也支持脚本字段落在子对象、集合元素、Map value 里；</li>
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
                if (field.getType() == ScriptKeyRef.class) {
                    found[0] = true;
                }
            });
            return found[0];
        });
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
                Object value;
                try {
                    field.setAccessible(true);
                    value = field.get(target);
                } catch (RuntimeException e) {
                    // JDK 模块限制或代理对象访问失败，视为无脚本字段
                    return;
                }
                GroovyScript annotation = field.getAnnotation(GroovyScript.class);
                if (annotation != null && field.getType() != ScriptKeyRef.class) {
                    throw new IllegalStateException("@GroovyScript 字段类型必须是 ScriptKeyRef, 当前为 "
                            + field.getDeclaringClass().getName() + "#" + field.getName()
                            + " (" + field.getType().getName() + ")");
                }
                if (field.getType() == ScriptKeyRef.class) {
                    if (value != null && this.visitedRefs.add(value)) {
                        this.result.add(new ScriptRefField(field, metaType(annotation), (ScriptKeyRef) value));
                    }
                    return;
                }
                if (this.deep) {
                    visit(value, depth + 1);
                }
            });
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
