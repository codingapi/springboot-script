package com.codingapi.script.controller;

import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.controller.pojo.ScriptCompileRequest;
import com.codingapi.script.controller.pojo.ScriptExecuteRequest;
import com.codingapi.script.controller.pojo.ScriptPublishVO;
import com.codingapi.script.controller.pojo.ScriptSaveRequest;
import com.codingapi.script.controller.pojo.ScriptVO;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.executor.ScriptExecutor;
import com.codingapi.springboot.framework.dto.response.Response;
import com.codingapi.springboot.framework.dto.response.SingleResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
 * <p>
 * 响应体统一使用 {@code com.codingapi.springboot.framework.dto.response} 的信封，
 * 与旧接口 {@code /api/groovy-script/*} 完全一致：{@code {success, errCode, errMessage, data}}，
 * 失败也是 <b>HTTP 200</b>（前端靠 {@code success} 判断，不靠状态码）。具体信封按语义选：
 * <ul>
 *     <li>有返回体 → {@link SingleResponse}，{@code data} 是对象；</li>
 *     <li>无返回体（编译校验）→ {@link Response}，不塞一个空的 {@code data}；</li>
 *     <li>列表 → {@code MultiResponse}，见 {@link ScriptMetadataController}。</li>
 * </ul>
 *
 * @see ScriptErrorCodes 错误码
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
     * @return {@code data} 为 key 与正文
     */
    @GetMapping("/{key}")
    public Response get(@PathVariable String key) {
        ScriptKeyRef ref = ScriptKeyRefContext.getInstance().load(key);
        if (ref == null) {
            return Response.buildFailure(ScriptErrorCodes.SCRIPT_NULL, "脚本对象不存在:" + key);
        }
        return SingleResponse.of(new ScriptVO(ref.key(), ref.content()));
    }

    /**
     * 保存脚本：不带 key 新建（框架生成 key），带 key 覆盖正文
     *
     * @param request 保存请求
     * @return {@code data} 为保存后的 key 与正文
     */
    @PostMapping
    public Response save(@RequestBody ScriptSaveRequest request) {
        ScriptKeyRef ref = request.getKey() == null || request.getKey().isBlank()
                ? ScriptKeyRef.of(request.getContent())
                : ScriptKeyRef.of(request.getKey(), request.getContent());
        ScriptKeyRef saved = ScriptKeyRefContext.getInstance().save(request.getType(), ref);
        return SingleResponse.of(new ScriptVO(saved.key(), saved.content()));
    }

    /**
     * 保存草稿：用于「业务对象还没保存、脚本需要先暂存」的场景。
     * <p>
     * 草稿与正式脚本共用 key 空间，key 在创建时就固定；业务对象一旦引用该 key 就自动晋升，
     * 一直没人引用的草稿按 {@code codingapi.script.draft.ttl} 自动清理。
     *
     * @param request 保存请求（key 为空表示新草稿）
     * @return {@code data} 为保存后的 key 与正文
     */
    @PostMapping("/draft")
    public Response saveDraft(@RequestBody ScriptSaveRequest request) {
        ScriptKeyRef ref = request.getKey() == null || request.getKey().isBlank()
                ? ScriptKeyRef.of(request.getContent())
                : ScriptKeyRef.of(request.getKey(), request.getContent());
        ScriptKeyRef saved = ScriptKeyRefContext.getInstance().saveDraft(request.getType(), ref);
        return SingleResponse.of(new ScriptVO(saved.key(), saved.content()));
    }

    /**
     * 立即发布草稿（业务对象保存时会自动晋升，这个接口用于「先发布后建对象」的场景）
     *
     * @param key 脚本 key
     * @return {@code data} 为发布结果；重复发布不报错，{@code promoted=false}
     */
    @PostMapping("/{key}/publish")
    public Response publish(@PathVariable String key) {
        ScriptKeyRefContext context = ScriptKeyRefContext.getInstance();
        if (context.load(key) == null) {
            return Response.buildFailure(ScriptErrorCodes.SCRIPT_NULL, "脚本对象不存在:" + key);
        }
        return SingleResponse.of(new ScriptPublishVO(key, context.promote(key)));
    }

    /**
     * 语法校验（编辑器保存前调用，不落库）
     * <p>
     * 没有 {@code data}：通过即 {@code success=true}；不通过即
     * {@code success=false + errCode=script.compile.error}，原因在 {@code errMessage}。
     * 这是 {@link Response} 而不是 {@link SingleResponse} 的用法。
     *
     * @param request 校验请求
     * @return 成功/失败信封
     */
    @PostMapping("/compile")
    public Response compile(@RequestBody ScriptCompileRequest request) {
        try {
            scriptExecutor.compile(request.getContent());
            return Response.buildSuccess();
        } catch (RuntimeException e) {
            return Response.buildFailure(ScriptErrorCodes.COMPILE_ERROR, "脚本编译异常:" + e.getMessage());
        }
    }

    /**
     * 试运行：按元数据声明的绑定类型把 JSON 反序列化成对象后注入脚本
     *
     * @param request 执行请求
     * @return {@code data} 为脚本返回值
     */
    @PostMapping("/execute")
    public Response execute(@RequestBody ScriptExecuteRequest request) {
        ScriptMetadata metadata = ScriptMetadataContext.getInstance().requireByType(request.getType());
        Map<String, Object> binds = toBinds(metadata, request.getBinds());
        List<Object> args = request.getArgs() == null ? List.of() : request.getArgs();
        return SingleResponse.of(scriptExecutor.invoke(metadata, request.getContent(), binds, args.toArray()));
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
