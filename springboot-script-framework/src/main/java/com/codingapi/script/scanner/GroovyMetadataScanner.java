package com.codingapi.script.scanner;

import com.codingapi.script.annotation.ScriptField;
import com.codingapi.script.annotation.ScriptFunction;
import com.codingapi.script.annotation.ScriptParameter;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.schema.GroovyField;
import com.codingapi.script.schema.GroovyFunction;
import com.codingapi.script.schema.GroovyMetadata;
import com.codingapi.script.schema.GroovyType;
import com.codingapi.script.strategy.GroovyMetadataGenerateStrategyContext;
import com.codingapi.script.strategy.GroovyTypeFixStrategyContext;
import com.codingapi.script.strategy.ScriptTypeMappingContext;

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
 * 编辑器 schema 扫描：把类型声明翻译成前端（script-engine）可直接渲染的结构。
 * <p>
 * 与 {@link ScriptMetadataScanner} 的区别：那个是「执行需要的元数据」（方法名、返回类型），
 * 这个是「编辑需要的元数据」（绑定对象有哪些字段、主函数有哪些入参、还有哪些可调函数）。
 * 两者同源 —— 都来自 {@code @ScriptType} 声明类，不会出现两份定义漂移。
 * <p>
 * 三个扩展点，与旧框架的 {@code strategy} 包一一对应，按执行顺序排列：
 * <ol>
 *     <li>{@link GroovyMetadataGenerateStrategyContext} —— 整体接管，命中后不扫描；</li>
 *     <li>{@link ScriptTypeMappingContext} —— 扫描前把类型换成另一个类；</li>
 *     <li>{@link GroovyTypeFixStrategyContext} —— 扫描后追加字段/函数。</li>
 * </ol>
 */
public final class GroovyMetadataScanner {

    /**
     * 类型展开深度上限，防止循环引用（A 引用 B、B 引用 A）
     */
    private static final int MAX_TYPE_DEPTH = 3;

    private GroovyMetadataScanner() {
    }

    /**
     * 扫描声明类，生成编辑器 schema
     *
     * @param declaration 类型声明类（{@code @ScriptType(type=...)}）
     * @return 编辑器 schema
     */
    public static GroovyMetadata scan(Class<?> declaration) {
        ScriptMetadata metadata = ScriptMetadataScanner.scan(declaration);

        // ① 整体接管：手工/外部来源的 schema 优先，命中后注解扫描不再执行
        GroovyMetadata generated = GroovyMetadataGenerateStrategyContext.getInstance()
                .generate(metadata.getType(), declaration);
        if (generated != null) {
            return generated;
        }

        String returnType = metadata.getReturnType() == null
                ? null : target(metadata.getReturnType()).getSimpleName();
        GroovyMetadata groovyMetadata = new GroovyMetadata(metadata.getMethod(), returnType, metadata.getDescription());

        Set<Class<?>> visited = new LinkedHashSet<>();
        if (metadata.getBinds() != null) {
            for (Map.Entry<String, Class<?>> entry : metadata.getBinds().entrySet()) {
                Class<?> type = target(entry.getValue());
                groovyMetadata.addBind(field(entry.getKey(), null, type));
                expand(groovyMetadata, type, 0, visited);
            }
        }
        if (metadata.getRequests() != null) {
            for (Map.Entry<String, Class<?>> entry : metadata.getRequests().entrySet()) {
                Class<?> type = target(entry.getValue());
                groovyMetadata.addRequest(field(entry.getKey(), null, type));
                expand(groovyMetadata, type, 0, visited);
            }
        }
        expand(groovyMetadata, target(metadata.getReturnType()), 0, visited);
        return groovyMetadata;
    }

    private static void expand(GroovyMetadata metadata, Class<?> rawType, int depth, Set<Class<?>> visited) {
        // ② 类型映射：先换类再展开（mapping 要求幂等，重复调用结果不变）
        Class<?> type = target(rawType);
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
            Class<?> fieldType = target(field.getType());
            GroovyField groovyField = field(annotation.name().isBlank() ? field.getName() : annotation.name(),
                    annotation.description().isBlank() ? null : annotation.description(), fieldType);
            groovyType.addField(groovyField);
            nested.add(fieldType);
        }
        for (Method method : type.getMethods()) {
            ScriptFunction annotation = method.getAnnotation(ScriptFunction.class);
            if (annotation == null || Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            Class<?> returnType = target(method.getReturnType());
            GroovyFunction function = new GroovyFunction();
            function.setName(annotation.name());
            function.setDescription(annotation.description().isBlank() ? null : annotation.description());
            function.setReturnType(returnType.getSimpleName());
            for (Parameter parameter : method.getParameters()) {
                ScriptParameter parameterAnnotation = parameter.getAnnotation(ScriptParameter.class);
                String name = parameterAnnotation != null && !parameterAnnotation.name().isBlank()
                        ? parameterAnnotation.name() : parameter.getName();
                String description = parameterAnnotation != null && !parameterAnnotation.description().isBlank()
                        ? parameterAnnotation.description() : null;
                Class<?> parameterType = target(parameter.getType());
                function.addParameter(field(name, description, parameterType));
                nested.add(parameterType);
            }
            nested.add(returnType);
            groovyType.addFunction(function);
        }

        // ③ 扫描后修正：所有命中策略依次叠加（可能补出字段，所以要在判空之前）
        GroovyTypeFixStrategyContext.getInstance().fix(type, groovyType);

        if (!groovyType.isEmpty()) {
            metadata.put(type.getSimpleName(), groovyType);
        }
        for (Class<?> child : nested) {
            expand(metadata, child, depth + 1, visited);
        }
    }

    /**
     * 应用类型映射（无策略命中时原样返回）
     */
    private static Class<?> target(Class<?> type) {
        return ScriptTypeMappingContext.getInstance().mapping(type);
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
