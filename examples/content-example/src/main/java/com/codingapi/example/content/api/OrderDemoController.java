package com.codingapi.example.content.api;

import com.codingapi.example.content.domain.Order;
import com.codingapi.example.content.domain.OrderRepository;
import com.codingapi.script.executor.ScriptGateway;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 业务接口（示例自己的）：与 KEY / REF 示例保持同一套路径和数据结构，
 * 同一份控制台界面可以原样指向三个应用，对比的只是「接口背后的脚本模式」。
 */
@RestController
@RequestMapping("/demo/orders")
@RequiredArgsConstructor
public class OrderDemoController {

    static final String ORDER_TYPE = "order";

    private final OrderRepository orderRepository;

    private final ScriptGateway scriptGateway;

    @GetMapping
    public List<OrderVO> list() {
        return orderRepository.findAll().stream().map(OrderVO::of).toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderVO> get(@PathVariable long id) {
        Order order = orderRepository.getById(id);
        return order == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(OrderVO.of(order));
    }

    /**
     * 新建订单：把正文塞进 {@code String} 字段就完事。
     * <p>
     * 对比 KEY 示例（要先用草稿占一个 key）和 REF 示例（要包一层值对象）：
     * 这里的写法就是最普通的「给字段赋值」，key 由框架生成并写进列里。
     */
    @PostMapping
    public OrderVO create(@RequestBody CreateOrderRequest request) {
        Order order = new Order();
        order.setName(request.name());
        order.setQuantity(request.quantity());
        if (StringUtils.hasText(request.script())) {
            order.setScript(request.script());
        }
        return OrderVO.of(orderRepository.save(order));
    }

    /**
     * 改正文：换的是同一行脚本的内容，<b>key 不变</b>。
     * <p>
     * 这一步最能看出 CONTENT 和 KEY 的差别：KEY 模式下这里是「指向另一个 key」，
     * 旧脚本会留在库里（还可能被别的对象引用）；这里框架按主键找到历史 key，
     * 覆盖它指向的那一行，既不换 key，也不留孤儿脚本。
     */
    @PutMapping("/{id}/script")
    public ResponseEntity<OrderVO> changeScript(@PathVariable long id, @RequestBody ChangeScriptRequest request) {
        Order order = orderRepository.getById(id);
        if (order == null) {
            return ResponseEntity.notFound().build();
        }
        order.setScript(StringUtils.hasText(request.script()) ? request.script() : null);
        return ResponseEntity.ok(OrderVO.of(orderRepository.save(order)));
    }

    /**
     * 执行脚本：必须走「按正文执行」的重载。
     * <p>
     * {@code invokeField} 对 {@code String} 一律按 KEY 处理（它没法从值本身看出这是正文），
     * 拿正文当 key 去查会直接查不到。CONTENT 模式请显式调用 {@code invoke(metaType, content, ...)}。
     */
    @PostMapping("/{id}/run")
    public Map<String, Object> run(@PathVariable long id,
                                   @RequestParam(defaultValue = "demo") String operator) {
        Order order = orderRepository.getById(id);
        if (order == null) {
            return Map.of("success", false, "message", "订单不存在:" + id);
        }
        Object result = scriptGateway.invoke("order", order.getScript(), Map.of("order", order), operator);
        return Map.of("success", true, "result", String.valueOf(result));
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable long id) {
        // CONTENT 模式：删除业务对象会级联删除脚本行（KEY 模式不会）
        orderRepository.delete(id);
    }

    /**
     * 业务对象视图。
     * <p>
     * <b>没有 {@code scriptKey} 字段</b>，这是刻意的：CONTENT 模式下业务侧拿不到 key，
     * 也不该拿到 —— 正文已经在对象上了，前端不需要再按 key 回查一次。
     */
    public record OrderVO(long id, String name, int quantity, String content, String scriptType) {

        static OrderVO of(Order order) {
            return new OrderVO(order.getId(), order.getName(), order.getQuantity(),
                    order.getScript(), ORDER_TYPE);
        }
    }

    public record CreateOrderRequest(String name, int quantity, String script) {
    }

    public record ChangeScriptRequest(String script) {
    }
}
