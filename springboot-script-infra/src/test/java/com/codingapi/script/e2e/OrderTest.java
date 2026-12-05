package com.codingapi.script.e2e;

import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.domain.Order;
import com.codingapi.script.jpa.ScriptKeyRefEntityRepository;
import com.codingapi.script.repository.OrderRepository;
import com.codingapi.script.repository.ScriptKeyRefRepositoryImpl;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
public class OrderTest {

    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private ScriptKeyRefEntityRepository scriptKeyRefEntityRepository;

    @BeforeEach
    public void beforeEach() {
        ScriptKeyRefContext.getInstance().register(new ScriptKeyRefRepositoryImpl(scriptKeyRefEntityRepository));
    }


    @Test
    public void test() {
        Order order = new Order();
        order.setName("test");
        order.setScript("script test");
        orderRepository.save(order);

        Order order1 = orderRepository.getById(order.getId());
        Assertions.assertEquals(order.getName(), order1.getName());
        Assertions.assertEquals(order.getScript(), order1.getScript());
    }
}
