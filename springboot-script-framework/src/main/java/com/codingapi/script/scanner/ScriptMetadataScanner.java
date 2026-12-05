package com.codingapi.script.scanner;

import com.codingapi.script.annotation.ScriptBind;
import com.codingapi.script.annotation.ScriptRequest;
import com.codingapi.script.annotation.ScriptType;
import com.codingapi.script.domain.ScriptMetadata;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 脚本元数据扫描器：把 {@link ScriptType} 声明类翻译成 {@link ScriptMetadata}。
 * <p>
 * 为什么元数据要单独声明而不是继续挂在脚本对象上：
 * 旧设计的 {@code GroovyScript} 必须「先给一段初始化脚本」才能创建，
 * 导致元数据（方法名、出入参）与脚本正文强绑在一起；
 * 拆开之后元数据只来自类型声明，新增一个业务对象不再需要先造一个空脚本。
 */
public final class ScriptMetadataScanner {

    private ScriptMetadataScanner() {
    }

    /**
     * 是否脚本类型声明（{@link ScriptType#type()} 非空）
     *
     * @param target 目标类
     * @return 是否为脚本类型声明
     */
    public static boolean isDeclaration(Class<?> target) {
        if (target == null) {
            return false;
        }
        ScriptType scriptType = target.getAnnotation(ScriptType.class);
        return scriptType != null && !scriptType.type().isBlank();
    }

    /**
     * 扫描类型声明，生成脚本元数据
     *
     * @param target 声明类
     * @return 脚本元数据
     * @throws IllegalArgumentException 未声明 type、绑定/参数重名、字段重复标注
     */
    public static ScriptMetadata scan(Class<?> target) {
        if (target == null) {
            throw new IllegalArgumentException("脚本类型声明类不能为空");
        }
        ScriptType scriptType = target.getAnnotation(ScriptType.class);
        if (scriptType == null) {
            throw new IllegalArgumentException("类 " + target.getName() + " 未标注 @ScriptType");
        }
        String type = scriptType.type();
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("类 " + target.getName() + " 的 @ScriptType.type 不能为空");
        }

        Map<String, Class<?>> binds = new LinkedHashMap<>();
        Map<String, Class<?>> requests = new LinkedHashMap<>();
        for (Field field : hierarchyFields(target)) {
            ScriptBind bind = field.getAnnotation(ScriptBind.class);
            ScriptRequest request = field.getAnnotation(ScriptRequest.class);
            if (bind != null && request != null) {
                throw new IllegalArgumentException("字段 " + field.getName()
                        + " 不能同时标注 @ScriptBind 与 @ScriptRequest");
            }
            if (bind != null) {
                putUnique(binds, name(bind.value(), field), field, target);
            }
            if (request != null) {
                putUnique(requests, name(request.value(), field), field, target);
            }
        }

        String method = scriptType.method() == null || scriptType.method().isBlank()
                ? null : scriptType.method();
        Class<?> returnType = scriptType.returnType() == Void.class ? null : scriptType.returnType();

        return ScriptMetadata.builder(type)
                .description(scriptType.description().isBlank() ? null : scriptType.description())
                .method(method)
                .returnType(returnType)
                .binds(binds.isEmpty() ? null : binds)
                .requests(requests.isEmpty() ? null : requests)
                .build();
    }

    /**
     * 扫描类型声明上的绑定数据（按声明顺序）
     *
     * @param target 声明类
     * @return 名称 → 类型
     */
    public static Map<String, Class<?>> binds(Class<?> target) {
        return scan(target).getBinds();
    }

    /**
     * 扫描类型声明上的请求参数（按声明顺序）
     *
     * @param target 声明类
     * @return 名称 → 类型
     */
    public static Map<String, Class<?>> requests(Class<?> target) {
        return scan(target).getRequests();
    }

    private static void putUnique(Map<String, Class<?>> container, String name, Field field, Class<?> target) {
        if (container.containsKey(name)) {
            throw new IllegalArgumentException("类型声明 " + target.getName()
                    + " 的字段名称重复: " + name + " (" + field.getName() + ")");
        }
        container.put(name, field.getType());
    }

    private static String name(String declared, Field field) {
        return declared == null || declared.isBlank() ? field.getName() : declared;
    }

    /**
     * 父类在前、子类在后；跳过静态与合成字段
     */
    private static List<Field> hierarchyFields(Class<?> target) {
        List<Class<?>> hierarchy = new ArrayList<>();
        for (Class<?> current = target; current != null && current != Object.class; current = current.getSuperclass()) {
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
}
