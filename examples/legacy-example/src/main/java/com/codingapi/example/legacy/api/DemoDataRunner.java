package com.codingapi.example.legacy.api;

import com.codingapi.example.legacy.domain.LegacyOrder;
import com.codingapi.example.legacy.domain.LegacyOrderRepository;
import com.codingapi.example.legacy.infra.LegacyOrderEntityRepository;
import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.domain.ScriptKeyRef;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/**
 * 塞两条演示数据，打开控制台就能直接玩，不用先手工造数据。
 * <p>
 * 这里用 {@code save} 而不是 {@code saveDraft}：演示数据是「已经确定的正式脚本」，
 * 草稿的用法在 {@link OrderDemoController#create} 里。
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

    private final LegacyOrderRepository orderRepository;

    private final LegacyOrderEntityRepository entityRepository;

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
        ScriptKeyRef script = ScriptKeyRefContext.getInstance().save("order", ScriptKeyRef.of(content));

        LegacyOrder order = new LegacyOrder();
        order.setName(name);
        order.setQuantity(quantity);
        order.setScript(script.key());
        orderRepository.save(order);
    }
}
