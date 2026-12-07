package com.codingapi.script.controller;

import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.controller.pojo.ScriptCompileRequest;
import com.codingapi.script.controller.pojo.ScriptCompileResultVO;
import com.codingapi.script.controller.pojo.ScriptExecuteRequest;
import com.codingapi.script.controller.pojo.ScriptPublishVO;
import com.codingapi.script.controller.pojo.ScriptSaveRequest;
import com.codingapi.script.controller.pojo.ScriptVO;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.executor.ScriptExecutor;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 脚本内容接口：编辑器读写、语法校验、试运行
 * <p>
 * 这里只有「正文 + key」，没有旧框架的 temp key 概念：
 * 新建时由框架生成 key，前端不需要自己拼 UUID。
 * 草稿（{@code /draft}）是<b>状态</b>而不是另一种 key —— 草稿创建时就拿到最终 key，
 * 晋升只改状态，所以不存在「临时 key 转正、业务侧 key 失效」的中间态。
 */
@RestController
@RequestMapping("/api/script")
@AllArgsConstructor
public class ScriptController {

    private final ScriptExecutor scriptExecutor;

    private final ObjectMapper objectMapper;

    /**
     * 读取脚本正文
     *
     * @param key 脚本 key
     * @return 脚本内容
     */
    @GetMapping("/{key}")
    public ScriptVO get(@PathVariable String key) {
        ScriptKeyRef ref = ScriptKeyRefContext.getInstance().load(key);
        if (ref == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "脚本不存在: " + key);
        }
        return new ScriptVO(ref.key(), ref.content());
    }

    /**
     * 保存脚本：不带 key 新建（框架生成 key），带 key 覆盖正文
     *
     * @param request 保存请求
     * @return 保存后的 key 与正文
     */
    @PostMapping
    public ScriptVO save(@RequestBody ScriptSaveRequest request) {
        ScriptKeyRef ref = request.getKey() == null || request.getKey().isBlank()
                ? ScriptKeyRef.of(request.getContent())
                : ScriptKeyRef.of(request.getKey(), request.getContent());
        ScriptKeyRef saved = ScriptKeyRefContext.getInstance().save(request.getType(), ref);
        return new ScriptVO(saved.key(), saved.content());
    }

    /**
     * 保存草稿：用于「业务对象还没保存、脚本需要先暂存」的场景。
     * <p>
     * 草稿与正式脚本共用 key 空间，key 在创建时就固定；业务对象一旦引用该 key 就自动晋升，
     * 一直没人引用的草稿按 {@code codingapi.script.draft.ttl} 自动清理。
     *
     * @param request 保存请求（key 为空表示新草稿）
     * @return 保存后的 key 与正文
     */
    @PostMapping("/draft")
    public ScriptVO saveDraft(@RequestBody ScriptSaveRequest request) {
        ScriptKeyRef ref = request.getKey() == null || request.getKey().isBlank()
                ? ScriptKeyRef.of(request.getContent())
                : ScriptKeyRef.of(request.getKey(), request.getContent());
        ScriptKeyRef saved = ScriptKeyRefContext.getInstance().saveDraft(request.getType(), ref);
        return new ScriptVO(saved.key(), saved.content());
    }

    /**
     * 立即发布草稿（业务对象保存时会自动晋升，这个接口用于「先发布后建对象」的场景）
     *
     * @param key 脚本 key
     * @return 发布结果
     */
    @PostMapping("/{key}/publish")
    public ScriptPublishVO publish(@PathVariable String key) {
        ScriptKeyRefContext context = ScriptKeyRefContext.getInstance();
        if (context.load(key) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "脚本不存在: " + key);
        }
        return new ScriptPublishVO(key, context.promote(key));
    }

    /**
     * 语法校验（编辑器保存前调用，不落库）
     *
     * @param request 校验请求
     * @return 校验结果
     */
    @PostMapping("/compile")
    public ScriptCompileResultVO compile(@RequestBody ScriptCompileRequest request) {
        try {
            scriptExecutor.compile(request.getContent());
            return ScriptCompileResultVO.success();
        } catch (RuntimeException e) {
            return ScriptCompileResultVO.fail(e.getMessage());
        }
    }

    /**
     * 试运行：按元数据声明的绑定类型把 JSON 反序列化成对象后注入脚本
     *
     * @param request 执行请求
     * @return 执行结果
     */
    @PostMapping("/execute")
    public Object execute(@RequestBody ScriptExecuteRequest request) {
        ScriptMetadata metadata = ScriptMetadataContext.getInstance().requireByType(request.getType());
        Map<String, Object> binds = toBinds(metadata, request.getBinds());
        List<Object> args = request.getArgs() == null ? List.of() : request.getArgs();
        return scriptExecutor.invoke(metadata, request.getContent(), binds, args.toArray());
    }

    private Map<String, Object> toBinds(ScriptMetadata metadata, Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, Class<?>> bindTypes = metadata.getBinds();
        Map<String, Object> binds = new LinkedHashMap<>();
        raw.forEach((name, value) -> {
            Class<?> target = bindTypes == null ? null : bindTypes.get(name);
            binds.put(name, target == null || value == null ? value : objectMapper.convertValue(value, target));
        });
        return binds;
    }
}
