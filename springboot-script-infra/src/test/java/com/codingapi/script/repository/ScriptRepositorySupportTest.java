package com.codingapi.script.repository;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.domain.ScriptKeyRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 业务仓储适配基类：拦截器关闭或非 JPA 场景下的手工入口
 */
public class ScriptRepositorySupportTest {

    static class ContentEntity {
        @GroovyScript(type = "order", mode = ScriptMode.REF)
        private ScriptKeyRef script;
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

    private static class Support extends ScriptRepositorySupport {
    }

    private final Support support = new Support();

    private MemoryRepository repository;

    @BeforeEach
    public void setUp() {
        this.repository = new MemoryRepository();
        ScriptKeyRefContext.getInstance().clearCache();
        ScriptKeyRefContext.getInstance().register(this.repository);
    }

    @AfterEach
    public void tearDown() {
        ScriptKeyRefContext.getInstance().clearCache();
    }

    @Test
    public void shouldPersistScriptsAndBackfillKey() {
        ContentEntity entity = new ContentEntity();
        entity.script = ScriptKeyRef.of("println 1");

        this.support.persistScripts(entity);

        Assertions.assertNotNull(entity.script.key(), "脚本 key 要回填到实体上");
        Assertions.assertEquals("println 1", this.repository.getByKey(entity.script.key()).content());
    }

    @Test
    public void shouldDeleteScripts() {
        ContentEntity entity = new ContentEntity();
        entity.script = ScriptKeyRef.of("println 1");
        this.support.persistScripts(entity);
        String key = entity.script.key();

        this.support.deleteScripts(entity);

        Assertions.assertNull(this.repository.getByKey(key));
    }
}
