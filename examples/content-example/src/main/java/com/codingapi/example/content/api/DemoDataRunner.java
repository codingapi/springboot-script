package com.codingapi.example.content.api;

import com.codingapi.example.content.domain.Order;
import com.codingapi.example.content.domain.OrderRepository;
import com.codingapi.example.content.infra.OrderEntityRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/**
 * 演示数据：正文直接赋给 {@code String} 字段，key 由框架生成。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DemoDataRunner implements CommandLineRunner {

    private static final String BASIC_SCRIPT = """
            def execute(String operator) {
                return "订单[" + order.name + "] 数量 " + order.quantity + "，操作人：" + operator
            }
            """;

    private static final String DISCOUNT_SCRIPT = """
            def execute(String operator) {
                def total = order.quantity * 88
                return "订单[" + order.name + "] 合计 " + total + " 元，操作人：" + operator
            }
            """;

    private final OrderRepository orderRepository;

    private final OrderEntityRepository entityRepository;

    @Override
    public void run(String... args) {
        if (entityRepository.count() > 0) {
            return;
        }
        create("打印纸（标准结算）", 2, BASIC_SCRIPT);
        create("机械键盘（折扣结算）", 5, DISCOUNT_SCRIPT);
        log.info("演示数据已就绪：{} 条订单", entityRepository.count());
    }

    private void create(String name, int quantity, String content) {
        Order order = new Order();
        order.setName(name);
        order.setQuantity(quantity);
        order.setScript(content);
        orderRepository.save(order);
    }
}
