package com.codingapi.example.key.domain;

import com.codingapi.example.key.infra.OrderEntity;
import com.codingapi.example.key.infra.OrderEntityRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 业务仓储：没有一行脚本代码。
 * <p>
 * KEY 模式下框架不做任何写脚本动作，最多在「字段值是草稿 key」时把它晋升为正式脚本
 * —— 这发生在拦截器里，仓储不需要知道。
 */
@Repository
@RequiredArgsConstructor
public class OrderRepository {

    private final OrderEntityRepository entityRepository;

    public Order save(Order order) {
        OrderEntity entity = toEntity(order);
        entityRepository.save(entity);
        order.setId(entity.getId());
        return order;
    }

    public Order getById(long id) {
        return entityRepository.findById(id).map(OrderRepository::toDomain).orElse(null);
    }

    public List<Order> findAll() {
        return entityRepository.findAll().stream().map(OrderRepository::toDomain).toList();
    }

    public void delete(long id) {
        entityRepository.deleteById(id);
    }

    private static OrderEntity toEntity(Order order) {
        OrderEntity entity = new OrderEntity();
        entity.setId(order.getId());
        entity.setName(order.getName());
        entity.setQuantity(order.getQuantity());
        entity.setScript(order.getScript());
        return entity;
    }

    private static Order toDomain(OrderEntity entity) {
        Order order = new Order();
        order.setId(entity.getId());
        order.setName(entity.getName());
        order.setQuantity(entity.getQuantity());
        order.setScript(entity.getScript());
        return order;
    }
}
