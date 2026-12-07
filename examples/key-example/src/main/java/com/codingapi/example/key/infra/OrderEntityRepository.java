package com.codingapi.example.key.infra;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data 仓储。包在应用基包下，不需要额外的 {@code @EnableJpaRepositories}。
 */
public interface OrderEntityRepository extends JpaRepository<OrderEntity, Long> {
}
