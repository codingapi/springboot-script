package com.codingapi.example.legacy.infra;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data 仓储。包在应用基包下，不需要额外的 {@code @EnableJpaRepositories}。
 */
public interface LegacyOrderEntityRepository extends JpaRepository<LegacyOrderEntity, Long> {
}
