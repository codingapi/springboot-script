package com.codingapi.example.content.domain;

import com.codingapi.example.content.infra.OrderEntity;
import com.codingapi.example.content.infra.OrderEntityRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 业务仓储：没有一行脚本代码 —— 这是 CONTENT 模式最直接的好处。
 * <p>
 * KEY 模式下业务得自己「先占 key、再把 key 传下去」；这里既不用占 key，也不用回填 key：
 * 保存时字段里是正文，框架在 flush 阶段回查这一行的历史 key、覆盖脚本行、把 key 写回列。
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

    /**
     * 字段都是 {@code String}，所以这里是纯赋值 —— 没有值对象「必须换实例」那条约束。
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
        // 转换器已经把列里的 key 换成了正文，这里拿到的就是正文
        order.setScript(entity.getScript());
        return order;
    }
}
