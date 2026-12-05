package com.codingapi.script.convert;

import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.entity.ScriptKeyRefEntity;

public class ScriptKeyRefConvertor {

    public static ScriptKeyRef convert(ScriptKeyRefEntity entity) {
        if (entity == null) {
            return null;
        }
        return new ScriptKeyRef(entity.getKey(), entity.getMetaType(), entity.getContent());
    }

    public static ScriptKeyRefEntity convert(ScriptKeyRef domain) {
        if (domain == null) {
            return null;
        }

        ScriptKeyRefEntity entity = new ScriptKeyRefEntity();
        entity.setKey(domain.getKey());
        entity.setMetaType(domain.getMetaType());
        entity.setContent(domain.getContent());
        return entity;
    }
}
