package com.codingapi.script.parser;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.domain.ScriptKeyRef;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Field;

public class ScriptKeyRefParser {
    private final String fieldName;
    private final Object target;
    private final Class<?> targetClass;


    private ScriptKeyRefParser(String fieldName, Object target) {
        this.fieldName = fieldName;
        this.target = target;
        this.targetClass = target.getClass();
    }


    public ScriptKeyRef parse() {
        Field field = ReflectionUtils.findField(this.targetClass, fieldName);
        if (field == null) {
            return null;
        }
        field.setAccessible(true);
        GroovyScript annotation = field.getAnnotation(GroovyScript.class);
        if (annotation == null) {
            return null;
        }
        String value = (String) ReflectionUtils.getField(field, target);
        return new ScriptKeyRef(annotation.type(), value);
    }


    public static ScriptKeyRef parser(String fieldName, Object target) {
        return new ScriptKeyRefParser(fieldName, target).parse();
    }

}
