package com.codingapi.script.context;

import com.codingapi.script.cache.ScriptCacheSynchronizer;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.repository.ScriptKeyRefRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 读路径缓存 + 写路径失效：命中缓存不查库，写入后必须失效并可广播
 */
public class ScriptKeyRefContextCacheTest {

    private CountingRepository repository;

    private final List<String> broadcasts = new ArrayList<>();

    private ScriptKeyRefContext context() {
        return ScriptKeyRefContext.getInstance();
    }

    @BeforeEach
    public void setUp() {
        this.repository = new CountingRepository();
        this.broadcasts.clear();
        context().clearCache();
        context().register(this.repository);
        context().registerSynchronizer(this.broadcasts::add);
    }

    @AfterEach
    public void tearDown() {
        context().clearCache();
    }

    @Test
    public void shouldHitCacheOnSecondLoad() {
        this.repository.rows.put("k1", "println 1");

        ScriptKeyRef first = context().load("k1");
        ScriptKeyRef second = context().load("k1");

        Assertions.assertEquals("println 1", first.content());
        Assertions.assertEquals("println 1", second.content());
        Assertions.assertEquals(1, this.repository.reads);
        Assertions.assertEquals(1, context().cacheSize());
    }

    @Test
    public void shouldInvalidateAfterSave() {
        this.repository.rows.put("k1", "old");
        context().load("k1");

        context().save("order", ScriptKeyRef.of("k1", "new"));

        Assertions.assertEquals(0, context().cacheSize());
        Assertions.assertEquals(List.of("k1"), this.broadcasts);
        Assertions.assertEquals("new", context().load("k1").content());
        Assertions.assertEquals(2, this.repository.reads);
    }

    @Test
    public void shouldInvalidateAfterDelete() {
        this.repository.rows.put("k1", "println 1");
        context().load("k1");

        context().delete("k1");

        Assertions.assertEquals(0, context().cacheSize());
        Assertions.assertEquals(List.of("k1"), this.broadcasts);
        Assertions.assertNull(context().load("k1"));
    }

    /**
     * 其它实例改完正文后通知本实例失效，本实例必须读到新内容
     */
    @Test
    public void shouldReloadAfterRemoteInvalidate() {
        this.repository.rows.put("k1", "old");
        Assertions.assertEquals("old", context().load("k1").content());

        this.repository.rows.put("k1", "new");
        context().invalidate("k1");

        Assertions.assertEquals("new", context().load("k1").content());
        Assertions.assertEquals(2, this.repository.reads);
    }

    /**
     * 广播失败不能影响写脚本本身
     */
    @Test
    public void shouldNotBreakSaveWhenBroadcastFails() {
        context().registerSynchronizer(key -> {
            throw new IllegalStateException("mq down");
        });

        Assertions.assertDoesNotThrow(() -> context().save("order", ScriptKeyRef.of("k2", "println 2")));
        Assertions.assertEquals("println 2", context().load("k2").content());
    }

    /**
     * 计数仓储：用于断言缓存是否真的避免了查库
     */
    static class CountingRepository implements ScriptKeyRefRepository {

        private final Map<String, String> rows = new LinkedHashMap<>();

        private int reads;

        @Override
        public void save(String metaType, ScriptKeyRef ref) {
            this.rows.put(ref.key(), ref.content());
        }

        @Override
        public void saveDraft(String metaType, ScriptKeyRef ref) {
            save(metaType, ref);
        }

        @Override
        public boolean updateContent(String metaType, ScriptKeyRef ref) {
            if (!this.rows.containsKey(ref.key())) {
                return false;
            }
            this.rows.put(ref.key(), ref.content());
            return true;
        }

        @Override
        public String getMetaType(String key) {
            return null;
        }

        @Override
        public boolean markReady(String key) {
            return false;
        }

        @Override
        public int deleteDraftsBefore(long time) {
            return 0;
        }

        @Override
        public ScriptKeyRef getByKey(String key) {
            this.reads++;
            String content = this.rows.get(key);
            return content == null ? null : ScriptKeyRef.of(key, content);
        }

        @Override
        public void delete(String key) {
            this.rows.remove(key);
        }
    }
}
