package com.codingapi.script.convert;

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
 * CONTENT 模式的转换器只负责读方向：列里是 key，字段上要变成正文
 */
public class ScriptContentConverterTest {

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

    private final ScriptContentConverter converter = new ScriptContentConverter();

    private final MemoryRepository repository = new MemoryRepository();

    @BeforeEach
    public void setUp() {
        ScriptKeyRefContext.getInstance().register(this.repository);
        ScriptKeyRefContext.getInstance().clearCache();
        this.repository.save("order", ScriptKeyRef.of("k-1", "println 1"));
    }

    @AfterEach
    public void tearDown() {
        ScriptKeyRefContext.getInstance().clearCache();
    }

    @Test
    public void read_shouldConvertKeyToContent() {
        Assertions.assertEquals("println 1", this.converter.convertToEntityAttribute("k-1"));
    }

    @Test
    public void read_shouldReturnNullForNullColumn() {
        Assertions.assertNull(this.converter.convertToEntityAttribute(null));
    }

    @Test
    public void read_shouldDegradeToEmptyContentWhenScriptMissing() {
        Assertions.assertEquals("", this.converter.convertToEntityAttribute("missing-key"));
    }

    /**
     * 写方向不做任何事：落库的 key 由拦截器回写 state，转换器只负责读
     */
    @Test
    public void write_shouldPassThrough() {
        Assertions.assertEquals("println 1", this.converter.convertToDatabaseColumn("println 1"));
        Assertions.assertNull(this.converter.convertToDatabaseColumn(null));
    }
}
