package com.codingapi.script.e2e;

import com.codingapi.script.domain.Order;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.repository.OrderRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
public class OrderTest {

    @Autowired
    private OrderRepository orderRepository;

    @Test
    public void test() {
        Order order = new Order();
        order.setName("test");
        order.setScript(ScriptKeyRef.of("script test"));
        orderRepository.save(order);

        Order order1 = orderRepository.getById(order.getId());
        Assertions.assertEquals(order.getName(), order1.getName());
        Assertions.assertEquals(order.getScript().content(), order1.getScript().content());
        // key 随对象一起回读，业务侧不需要任何额外查询
        Assertions.assertEquals(order.getScript().key(), order1.getScript().key());
    }
}
