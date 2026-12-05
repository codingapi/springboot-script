package com.codingapi.script.repository;

import com.codingapi.script.domain.ScriptKeyRef;

public interface ScriptKeyRefRepository {

    void save(ScriptKeyRef scriptKeyRef);

    ScriptKeyRef getByKey(String key);
}
