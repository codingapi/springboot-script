package com.codingapi.example.legacy.domain;

import com.codingapi.example.legacy.infra.LegacyOrderEntity;
import com.codingapi.example.legacy.infra.LegacyOrderEntityRepository;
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
public class LegacyOrderRepository {

    private final LegacyOrderEntityRepository entityRepository;

    public LegacyOrder save(LegacyOrder order) {
        LegacyOrderEntity entity = toEntity(order);
        entityRepository.save(entity);
        order.setId(entity.getId());
        return order;
    }

    public LegacyOrder getById(long id) {
        return entityRepository.findById(id).map(LegacyOrderRepository::toDomain).orElse(null);
    }

    public List<LegacyOrder> findAll() {
        return entityRepository.findAll().stream().map(LegacyOrderRepository::toDomain).toList();
    }

    public void delete(long id) {
        entityRepository.deleteById(id);
    }

    private static LegacyOrderEntity toEntity(LegacyOrder order) {
        LegacyOrderEntity entity = new LegacyOrderEntity();
        entity.setId(order.getId());
        entity.setName(order.getName());
        entity.setQuantity(order.getQuantity());
        entity.setScript(order.getScript());
        return entity;
    }

    private static LegacyOrder toDomain(LegacyOrderEntity entity) {
        LegacyOrder order = new LegacyOrder();
        order.setId(entity.getId());
        order.setName(entity.getName());
        order.setQuantity(entity.getQuantity());
        order.setScript(entity.getScript());
        return order;
    }
}
