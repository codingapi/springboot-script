package com.codingapi.script.jpa;

import com.codingapi.script.entity.OrderEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderEntityRepository extends JpaRepository<OrderEntity, Long> {

    OrderEntity getOrderEntityById(long id);

}
