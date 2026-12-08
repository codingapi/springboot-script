package com.codingapi.script.repository;

import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.domain.ScriptStatus;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.RowMapper;

import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 脚本表 JDBC 实现：upsert 语义、草稿状态保持、并发插入回退
 */
public class ScriptKeyRefRepositoryImplTest {

    private static final String INSERT =
            "insert into t_script_key (id, meta_type, content, update_time, status) values (?, ?, ?, ?, ?)";

    private static final String UPSERT_UPDATE =
            "update t_script_key set content = ?, meta_type = coalesce(?, meta_type), update_time = ?,"
                    + " status = ? where id = ?";

    private static final String UPDATE_CONTENT =
            "update t_script_key set content = ?, meta_type = coalesce(?, meta_type), update_time = ? where id = ?";

    private final JdbcOperations jdbc = mock(JdbcOperations.class);

    private final ScriptKeyRefRepositoryImpl repository = new ScriptKeyRefRepositoryImpl(this.jdbc);

    private ScriptKeyRef ref(String key, String content) {
        return ScriptKeyRef.of(key, content);
    }

    @Test
    public void shouldUpdateExistingRowOnSave() {
        when(this.jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        this.repository.save("order", ref("k1", "println 1"));

        verify(this.jdbc, never()).update(eq(INSERT), any(Object[].class));
    }

    @Test
    public void shouldInsertWhenUpdateMisses() {
        when(this.jdbc.update(anyString(), any(Object[].class))).thenReturn(0);

        this.repository.save("order", ref("k1", "println 1"));

        verify(this.jdbc, times(1)).update(eq(INSERT), any(Object[].class));
    }

    @Test
    public void shouldFallbackToUpdateWhenInsertConflicts() {
        when(this.jdbc.update(anyString(), any(Object[].class)))
                .thenReturn(0)
                .thenThrow(new DuplicateKeyException("dup"))
                .thenReturn(1);

        this.repository.save("order", ref("k1", "println 1"));

        verify(this.jdbc, times(2)).update(eq(UPSERT_UPDATE), any(Object[].class));
    }

    @Test
    public void shouldOnlyOverwriteContentWhenSavingDraftOverExistingRow() {
        when(this.jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        this.repository.saveDraft("order", ref("k1", "println 1"));

        verify(this.jdbc, never()).update(eq(INSERT), any(Object[].class));
    }

    @Test
    public void shouldInsertDraftWhenRowMissing() {
        when(this.jdbc.update(anyString(), any(Object[].class))).thenReturn(0);

        this.repository.saveDraft("order", ref("k1", "println 1"));

        verify(this.jdbc, times(1)).update(eq(INSERT),
                eq("k1"), eq("order"), eq("println 1"), any(Long.class), eq(ScriptStatus.DRAFT.name()));
    }

    @Test
    public void shouldFallbackToUpdateContentWhenDraftInsertConflicts() {
        when(this.jdbc.update(anyString(), any(Object[].class)))
                .thenReturn(0)
                .thenThrow(new DuplicateKeyException("dup"))
                .thenReturn(1);

        this.repository.saveDraft("order", ref("k1", "println 1"));

        verify(this.jdbc, times(2)).update(eq(UPDATE_CONTENT), any(Object[].class));
    }

    @Test
    public void shouldTreatNullContentAsEmpty() {
        when(this.jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        this.repository.updateContent("order", ref("k1", null));

        verify(this.jdbc).update(eq(UPDATE_CONTENT), eq(""), eq("order"), any(Long.class), eq("k1"));
    }

    @Test
    public void shouldReportWhetherContentUpdateHit() {
        when(this.jdbc.update(anyString(), any(Object[].class))).thenReturn(1, 0);

        Assertions.assertTrue(this.repository.updateContent("order", ref("k1", "a")));
        Assertions.assertFalse(this.repository.updateContent("order", ref("k2", "b")));
    }

    @Test
    public void shouldReturnMetaTypeOrNull() {
        when(this.jdbc.queryForList(anyString(), eq(String.class), eq("k1"))).thenReturn(List.of("order"));
        when(this.jdbc.queryForList(anyString(), eq(String.class), eq("k2"))).thenReturn(List.of());

        Assertions.assertEquals("order", this.repository.getMetaType("k1"));
        Assertions.assertNull(this.repository.getMetaType("k2"));
    }

    @Test
    public void shouldReportWhetherMarkReadyChanged() {
        when(this.jdbc.update(anyString(), any(Object[].class))).thenReturn(1, 0);

        Assertions.assertTrue(this.repository.markReady("k1"));
        Assertions.assertFalse(this.repository.markReady("k2"));
    }

    @Test
    public void shouldReturnDeletedDraftCount() {
        when(this.jdbc.update(anyString(), any(Object[].class))).thenReturn(3);

        Assertions.assertEquals(3, this.repository.deleteDraftsBefore(1000L));
        verify(this.jdbc).update(anyString(), eq(ScriptStatus.DRAFT.name()), eq(1000L));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void shouldReturnScriptOrNullByKey() {
        when(this.jdbc.query(anyString(), any(RowMapper.class), eq("k1"))).thenReturn(List.of(ref("k1", "a")));
        when(this.jdbc.query(anyString(), any(RowMapper.class), eq("k2"))).thenReturn(List.of());

        Assertions.assertEquals("a", this.repository.getByKey("k1").content());
        Assertions.assertNull(this.repository.getByKey("k2"));
    }

    @Test
    public void shouldDeleteByKey() {
        this.repository.delete("k1");

        verify(this.jdbc).update(eq("delete from t_script_key where id = ?"), eq("k1"));
    }

    private ScriptRecord record(String key, String content) {
        return new ScriptRecord("order", ref(key, content));
    }

    @Test
    public void saveAll_shouldUpdateThenInsertMissingRows() {
        when(this.jdbc.batchUpdate(eq(UPSERT_UPDATE), anyList())).thenReturn(new int[]{1, 0});
        when(this.jdbc.queryForList(startsWith("select id from t_script_key where id in"),
                eq(String.class), any(Object[].class))).thenReturn(List.of());
        when(this.jdbc.batchUpdate(eq(INSERT), anyList())).thenReturn(new int[]{1});

        this.repository.saveAll(List.of(record("k1", "a"), record("k2", "b")));

        verify(this.jdbc).batchUpdate(eq(UPSERT_UPDATE), anyList());
        verify(this.jdbc).batchUpdate(eq(INSERT), anyList());
    }

    @Test
    public void saveAll_shouldSkipInsertWhenMissedRowStillExists() {
        // MySQL 在值未变化时 update 返回 0：存在性检查必须把它判为「已存在」，不能重复插入
        when(this.jdbc.batchUpdate(eq(UPSERT_UPDATE), anyList())).thenReturn(new int[]{0});
        when(this.jdbc.queryForList(startsWith("select id from t_script_key where id in"),
                eq(String.class), any(Object[].class))).thenReturn(List.of("k1"));

        this.repository.saveAll(List.of(record("k1", "a")));

        verify(this.jdbc, never()).batchUpdate(eq(INSERT), anyList());
    }

    @Test
    public void saveAll_shouldFallbackToUpsertWhenInsertConflicts() {
        when(this.jdbc.batchUpdate(eq(UPSERT_UPDATE), anyList())).thenReturn(new int[]{0});
        when(this.jdbc.queryForList(startsWith("select id from t_script_key where id in"),
                eq(String.class), any(Object[].class))).thenReturn(List.of());
        when(this.jdbc.batchUpdate(eq(INSERT), anyList()))
                .thenThrow(new DuplicateKeyException("dup"));
        when(this.jdbc.update(eq(UPSERT_UPDATE), any(Object[].class))).thenReturn(1);

        this.repository.saveAll(List.of(record("k1", "a")));

        verify(this.jdbc).update(eq(UPSERT_UPDATE), any(Object[].class));
    }

    @Test
    public void saveAll_shouldIgnoreEmptyInput() {
        this.repository.saveAll(List.of());

        verify(this.jdbc, never()).batchUpdate(anyString(), anyList());
    }

    @Test
    public void updateContentAll_shouldBatchUpdateWithoutStatus() {
        when(this.jdbc.batchUpdate(eq(UPDATE_CONTENT), anyList())).thenReturn(new int[]{1});

        this.repository.updateContentAll(List.of(record("k1", "a")));

        verify(this.jdbc).batchUpdate(eq(UPDATE_CONTENT), anyList());
    }

    @Test
    public void findExistingKeys_shouldQueryInOneStatement() {
        when(this.jdbc.queryForList(startsWith("select id from t_script_key where id in"),
                eq(String.class), any(Object[].class))).thenReturn(List.of("k1", "k2"));

        Set<String> existing = this.repository.findExistingKeys(List.of("k1", "k1", " ", "k2"));

        Assertions.assertEquals(Set.of("k1", "k2"), existing);
    }

    @Test
    public void deleteAll_shouldDeleteInOneStatementAndIgnoreBlanks() {
        when(this.jdbc.update(startsWith("delete from t_script_key where id in"),
                any(Object[].class))).thenReturn(2);

        int deleted = this.repository.deleteAll(List.of("k1", "k1", " ", "k2"));

        Assertions.assertEquals(2, deleted);
        verify(this.jdbc).update(startsWith("delete from t_script_key where id in"),
                any(Object[].class));
    }
}
