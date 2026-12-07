package com.codingapi.script.listener;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.repository.ScriptKeyRefRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 实体生命周期钩子：含脚本字段的实体才处理，删除失败必须回滚业务删除
 */
public class ScriptEntityInterceptorTest {

    /**
     * CONTENT 模式：脚本正文挂在实体字段上
     */
    static class ContentEntity {
        @GroovyScript(type = "order")
        private ScriptKeyRef script;
    }

    /**
     * 没有任何脚本字段的实体，拦截器应当直接跳过
     */
    static class PlainEntity {
        private String name;
    }

    private static class MemoryRepository implements ScriptKeyRefRepository {

        private final Map<String, String> rows = new LinkedHashMap<>();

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
            String content = this.rows.get(key);
            return content == null ? null : ScriptKeyRef.of(key, content);
        }

        @Override
        public void delete(String key) {
            this.rows.remove(key);
        }
    }

    private static class FailingRepository extends MemoryRepository {
        @Override
        public void delete(String key) {
            throw new IllegalStateException("db down");
        }
    }

    private final ScriptEntityInterceptor interceptor = new ScriptEntityInterceptor();

    @BeforeEach
    public void setUp() {
        ScriptKeyRefContext.getInstance().clearCache();
    }

    @AfterEach
    public void tearDown() {
        ScriptKeyRefContext.getInstance().clearCache();
    }

    @Test
    public void shouldPersistScriptsOnSave() {
        ScriptKeyRefContext.getInstance().register(new MemoryRepository());
        ContentEntity entity = new ContentEntity();
        entity.script = ScriptKeyRef.of("println 1");

        boolean modified = this.interceptor.onSave(entity, (Object) 1L, new Object[0], new String[0], null);

        Assertions.assertFalse(modified, "拦截器不改实体状态");
        Assertions.assertNotNull(entity.script.key(), "脚本 key 要回填到实体上");
    }

    @Test
    public void shouldPersistScriptsOnFlushDirty() {
        ScriptKeyRefContext.getInstance().register(new MemoryRepository());
        ContentEntity entity = new ContentEntity();
        entity.script = ScriptKeyRef.of("println 1");

        boolean modified = this.interceptor.onFlushDirty(entity, (Object) 1L, new Object[0], new Object[0],
                new String[0], null);

        Assertions.assertFalse(modified);
        Assertions.assertNotNull(entity.script.key());
    }

    @Test
    public void shouldSkipEntityWithoutScriptField() {
        ScriptKeyRefContext.getInstance().register(new MemoryRepository());

        Assertions.assertFalse(this.interceptor.onSave(new PlainEntity(), (Object) 1L,
                new Object[0], new String[0], null));
        Assertions.assertDoesNotThrow(() -> this.interceptor.onDelete(new PlainEntity(), (Object) 1L,
                new Object[0], new String[0], null));
    }

    @Test
    public void shouldDeleteScriptsOnDelete() {
        MemoryRepository repository = new MemoryRepository();
        ScriptKeyRefContext.getInstance().register(repository);
        ContentEntity entity = new ContentEntity();
        entity.script = ScriptKeyRef.of("println 1");
        this.interceptor.onSave(entity, (Object) 1L, new Object[0], new String[0], null);
        String key = entity.script.key();

        this.interceptor.onDelete(entity, (Object) 1L, new Object[0], new String[0], null);

        Assertions.assertNull(repository.getByKey(key), "业务行删除时脚本要一起清掉");
    }

    /**
     * 脚本清理失败必须让业务删除一起回滚，否则会留下无主脚本
     */
    @Test
    public void shouldPropagateWhenScriptCleanupFails() {
        ScriptKeyRefContext.getInstance().register(new FailingRepository());
        ContentEntity entity = new ContentEntity();
        entity.script = ScriptKeyRef.of("k1", "println 1");

        Assertions.assertThrows(IllegalStateException.class,
                () -> this.interceptor.onDelete(entity, (Object) 1L, new Object[0], new String[0], null));
    }

    /**
     * 两套重载（Object / Serializable）行为必须一致 —— 漏覆写 Serializable 那套会静默失效
     */
    @Test
    public void shouldPersistScriptsOnBothOverloads() {
        ScriptKeyRefContext.getInstance().register(new MemoryRepository());
        ContentEntity byObject = new ContentEntity();
        byObject.script = ScriptKeyRef.of("println 1");
        ContentEntity bySerializable = new ContentEntity();
        bySerializable.script = ScriptKeyRef.of("println 2");

        this.interceptor.onSave(byObject, (Object) 1L, new Object[0], new String[0], null);
        this.interceptor.onSave(bySerializable, (java.io.Serializable) 1L, new Object[0], new String[0], null);

        Assertions.assertNotNull(byObject.script.key());
        Assertions.assertNotNull(bySerializable.script.key(), "Serializable 重载同样要回填 key");
    }

    @Test
    public void shouldDeleteScriptsOnSerializableOverload() {
        MemoryRepository repository = new MemoryRepository();
        ScriptKeyRefContext.getInstance().register(repository);
        ContentEntity entity = new ContentEntity();
        entity.script = ScriptKeyRef.of("println 1");
        this.interceptor.onSave(entity, (Object) 1L, new Object[0], new String[0], null);
        String key = entity.script.key();

        this.interceptor.onDelete(entity, (java.io.Serializable) 1L, new Object[0], new String[0], null);

        Assertions.assertNull(repository.getByKey(key));
    }

    @Test
    public void shouldTolerateNullEntity() {
        ScriptKeyRefContext.getInstance().register(new MemoryRepository());

        Assertions.assertDoesNotThrow(() -> this.interceptor.onSave(null, (Object) 1L,
                new Object[0], new String[0], null));
        Assertions.assertDoesNotThrow(() -> this.interceptor.onDelete(null, (Object) 1L,
                new Object[0], new String[0], null));
    }
}
