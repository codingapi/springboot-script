package com.codingapi.script.context;

import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.repository.ScriptKeyRefRepository;
import lombok.Getter;

public class ScriptKeyRefContext {

    @Getter
    private final static ScriptKeyRefContext instance = new ScriptKeyRefContext();

    private ScriptKeyRefRepository scriptKeyRefRepository;

    private ScriptKeyRefContext() {
    }

    public void register(ScriptKeyRefRepository scriptKeyRefRepository) {
        this.scriptKeyRefRepository = scriptKeyRefRepository;
    }

    public void put(ScriptKeyRef scriptKeyRefEntity) {
        scriptKeyRefRepository.save(scriptKeyRefEntity);
    }

    public ScriptKeyRef get(String key) {
        return scriptKeyRefRepository.getByKey(key);
    }
}
