package com.codingapi.example.legacy.api;

import com.codingapi.example.legacy.domain.LegacyOrder;
import com.codingapi.example.legacy.domain.LegacyOrderRepository;
import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.domain.ScriptKeyRef;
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
 * 业务接口（示例自己的，不是框架的）：给控制台提供可操作的业务对象。
 * <p>
 * 这里刻意不做响应信封 —— 框架的信封只约束脚本接口，业务接口按业务方自己的规范来。
 * 控制台因此能说明一件事：脚本组件不要求业务接口长什么样。
 */
@RestController
@RequestMapping("/demo/orders")
@RequiredArgsConstructor
public class OrderDemoController {

    /**
     * 示例里只有一个脚本类型；元数据里的 type 与字段上的 type 必须是同一个值。
     */
    static final String ORDER_TYPE = "order";

    private final LegacyOrderRepository orderRepository;

    private final ScriptGateway scriptGateway;

    @GetMapping
    public List<OrderVO> list() {
        return orderRepository.findAll().stream().map(OrderVO::of).toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderVO> get(@PathVariable long id) {
        LegacyOrder order = orderRepository.getById(id);
        return order == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(OrderVO.of(order));
    }

    /**
     * 新建订单。
     * <p>
     * 这是 KEY 模式最需要解释的一步：业务对象还没落库，脚本正文却得先有个落脚点，
     * 否则「先填脚本、后保存对象」就没法实现。这里用草稿拿 key，业务对象保存时框架就地晋升
     * —— key 从头到尾不变，业务侧不会出现「临时 key 失效」的中间态。
     */
    @PostMapping
    public OrderVO create(@RequestBody CreateOrderRequest request) {
        LegacyOrder order = new LegacyOrder();
        order.setName(request.name());
        order.setQuantity(request.quantity());
        if (StringUtils.hasText(request.script())) {
            ScriptKeyRef draft = ScriptKeyRefContext.getInstance()
                    .saveDraft("order", ScriptKeyRef.of(request.script()));
            order.setScript(draft.key());
        }
        return OrderVO.of(orderRepository.save(order));
    }

    /**
     * 换脚本：旧脚本不会被删除（KEY 是引用语义，可能还有别的对象引用它）。
     * <p>
     * CONTENT / REF 模式下换正文是覆盖同一个 key 的那一行，既不留孤儿脚本，也不会换 key。
     */
    @PutMapping("/{id}/script")
    public ResponseEntity<OrderVO> changeScript(@PathVariable long id, @RequestBody ChangeScriptRequest request) {
        LegacyOrder order = orderRepository.getById(id);
        if (order == null) {
            return ResponseEntity.notFound().build();
        }
        ScriptKeyRef saved = ScriptKeyRefContext.getInstance()
                .save("order", ScriptKeyRef.of(request.script()));
        order.setScript(saved.key());
        return ResponseEntity.ok(OrderVO.of(orderRepository.save(order)));
    }

    /**
     * 执行脚本：KEY 模式走 {@code invokeKey}，正文由框架按 key 取回（带缓存）。
     * <p>
     * 迁移期可以统一用 {@code invokeField}，以后字段换成 {@code ScriptKeyRef} 调用点不用改。
     */
    @PostMapping("/{id}/run")
    public Map<String, Object> run(@PathVariable long id,
                                   @RequestParam(defaultValue = "demo") String operator) {
        LegacyOrder order = orderRepository.getById(id);
        if (order == null) {
            return Map.of("success", false, "message", "订单不存在:" + id);
        }
        Object result = scriptGateway.invokeKey("order", order.getScript(), Map.of("order", order), operator);
        return Map.of("success", true, "result", String.valueOf(result));
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable long id) {
        orderRepository.delete(id);
    }

    /**
     * 业务对象视图。KEY 模式拿不到正文（正文在脚本表里），所以只给 key，
     * 控制台再按 key 去脚本接口取正文 —— 这正好演示了 KEY 模式的读写分工。
     * <p>
     * {@code scriptType} 是给控制台用的：它需要知道按哪个 type 取元数据。
     * 真实项目里这个值通常来自字典或实体字段，示例里只有一个 type，直接用常量。
     */
    public record OrderVO(long id, String name, int quantity, String scriptKey, String scriptType) {

        static OrderVO of(LegacyOrder order) {
            return new OrderVO(order.getId(), order.getName(), order.getQuantity(),
                    order.getScript(), ORDER_TYPE);
        }
    }

    public record CreateOrderRequest(String name, int quantity, String script) {
    }

    public record ChangeScriptRequest(String script) {
    }
}
