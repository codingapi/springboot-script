package com.codingapi.script.repository;

import com.codingapi.script.convert.OrderConvertor;
import com.codingapi.script.domain.Order;
import com.codingapi.script.entity.OrderEntity;
import com.codingapi.script.jpa.OrderEntityRepository;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@AllArgsConstructor
public class OrderRepository {

    private final OrderEntityRepository orderEntityRepository;

    public void save(Order order){
        OrderEntity entity = OrderConvertor.convert(order);
        orderEntityRepository.save(entity);
        order.setId(entity.getId());
    }

    public Order getById(long id){
        OrderEntity entity = orderEntityRepository.getOrderEntityById(id);
        return OrderConvertor.convert(entity);
    }
}
