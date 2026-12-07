package com.codingapi.script.repository;

import com.codingapi.script.domain.LegacyOrder;
import com.codingapi.script.entity.LegacyOrderEntity;
import com.codingapi.script.jpa.LegacyOrderEntityRepository;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Repository;

/**
 * 存量风格的业务仓储：依然没有任何脚本代码
 * —— KEY 字段原样落库，REF 字段由转换器换成 key，CONTENT 字段由拦截器补 key。
 */
@Repository
@AllArgsConstructor
public class LegacyOrderRepository {

    private final LegacyOrderEntityRepository legacyOrderEntityRepository;

    public void save(LegacyOrder order) {
        LegacyOrderEntity entity = new LegacyOrderEntity();
        entity.setId(order.getId());
        entity.setName(order.getName());
        entity.setScript(order.getScript());
        entity.setRefScript(order.getRefScript());
        entity.setBodyScript(order.getBodyScript());
        legacyOrderEntityRepository.save(entity);
        order.setId(entity.getId());
    }

    public LegacyOrder getById(long id) {
        LegacyOrderEntity entity = legacyOrderEntityRepository.getLegacyOrderEntityById(id);
        if (entity == null) {
            return null;
        }
        LegacyOrder order = new LegacyOrder();
        order.setId(entity.getId());
        order.setName(entity.getName());
        order.setScript(entity.getScript());
        order.setRefScript(entity.getRefScript());
        order.setBodyScript(entity.getBodyScript());
        return order;
    }

    public void delete(LegacyOrder order) {
        legacyOrderEntityRepository.deleteById(order.getId());
    }
}
