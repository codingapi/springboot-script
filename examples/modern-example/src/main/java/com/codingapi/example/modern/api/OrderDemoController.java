package com.codingapi.example.modern.api;

import com.codingapi.example.modern.domain.Order;
import com.codingapi.example.modern.domain.OrderRepository;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.executor.ScriptGateway;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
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
 * 业务接口（示例自己的）：与 KEY 示例保持同一套路径和数据结构，
 * 这样同一份控制台界面可以原样指向两个应用，对比的只是「接口背后的脚本模式」。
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
     * 新建订单：脚本正文直接挂在对象上，保存时框架写脚本行并回填 key。
     * <p>
     * 对比 KEY 示例的同一操作 —— 那边要先用草稿占一个 key，这边不需要，
     * 因为正文就在值对象里，落库与回填由框架一次做完。
     */
    @PostMapping
    public OrderVO create(@RequestBody CreateOrderRequest request) {
        Order order = new Order();
        order.setName(request.name());
        order.setQuantity(request.quantity());
        if (request.script() != null && !request.script().isBlank()) {
            order.setScript(ScriptKeyRef.of(request.script()));
        }
        return OrderVO.of(orderRepository.save(order));
    }

    /**
     * 改脚本：{@code change} 返回新实例，key 保持不变。
     * <p>
     * 这里能看到 CONTENT 模式的一个差异：旧正文会随着脚本行被整行覆盖，
     * 不会像 KEY 模式那样留下一条没人引用的孤儿脚本（那个 key 可能还被别的对象引用着）。
     */
    @PutMapping("/{id}/script")
    public ResponseEntity<OrderVO> changeScript(@PathVariable long id, @RequestBody ChangeScriptRequest request) {
        Order order = orderRepository.getById(id);
        if (order == null) {
            return ResponseEntity.notFound().build();
        }
        ScriptKeyRef current = order.getScript();
        if (current == null) {
            order.setScript(ScriptKeyRef.of(request.script()));
        } else {
            order.setScript(current.change(request.script()));
        }
        return ResponseEntity.ok(OrderVO.of(orderRepository.save(order)));
    }

    /**
     * 执行脚本：{@code invokeField} 自动识别 CONTENT，取字段里的正文。
     * <p>
     * 用这个入口而不是 {@code invoke(...)} 是刻意的：将来字段改回 {@code String}（KEY），
     * 这一行不用动。
     */
    @PostMapping("/{id}/run")
    public Map<String, Object> run(@PathVariable long id,
                                   @RequestParam(defaultValue = "demo") String operator) {
        Order order = orderRepository.getById(id);
        if (order == null) {
            return Map.of("success", false, "message", "订单不存在:" + id);
        }
        Object result = scriptGateway.invokeField("order", order.getScript(), Map.of("order", order), operator);
        return Map.of("success", true, "result", String.valueOf(result));
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable long id) {
        // CONTENT 模式：删除业务对象会级联删除脚本行（KEY 模式不会）
        orderRepository.delete(id);
    }

    /**
     * 业务对象视图。CONTENT 模式能直接把正文给出去，不需要前端再按 key 回查。
     */
    public record OrderVO(long id, String name, int quantity, String scriptKey, String content, String scriptType) {

        static OrderVO of(Order order) {
            ScriptKeyRef script = order.getScript();
            return new OrderVO(order.getId(), order.getName(), order.getQuantity(),
                    script == null ? null : script.key(),
                    script == null ? null : script.content(),
                    ORDER_TYPE);
        }
    }

    public record CreateOrderRequest(String name, int quantity, String script) {
    }

    public record ChangeScriptRequest(String script) {
    }
}
