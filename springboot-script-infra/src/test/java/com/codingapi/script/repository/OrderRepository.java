package com.codingapi.script.repository;

import com.codingapi.script.convert.OrderConvertor;
import com.codingapi.script.domain.Order;
import com.codingapi.script.entity.OrderEntity;
import com.codingapi.script.jpa.OrderEntityRepository;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Repository;

/**
 * 业务仓储：没有任何脚本相关的代码
 * —— key 回填、脚本写入、删除清理都由框架的实体监听器完成。
 */
@Repository
@AllArgsConstructor
public class OrderRepository {

    private final OrderEntityRepository orderEntityRepository;

    public void save(Order order) {
        OrderEntity entity = OrderConvertor.convert(order);
        orderEntityRepository.save(entity);
        order.setId(entity.getId());
    }

    public Order getById(long id) {
        OrderEntity entity = orderEntityRepository.getOrderEntityById(id);
        return OrderConvertor.convert(entity);
    }

    public void delete(Order order) {
        orderEntityRepository.deleteById(order.getId());
    }
}
