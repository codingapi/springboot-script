package com.codingapi.script.store;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.context.ScriptKeyGeneratorContext;
import com.codingapi.script.context.ScriptKeyRefContext;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.repository.ScriptKeyRefRepository;
import com.codingapi.script.repository.ScriptRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 批量存储：REF-only 约束、批量 save/replace/delete、sync 差异删除
 */
public class GroovyScriptBatchStoreTest {

    static class Document {
        @GroovyScript(type = "doc", mode = ScriptMode.REF)
        ScriptKeyRef script;

        @GroovyScript(type = "docSecond", mode = ScriptMode.REF)
        ScriptKeyRef second;

        List<Block> blocks;

        Block block;
    }

    static class Block {
        @GroovyScript(type = "block", mode = ScriptMode.REF)
        ScriptKeyRef note;
    }

    static class KeyDocument {
        @GroovyScript(type = "legacy", mode = ScriptMode.KEY)
        String script;
    }

    static class ContentDocument {
        @GroovyScript(type = "content", mode = ScriptMode.CONTENT)
        String script;
    }

    static class DuplicateDocument {
        @GroovyScript(type = "first", mode = ScriptMode.REF)
        ScriptKeyRef first;

        @GroovyScript(type = "second", mode = ScriptMode.REF)
        ScriptKeyRef second;
    }

    private ScriptKeyRefRepository repository;

    private final AtomicInteger sequence = new AtomicInteger();

    private ScriptKeyRefContext context() {
        return ScriptKeyRefContext.getInstance();
    }

    @BeforeEach
    public void setUp() {
        this.repository = mock(ScriptKeyRefRepository.class);
        this.sequence.set(100);
        context().clearCache();
        context().register(this.repository);
        ScriptKeyGeneratorContext.getInstance().setScriptKeyGenerator(type -> "k" + this.sequence.incrementAndGet());
    }

    @AfterEach
    public void tearDown() {
        context().clearCache();
        ScriptKeyGeneratorContext.getInstance().setScriptKeyGenerator(
                type -> UUID.randomUUID().toString().replace("-", ""));
    }

    @SuppressWarnings("unchecked")
    private Collection<ScriptRecord> captureSaveAll() {
        ArgumentCaptor<Collection<ScriptRecord>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(this.repository).saveAll(captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private Collection<String> captureDeleteAll() {
        ArgumentCaptor<Collection<String>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(this.repository).deleteAll(captor.capture());
        return captor.getValue();
    }

    private Document document(String content) {
        Document document = new Document();
        document.script = ScriptKeyRef.of(content);
        return document;
    }

    @Test
    public void save_shouldBatchAllRefsAndBindGeneratedKeys() {
        Document document = document("println 'doc'");
        document.second = ScriptKeyRef.of("println 'second'");
        Block first = new Block();
        first.note = ScriptKeyRef.of("println 'first'");
        Block second = new Block();
        second.note = ScriptKeyRef.of("println 'second'");
        document.blocks = List.of(first, second);

        Document returned = GroovyScriptBatchStore.on(document).save();

        Assertions.assertSame(document, returned);
        Set<String> keys = new LinkedHashSet<>();
        keys.add(document.script.key());
        keys.add(document.second.key());
        keys.add(first.note.key());
        keys.add(second.note.key());
        Assertions.assertFalse(keys.contains(null), "所有新脚本都应回填 key");
        Assertions.assertEquals(4, keys.size(), "每个槽位独立 key");

        Collection<ScriptRecord> records = captureSaveAll();
        Assertions.assertEquals(4, records.size());
        Assertions.assertTrue(records.stream().anyMatch(record -> "doc".equals(record.metaType())));
        Assertions.assertTrue(records.stream().anyMatch(record -> "docSecond".equals(record.metaType())));
        Assertions.assertEquals(2, records.stream().filter(record -> "block".equals(record.metaType())).count());
    }

    @Test
    public void saveAll_shouldHandleCollection() {
        List<Document> documents = List.of(document("a"), document("b"));

        Collection<Document> returned = GroovyScriptBatchStore.saveAll(documents);

        Assertions.assertSame(documents, returned);
        Assertions.assertTrue(documents.stream().allMatch(item -> item.script.key() != null));
        Assertions.assertEquals(2, captureSaveAll().size());
    }

    @Test
    public void save_shouldDedupeSameRefObject() {
        Document document = new Document();
        document.script = ScriptKeyRef.of("same");
        document.second = document.script;

        GroovyScriptBatchStore.on(document).save();

        Assertions.assertEquals(1, captureSaveAll().size());
    }

    @Test
    public void save_shouldFailOnSameKeyWithDifferentContent() {
        DuplicateDocument document = new DuplicateDocument();
        document.first = ScriptKeyRef.of("k1", "a");
        document.second = ScriptKeyRef.of("k1", "b");

        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> GroovyScriptBatchStore.on(document).save());

        Assertions.assertTrue(exception.getMessage().contains("不同正文"));
        verify(this.repository, never()).saveAll(any());
    }

    @Test
    public void save_shouldFailFastOnKeyAndContentFieldsEvenWhenNull() {
        IllegalStateException keyException = Assertions.assertThrows(IllegalStateException.class,
                () -> GroovyScriptBatchStore.on(new KeyDocument()).save());
        Assertions.assertTrue(keyException.getMessage().contains("REF 模式"));

        IllegalStateException contentException = Assertions.assertThrows(IllegalStateException.class,
                () -> GroovyScriptBatchStore.on(new ContentDocument()).save());
        Assertions.assertTrue(contentException.getMessage().contains("REF 模式"));

        verify(this.repository, never()).saveAll(any());
    }

    @Test
    public void replace_shouldRequirePersistedKeys() {
        Document document = document("new");

        IllegalArgumentException exception = Assertions.assertThrows(IllegalArgumentException.class,
                () -> GroovyScriptBatchStore.on(document).replace());

        Assertions.assertTrue(exception.getMessage().contains("key"));
        verify(this.repository, never()).updateContentAll(any());
    }

    @Test
    public void replace_shouldFailWhenAnyKeyMissing() {
        Document document = new Document();
        document.script = ScriptKeyRef.of("k1", "a");
        document.second = ScriptKeyRef.of("k2", "b");
        when(this.repository.findExistingKeys(anyCollection())).thenReturn(Set.of("k1"));

        IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                () -> GroovyScriptBatchStore.on(document).replace());

        Assertions.assertTrue(exception.getMessage().contains("k2"));
        verify(this.repository, never()).updateContentAll(any());
    }

    @Test
    public void replace_shouldUpdateExistingContentWithoutChangingKey() {
        Document document = new Document();
        document.script = ScriptKeyRef.of("k1", "new");
        when(this.repository.findExistingKeys(anyCollection())).thenReturn(Set.of("k1"));

        Document returned = GroovyScriptBatchStore.on(document).replace();

        Assertions.assertSame(document, returned);
        Assertions.assertEquals("k1", document.script.key());
        Assertions.assertEquals("new", document.script.content());
        verify(this.repository).updateContentAll(anyCollection());
        verify(this.repository, never()).saveAll(any());
    }

    @Test
    public void delete_shouldDeleteOnlyPersistedKeys() {
        Document document = new Document();
        document.script = ScriptKeyRef.of("k1", "a");
        document.second = ScriptKeyRef.of("new");
        Block block = new Block();
        block.note = ScriptKeyRef.of("k2", "b");
        document.block = block;
        when(this.repository.deleteAll(anyCollection())).thenReturn(2);

        int deleted = GroovyScriptBatchStore.on(document).delete();

        Assertions.assertEquals(2, deleted);
        Set<String> keys = new LinkedHashSet<>(captureDeleteAll());
        Assertions.assertEquals(Set.of("k1", "k2"), keys);
    }

    @Test
    public void sync_shouldSaveCurrentAndDeleteRemovedKeys() {
        Document previous = new Document();
        previous.script = ScriptKeyRef.of("k1", "old");
        previous.second = ScriptKeyRef.of("k2", "removed");

        Document current = new Document();
        current.script = ScriptKeyRef.of("k1", "new");
        current.second = ScriptKeyRef.of("fresh");

        Document returned = GroovyScriptBatchStore.on(current).sync(previous);

        Assertions.assertSame(current, returned);
        Assertions.assertNotNull(current.second.key());
        Set<String> currentKeys = new LinkedHashSet<>(captureSaveAll().stream()
                .map(record -> record.ref().key()).toList());
        Assertions.assertTrue(currentKeys.contains("k1"));
        Assertions.assertTrue(currentKeys.contains(current.second.key()));
        Assertions.assertEquals(Set.of("k2"), new LinkedHashSet<>(captureDeleteAll()));
    }

    @Test
    public void sync_shouldKeepKeyPresentInBothGraphs() {
        Document previous = new Document();
        previous.script = ScriptKeyRef.of("k1", "old");

        Document current = new Document();
        current.script = ScriptKeyRef.of("k1", "new");

        GroovyScriptBatchStore.on(current).sync(previous);

        verify(this.repository, never()).deleteAll(any());
    }

    @Test
    public void sync_shouldFallbackToSaveWhenPreviousIsNull() {
        Document current = document("a");

        GroovyScriptBatchStore.on(current).sync(null);

        Assertions.assertNotNull(current.script.key());
        Assertions.assertEquals(1, captureSaveAll().size());
        verify(this.repository, never()).deleteAll(any());
    }

    @Test
    public void deleteByKeys_shouldDelegateToContext() {
        when(this.repository.deleteAll(anyCollection())).thenReturn(2);

        int deleted = GroovyScriptBatchStore.deleteByKeys(List.of("k1", "k1", " ", "k2"));

        Assertions.assertEquals(2, deleted);
        Assertions.assertEquals(Set.of("k1", "k2"), new LinkedHashSet<>(captureDeleteAll()));
    }
}