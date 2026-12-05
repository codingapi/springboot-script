package com.codingapi.script.repository;

import com.codingapi.script.convert.ScriptMetadataConvertor;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.entity.ScriptMetadataEntity;
import com.codingapi.script.jpa.ScriptMetadataEntityRepository;
import lombok.AllArgsConstructor;

@AllArgsConstructor
public class ScriptMetadataRepositoryImpl implements ScriptMetadataRepository {

    private final ScriptMetadataEntityRepository scriptMetadataEntityRepository;

    @Override
    public void save(ScriptMetadata scriptMetadata) {
        ScriptMetadataEntity entity = ScriptMetadataConvertor.convert(scriptMetadata);
        scriptMetadataEntityRepository.save(entity);
    }

    @Override
    public ScriptMetadata getByType(String metaType) {
        return ScriptMetadataConvertor.convert(scriptMetadataEntityRepository.findById(metaType).orElse(null));
    }
}
