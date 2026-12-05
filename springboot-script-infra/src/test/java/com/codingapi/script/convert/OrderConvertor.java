package com.codingapi.script.convert;

import com.codingapi.script.domain.Order;
import com.codingapi.script.entity.OrderEntity;
import com.codingapi.script.parser.ScriptKeyRefParser;

public class OrderConvertor {

    public static Order convert(OrderEntity entity) {
        if (entity == null) {
            return null;
        }
        Order order = new Order();
        order.setId(entity.getId());
        order.setName(entity.getName());
        order.setScript(entity.getScript().getContent());
        return order;
    }

    public static OrderEntity convert(Order order) {
        if (order == null) {
            return null;
        }
        OrderEntity entity = new OrderEntity();
        entity.setId(order.getId());
        entity.setName(order.getName());
        entity.setScript(ScriptKeyRefParser.parser("script", order));
        return entity;
    }
}
