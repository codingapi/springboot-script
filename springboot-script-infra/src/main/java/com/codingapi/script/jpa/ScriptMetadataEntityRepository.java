package com.codingapi.script.jpa;

import com.codingapi.script.entity.ScriptMetadataEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ScriptMetadataEntityRepository extends JpaRepository<ScriptMetadataEntity, String> {


}
