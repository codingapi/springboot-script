package com.codingapi.script.scanner;

import com.codingapi.script.annotation.ScriptField;
import com.codingapi.script.annotation.ScriptFunction;
import com.codingapi.script.annotation.ScriptParameter;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.schema.GroovyField;
import com.codingapi.script.schema.GroovyFunction;
import com.codingapi.script.schema.GroovyMetadata;
import com.codingapi.script.schema.GroovyType;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 编辑器 schema 生成：把 {@link ScriptMetadata} 里的类型引用展开成前端（script-engine）可直接渲染的结构。
 * <p>
 * 元数据本身由业务方通过 {@code ScriptMetadataProvider} 手动定义，这里只负责一件事：
 * 拿到 {@code binds} / {@code requests} / {@code returnType} 里的 {@link Class}，
 * 反射解读它们的字段与函数定义，产出 {@link GroovyMetadata}。
 * <p>
 * 字段与函数的收录规则仍由注解表达：
 * <ul>
 *     <li>{@link ScriptField} —— 字段进入 schema，可指定对外名称与描述；</li>
 *     <li>{@link ScriptFunction} —— 方法进入 schema，可指定名称与描述；</li>
 *     <li>{@link ScriptParameter} —— 主函数形参的名称与描述。</li>
 * </ul>
 * 容器类型（Map / List / Set 等 JDK 类型）不展开内部结构 —— 它们的 key 与元素数只能运行时决定，
 * 配置期能给出的只是「形状」而不是「字段清单」。
 */
public final class GroovyMetadataScanner {

    /**
     * 类型展开深度上限，防止循环引用（A 引用 B、B 引用 A）
     */
    private static final int MAX_TYPE_DEPTH = 3;

    private GroovyMetadataScanner() {
    }

    /**
     * 按元数据生成编辑器 schema
     *
     * @param metadata 脚本元数据
     * @return 编辑器 schema
     * @throws IllegalArgumentException 元数据为空
     */
    public static GroovyMetadata scan(ScriptMetadata metadata) {
        if (metadata == null) {
            throw new IllegalArgumentException("脚本元数据不能为空");
        }

        String returnType = metadata.getReturnType() == null
                ? null : metadata.getReturnType().getSimpleName();
        GroovyMetadata groovyMetadata = new GroovyMetadata(metadata.getMethod(), returnType, metadata.getDescription());

        Set<Class<?>> visited = new LinkedHashSet<>();
        if (metadata.getBinds() != null) {
            for (Map.Entry<String, Class<?>> entry : metadata.getBinds().entrySet()) {
                groovyMetadata.addBind(field(entry.getKey(), null, entry.getValue()));
                expand(groovyMetadata, entry.getValue(), 0, visited);
            }
        }
        if (metadata.getRequests() != null) {
            for (Map.Entry<String, Class<?>> entry : metadata.getRequests().entrySet()) {
                groovyMetadata.addRequest(field(entry.getKey(), null, entry.getValue()));
                expand(groovyMetadata, entry.getValue(), 0, visited);
            }
        }
        expand(groovyMetadata, metadata.getReturnType(), 0, visited);
        return groovyMetadata;
    }

    private static void expand(GroovyMetadata metadata, Class<?> type, int depth, Set<Class<?>> visited) {
        if (type == null || depth > MAX_TYPE_DEPTH || isSimple(type) || !visited.add(type)) {
            return;
        }
        GroovyType groovyType = new GroovyType();
        groovyType.setDataType(type.getSimpleName());
        groovyType.setDescription(type.getSimpleName());

        List<Class<?>> nested = new ArrayList<>();
        for (Field field : fields(type)) {
            ScriptField annotation = field.getAnnotation(ScriptField.class);
            if (annotation == null) {
                continue;
            }
            Class<?> fieldType = field.getType();
            groovyType.addField(field(annotation.name().isBlank() ? field.getName() : annotation.name(),
                    annotation.description().isBlank() ? null : annotation.description(), fieldType));
            nested.add(fieldType);
        }
        for (Method method : type.getMethods()) {
            ScriptFunction annotation = method.getAnnotation(ScriptFunction.class);
            if (annotation == null || Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            Class<?> methodReturnType = method.getReturnType();
            GroovyFunction function = new GroovyFunction();
            function.setName(annotation.name());
            function.setDescription(annotation.description().isBlank() ? null : annotation.description());
            function.setReturnType(methodReturnType.getSimpleName());
            for (Parameter parameter : method.getParameters()) {
                ScriptParameter parameterAnnotation = parameter.getAnnotation(ScriptParameter.class);
                String name = parameterAnnotation != null && !parameterAnnotation.name().isBlank()
                        ? parameterAnnotation.name() : parameter.getName();
                String description = parameterAnnotation != null && !parameterAnnotation.description().isBlank()
                        ? parameterAnnotation.description() : null;
                Class<?> parameterType = parameter.getType();
                function.addParameter(field(name, description, parameterType));
                nested.add(parameterType);
            }
            nested.add(methodReturnType);
            groovyType.addFunction(function);
        }

        if (!groovyType.isEmpty()) {
            metadata.put(type.getSimpleName(), groovyType);
        }
        for (Class<?> child : nested) {
            expand(metadata, child, depth + 1, visited);
        }
    }

    private static GroovyField field(String name, String description, Class<?> type) {
        GroovyField field = new GroovyField();
        field.setName(name);
        field.setDescription(description);
        field.setDataType(type == null ? null : type.getSimpleName());
        return field;
    }

    private static List<Field> fields(Class<?> type) {
        List<Class<?>> hierarchy = new ArrayList<>();
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            hierarchy.add(current);
        }
        Collections.reverse(hierarchy);
        List<Field> fields = new ArrayList<>();
        for (Class<?> current : hierarchy) {
            for (Field field : current.getDeclaredFields()) {
                if (field.isSynthetic() || Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                fields.add(field);
            }
        }
        return fields;
    }

    /**
     * 无需展开的类型：JDK 值与容器类型
     */
    private static boolean isSimple(Class<?> type) {
        if (type.isPrimitive() || type.isEnum() || type.isArray()) {
            return true;
        }
        String name = type.getName();
        return name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jakarta.")
                || name.startsWith("groovy.") || name.startsWith("org.apache.groovy.");
    }
}
