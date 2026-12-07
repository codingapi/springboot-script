package com.codingapi.example.modern.domain;

import com.codingapi.example.modern.infra.OrderEntity;
import com.codingapi.example.modern.infra.OrderEntityRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 业务仓储：同样没有脚本代码。
 * <p>
 * 但和 KEY 模式有一点实质差别：这里的实体带着 {@code @Convert}，
 * 读出来时正文已经按 key 取回（命中缓存就不查库），业务侧拿到的对象可以直接展示、校验、执行。
 */
@Repository
@RequiredArgsConstructor
public class OrderRepository {

    private final OrderEntityRepository entityRepository;

    public Order save(Order order) {
        OrderEntity entity = toEntity(order);
        entityRepository.save(entity);
        // key 由框架在拦截器里回填到 entity 的 ScriptKeyRef 实例上；
        // 这里做的是把同一个实例写回领域对象，业务后续就能拿到 key
        order.setId(entity.getId());
        order.setScript(entity.getScript());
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

    /**
     * 直接搬运引用，不复制值对象：key 回填发生在框架维护的那个实例上，
     * 如果这里 {@code new} 一个，回填结果就落不到领域对象手里。
     */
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
