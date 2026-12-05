package com.codingapi.script.repository;

import com.codingapi.script.convert.ScriptKeyRefConvertor;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.entity.ScriptKeyRefEntity;
import com.codingapi.script.jpa.ScriptKeyRefEntityRepository;
import lombok.AllArgsConstructor;

@AllArgsConstructor
public class ScriptKeyRefRepositoryImpl implements ScriptKeyRefRepository {

    private final ScriptKeyRefEntityRepository scriptKeyRefEntityRepository;

    @Override
    public void save(ScriptKeyRef scriptKeyRef) {
        ScriptKeyRefEntity entity = ScriptKeyRefConvertor.convert(scriptKeyRef);
        scriptKeyRefEntityRepository.save(entity);
    }

    @Override
    public ScriptKeyRef getByKey(String key) {
        return ScriptKeyRefConvertor.convert(scriptKeyRefEntityRepository.findById(key).orElse(null));
    }
}
