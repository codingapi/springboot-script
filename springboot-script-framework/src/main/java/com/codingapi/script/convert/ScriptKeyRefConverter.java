package com.codingapi.script.convert;

import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.domain.ScriptKeyRef;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class ScriptKeyRefConverter implements AttributeConverter<ScriptKeyRef, String> {

    @Override
    public String convertToDatabaseColumn(ScriptKeyRef scriptKeyRef) {
        if (scriptKeyRef == null) {
            return null;
        }
        ScriptKeyRefContext.getInstance().put(scriptKeyRef);
        return scriptKeyRef.getKey();
    }

    @Override
    public ScriptKeyRef convertToEntityAttribute(String scriptKey) {
        return ScriptKeyRefContext.getInstance().get(scriptKey);
    }
}
