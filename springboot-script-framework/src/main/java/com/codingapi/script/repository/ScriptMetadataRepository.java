package com.codingapi.script.repository;

import com.codingapi.script.domain.ScriptMetadata;

public interface ScriptMetadataRepository {

    void save(ScriptMetadata scriptMetadata);

    ScriptMetadata getByType(String metaType);
}
