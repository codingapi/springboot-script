package com.codingapi.script.executor;

import com.codingapi.script.context.GroovyScriptEngineContext;
import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.context.ScriptMetadataContext;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.domain.ScriptMetadata;
import com.codingapi.script.mode.TransactionMode;
import java.util.Map;

/**
 * 脚本执行器：把「元数据（方法名/返回类型）」与「正文」合成一次调用。
 * <p>
 * 三条约定：
 * <ol>
 *     <li>元数据必须存在 —— 缺 type 声明时直接抛异常，而不是拿着 null 方法名去调脚本，
 *     否则错误会以 Groovy 反射异常的形式散落到业务里；</li>
 *     <li>正文为空视为失效（key 悬空时 {@code load} 会降级成空正文），抛明确异常；</li>
 *     <li>元数据未声明 method 时退化为 {@code run}（整段脚本当作主体执行），
 *     兼容「脚本就是一段流程而不暴露函数」的写法。</li>
 * </ol>
 * 编译缓存按正文 SHA256 索引（{@link GroovyScriptEngineContext}），正文不变不会重复编译。
 */
public class ScriptExecutor implements ScriptGateway {

    private final GroovyScriptEngineContext engineContext;

    public ScriptExecutor() {
        this(GroovyScriptEngineContext.getInstance());
    }

    public ScriptExecutor(GroovyScriptEngineContext engineContext) {
        this.engineContext = engineContext;
    }

    @Override
    public <T> T invoke(String metaType, ScriptKeyRef ref, Map<String, Object> binds, Object... args) {
        if (ref == null) {
            return null;
        }
        return invoke(metaType, ref.content(), binds, args);
    }

    @Override
    public <T> T invoke(String metaType, String content, Map<String, Object> binds, Object... args) {
        ScriptMetadata metadata = ScriptMetadataContext.getInstance().requireByType(metaType);
        return invoke(metadata, content, TransactionMode.DEFAULT, binds, args);
    }

    /**
     * 按 key 执行：正文由框架取回（走缓存），业务侧只持有 key。
     * <p>
     * key 非空但库里查不到时抛异常而不是返回 null —— 这是「脚本丢了」而不是「没配脚本」，
     * 静默返回 null 会让调用方拿到莫名其妙的空结果。
     */
    @Override
    public <T> T invokeKey(String metaType, String key, Map<String, Object> binds, Object... args) {
        if (key == null || key.isBlank()) {
            return null;
        }
        ScriptKeyRef ref = ScriptKeyRefContext.getInstance().load(key);
        if (ref == null) {
            throw new IllegalStateException("脚本不存在, key:" + key + ", type:" + metaType
                    + "; 请确认脚本已保存, 或关闭 codingapi.script.key-strict 后按引用处理");
        }
        return invoke(metaType, ref, binds, args);
    }

    /**
     * 按已知元数据执行（元数据已在手边时省一次查找）
     *
     * @param metadata  元数据
     * @param content   脚本正文
     * @param binds     绑定数据
     * @param args      主函数参数
     * @return 执行结果
     */
    public <T> T invoke(ScriptMetadata metadata, String content, Map<String, Object> binds, Object... args) {
        return invoke(metadata, content, TransactionMode.DEFAULT, binds, args);
    }

    /**
     * 按已知元数据 + 指定事务模式执行
     *
     * @param metadata        元数据
     * @param content         脚本正文
     * @param transactionMode 事务模式
     * @param binds           绑定数据
     * @param args            主函数参数
     * @return 执行结果
     */
    @SuppressWarnings("unchecked")
    public <T> T invoke(ScriptMetadata metadata, String content, TransactionMode transactionMode,
                        Map<String, Object> binds, Object... args) {
        if (metadata == null) {
            throw new IllegalArgumentException("脚本元数据不能为空");
        }
        String script = requireContent(content, metadata.getType());
        String method = metadata.getMethod();
        if (method == null || method.isBlank()) {
            return (T) engineContext.run(script, metadata.getReturnType(), transactionMode, binds);
        }
        return (T) engineContext.invoke(method, script, metadata.getReturnType(), transactionMode, binds, args);
    }

    @Override
    public <T> T run(String content, Map<String, Object> binds) {
        return run(content, TransactionMode.DEFAULT, binds);
    }

    /**
     * 直接运行脚本
     *
     * @param content         脚本正文
     * @param transactionMode 事务模式
     * @param binds           绑定数据
     * @return 执行结果
     */
    @SuppressWarnings("unchecked")
    public <T> T run(String content, TransactionMode transactionMode, Map<String, Object> binds) {
        String script = requireContent(content, null);
        return (T) engineContext.run(script, null, transactionMode, binds);
    }

    /**
     * 预编译（编辑器保存前校验语法，或启动时预热）
     *
     * @param content 脚本正文
     */
    public void compile(String content) {
        compile(content, false);
    }

    /**
     * 预编译
     *
     * @param content 脚本正文
     * @param cache   true 时把编译结果放进按正文 SHA256 索引的缓存（预热场景）
     */
    public void compile(String content, boolean cache) {
        engineContext.compile(requireContent(content, null), cache);
    }

    private String requireContent(String content, String metaType) {
        if (content == null || content.isBlank()) {
            throw new IllegalStateException("脚本正文为空, type:" + metaType
                    + "; 请确认脚本已保存, 或脚本 key 是否已失效");
        }
        return content;
    }
}
