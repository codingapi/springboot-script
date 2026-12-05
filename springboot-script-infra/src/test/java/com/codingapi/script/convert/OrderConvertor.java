package com.codingapi.script.convert;

import com.codingapi.script.domain.Order;
import com.codingapi.script.entity.OrderEntity;

public class OrderConvertor {

    public static Order convert(OrderEntity entity) {
        if (entity == null) {
            return null;
        }
        Order order = new Order();
        order.setId(entity.getId());
        order.setName(entity.getName());
        // 直接搬运：key 随对象一起回到领域，不再丢弃
        order.setScript(entity.getScript());
        return order;
    }

    public static OrderEntity convert(Order order) {
        if (order == null) {
            return null;
        }
        OrderEntity entity = new OrderEntity();
        entity.setId(order.getId());
        entity.setName(order.getName());
        entity.setScript(order.getScript());
        return entity;
    }
}
