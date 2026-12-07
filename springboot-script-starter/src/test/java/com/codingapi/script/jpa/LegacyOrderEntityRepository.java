package com.codingapi.script.jpa;

import com.codingapi.script.entity.LegacyOrderEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LegacyOrderEntityRepository extends JpaRepository<LegacyOrderEntity, Long> {

    LegacyOrderEntity getLegacyOrderEntityById(long id);

}
