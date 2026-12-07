package com.codingapi.script.e2e;

import com.codingapi.script.annotation.GroovyScript;
import com.codingapi.script.annotation.ScriptMode;
import com.codingapi.script.domain.ScriptKeyRef;
import com.codingapi.script.repository.ScriptRepositorySupport;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 可选路径：非 JPA 场景（或想自己掌控时机）时，用 ScriptRepositorySupport 显式处理，
 * 同样支持子对象里的脚本
 */
@SpringBootTest
public class ScriptRepositorySupportTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    static class Note {

        @GroovyScript(type = "note", mode = ScriptMode.REF)
        private ScriptKeyRef content;

        private NoteDetail detail;
    }

    static class NoteDetail {

        @GroovyScript(type = "noteDetail", mode = ScriptMode.REF)
        private ScriptKeyRef remark;

        private Note note;      // 反向引用

    }

    static class NoteRepository extends ScriptRepositorySupport {

        void save(Note note) {
            persistScripts(note);
        }

        void delete(Note note) {
            deleteScripts(note);
        }
    }

    private int scriptRows() {
        Integer count = jdbcTemplate.queryForObject("select count(*) from t_script_key", Integer.class);
        return count == null ? 0 : count;
    }

    @Test
    public void persistScripts_shouldHandleNestedObjectAndCycle() {
        Note note = new Note();
        note.content = ScriptKeyRef.of("note body");
        NoteDetail detail = new NoteDetail();
        detail.remark = ScriptKeyRef.of("detail body");
        detail.note = note;
        note.detail = detail;

        int before = scriptRows();
        new NoteRepository().save(note);

        Assertions.assertNotNull(note.content.key());
        Assertions.assertNotNull(detail.remark.key());
        Assertions.assertEquals(before + 2, scriptRows(), "父子脚本都应落库");

        String metaType = jdbcTemplate.queryForObject(
                "select meta_type from t_script_key where id = ?", String.class, detail.remark.key());
        Assertions.assertEquals("noteDetail", metaType);

        new NoteRepository().delete(note);
        Assertions.assertEquals(before, scriptRows(), "删除时应清理父子脚本");
    }
}
