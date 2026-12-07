package com.codingapi.script.controller;

import com.codingapi.script.context.GroovyMetadataContext;
import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.controller.pojo.LegacyScriptCompileRequest;
import com.codingapi.script.controller.pojo.LegacyScriptSaveRequest;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.executor.ScriptExecutor;
import com.codingapi.script.schema.GroovyMetadata;
import com.codingapi.springboot.framework.dto.response.Response;
import com.codingapi.springboot.framework.dto.response.SingleResponse;
import lombok.AllArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 旧框架接口兼容层（{@code /api/groovy-script/*}）。
 * <p>
 * 旧客户端只改依赖坐标就能继续工作，无需改 URL、请求体字段名与响应结构：
 * <ul>
 *     <li>响应仍是 {@code {success, errCode, errMessage, data}}，错误也是 <b>HTTP 200</b>
 *     —— 旧框架的 {@code HandlerExceptionResolver} 就是这么返回的，前端靠 {@code success} 判断；</li>
 *     <li>请求体字段仍是 {@code script}，{@code key} 仍是 query 参数；</li>
 *     <li>语义保持不变：{@code /save} 只改已存在脚本的正文，不负责创建；{@code /compile} 先校验再存缓存。</li>
 * </ul>
 * 新功能（草稿、按 type 取元数据、按字段值执行）走 {@code /api/script/*}，两边共用同一套存储与缓存。
 * <p>
 * 关闭方式：{@code codingapi.script.web.legacy-api=false}。
 * <p>
 * 开关写在类上而不是装配类上，是为了让接口层整体走包扫描（见 starter 的
 * {@code ScriptWebAutoConfiguration}）：{@code @Conditional} 对扫描到的组件同样生效，
 * 关掉时这个 Bean 根本不会被注册。
 *
 * @see ScriptController 新接口
 */
@Deprecated
@RestController
@RequestMapping("/api/groovy-script")
@AllArgsConstructor
@ConditionalOnProperty(prefix = "codingapi.script.web", name = "legacy-api",
        havingValue = "true", matchIfMissing = true)
public class GroovyScriptCompatController {

    private final ScriptExecutor scriptExecutor;

    /**
     * 语法校验（不落库）
     *
     * @param request 旧版校验请求
     * @return 成功/失败信封
     */
    @PostMapping("/compile")
    public Response compile(@RequestBody LegacyScriptCompileRequest request) {
        try {
            this.scriptExecutor.compile(request.getScript(), request.isCache());
            return Response.buildSuccess();
        } catch (RuntimeException e) {
            return Response.buildFailure(ScriptErrorCodes.COMPILE_ERROR, "脚本编译异常:" + e.getMessage());
        }
    }

    /**
     * 读取脚本正文
     *
     * @param key 脚本 key
     * @return {@code data} 为脚本正文
     */
    @GetMapping("/getScript")
    public Response getScript(@RequestParam(name = "key") String key) {
        ScriptKeyRef ref = ScriptKeyRefContext.getInstance().load(key);
        if (ref == null) {
            return Response.buildFailure(ScriptErrorCodes.SCRIPT_NULL, "脚本对象不存在");
        }
        return SingleResponse.of(ref.content());
    }

    /**
     * 读取元数据
     * <p>
     * 旧框架的元数据挂在脚本对象上（{@code GroovyScript} 自带 method/returnType），
     * 新框架把它拆到了 {@code @ScriptType} 声明类，因此这里要先由 key 反查 {@code meta_type}。
     * 返回结构保持旧的 {@code GroovyMetadata}（{@code mainMethod}/{@code returnType}/...），前端不用改。
     *
     * @param key 脚本 key
     * @return {@code data} 为元数据
     */
    @GetMapping("/getMetadata")
    public Response getMetadata(@RequestParam(name = "key") String key) {
        ScriptKeyRefContext context = ScriptKeyRefContext.getInstance();
        if (context.load(key) == null) {
            return Response.buildFailure(ScriptErrorCodes.SCRIPT_NULL, "脚本对象不存在");
        }
        String type = context.metaTypeOf(key);
        if (type == null || type.isBlank()) {
            return Response.buildFailure(ScriptErrorCodes.METADATA_NULL,
                    "脚本未声明元数据类型(type)，请在字段上补充 @GroovyScript(type)");
        }
        GroovyMetadata schema = GroovyMetadataContext.getInstance().getByType(type);
        if (schema == null) {
            schema = fallbackMetadata(type);
        }
        if (schema == null) {
            return Response.buildFailure(ScriptErrorCodes.METADATA_NULL, "脚本元数据不存在: " + type);
        }
        return SingleResponse.of(schema);
    }

    /**
     * 保存脚本正文
     * <p>
     * 与旧接口一致：key 必填、只改已存在脚本、保存前先编译校验。
     * 状态保持不变（草稿仍是草稿，正式仍是正式），所以升级期间旧编辑器的保存不会把草稿发布出去。
     *
     * @param request 旧版保存请求
     * @return 成功/失败信封
     */
    @PostMapping("/save")
    public Response save(@RequestBody LegacyScriptSaveRequest request) {
        String key = request.getKey();
        if (key == null || key.isBlank()) {
            return Response.buildFailure(ScriptErrorCodes.KEY_NULL, "脚本key不能为空");
        }
        try {
            this.scriptExecutor.compile(request.getScript(), true);
        } catch (RuntimeException e) {
            return Response.buildFailure(ScriptErrorCodes.COMPILE_ERROR, "脚本编译异常:" + e.getMessage());
        }
        boolean updated = ScriptKeyRefContext.getInstance()
                .update(null, ScriptKeyRef.of(key, request.getScript()));
        if (!updated) {
            return Response.buildFailure(ScriptErrorCodes.SCRIPT_NULL, "脚本对象不存在");
        }
        return Response.buildSuccess();
    }

    /**
     * 没有编辑器 schema 时，退化成只带主函数与返回类型的元数据（与旧结构同形）
     */
    private GroovyMetadata fallbackMetadata(String type) {
        ScriptMetadata metadata = ScriptMetadataContext.getInstance().getByType(type);
        if (metadata == null) {
            return null;
        }
        return new GroovyMetadata(metadata.getMethod(),
                metadata.getReturnType() == null ? null : metadata.getReturnType().getSimpleName(),
                metadata.getDescription());
    }
}
