package com.codingapi.script.draft;

import com.codingapi.script.context.ScriptKeyRefContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 草稿回收器：按固定间隔清理「一直没被业务对象引用」的过期草稿。
 * <p>
 * 为什么需要它：草稿的价值在于「业务对象还没保存时脚本有地方暂存」，
 * 一旦业务对象最终没建成功，这份草稿就成了没人认领的数据。
 * 用存活时长兜底清理，可以让「新建业务对象」这条流程保持「要么都成、要么都不留痕迹」。
 * <p>
 * 三个设计约束：
 * <ol>
 *     <li>只删草稿。判定条件是「状态为 DRAFT 且 update_time 早于截止时刻」，
 *     正式脚本永远不在这条 DELETE 的范围内；</li>
 *     <li>单线程 + 守护线程：任务只是执行一条 DELETE，不需要并发，
 *     也不应该阻止应用退出；</li>
 *     <li>异常只记日志：清理失败绝不能影响业务，下一次间隔继续尝试。</li>
 * </ol>
 * 不依赖 Spring，方便在非 Spring 环境手工 new 出来用；Spring Boot 场景由
 * {@code ScriptAutoConfiguration} 按 {@code codingapi.script.draft.*} 装配。
 */
public class ScriptDraftCleaner {

    private static final Logger log = LoggerFactory.getLogger(ScriptDraftCleaner.class);

    private final ScriptKeyRefContext context;

    private final long ttlMillis;

    private final long intervalMillis;

    private ScheduledExecutorService executor;

    /**
     * @param context        脚本上下文
     * @param ttlMillis      草稿存活时长（毫秒），{@code <=0} 表示不清理
     * @param intervalMillis 清理间隔（毫秒），小于 1 秒按 1 秒处理
     */
    public ScriptDraftCleaner(ScriptKeyRefContext context, long ttlMillis, long intervalMillis) {
        this.context = context;
        this.ttlMillis = ttlMillis;
        this.intervalMillis = intervalMillis;
    }

    /**
     * 启动定时清理（重复调用幂等）
     */
    public synchronized void start() {
        if (this.executor != null) {
            return;
        }
        if (this.ttlMillis <= 0) {
            log.info("脚本草稿清理已关闭(ttl<=0)");
            return;
        }
        long interval = Math.max(this.intervalMillis, 1000L);
        this.executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "script-draft-cleaner");
            thread.setDaemon(true);
            return thread;
        });
        this.executor.scheduleWithFixedDelay(this::cleanQuietly, interval, interval, TimeUnit.MILLISECONDS);
        log.info("脚本草稿清理已启动, ttl:{}ms, interval:{}ms", this.ttlMillis, interval);
    }

    /**
     * 停止定时清理（重复调用幂等）
     */
    public synchronized void stop() {
        if (this.executor == null) {
            return;
        }
        this.executor.shutdownNow();
        this.executor = null;
    }

    /**
     * 立即执行一次清理
     *
     * @return 删除行数
     */
    public int clean() {
        return this.context.deleteExpiredDrafts(this.ttlMillis);
    }

    private void cleanQuietly() {
        try {
            clean();
        } catch (RuntimeException e) {
            log.warn("脚本草稿清理失败, 将在下个周期重试", e);
        }
    }
}
