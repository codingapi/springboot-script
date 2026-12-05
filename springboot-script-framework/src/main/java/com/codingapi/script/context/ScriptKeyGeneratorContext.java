package com.codingapi.script.context;

import com.codingapi.script.generater.ScriptKeyGenerator;
import lombok.Getter;

import java.util.UUID;

public class ScriptKeyGeneratorContext {

    @Getter
    private final static ScriptKeyGeneratorContext instance = new ScriptKeyGeneratorContext();

    private ScriptKeyGeneratorContext() {
        scriptKeyGenerator = new ScriptKeyGenerator() {
            @Override
            public String generate(String type) {
                return UUID.randomUUID().toString().replace("-", "");
            }
        };
    }

    private ScriptKeyGenerator scriptKeyGenerator;

    public void setScriptKeyGenerator(ScriptKeyGenerator scriptKeyGenerator) {
        this.scriptKeyGenerator = scriptKeyGenerator;
    }


    public String generate(String metaType) {
        return scriptKeyGenerator.generate(metaType);
    }
}
