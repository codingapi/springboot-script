package com.codingapi.script.domain;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * 脚本行状态：落库形态（枚举名）、草稿判定、存量 null 兼容
 */
public class ScriptStatusTest {

    @Test
    public void shouldStoreEnumName() {
        Assertions.assertEquals("READY", ScriptStatus.READY.name());
        Assertions.assertEquals("DRAFT", ScriptStatus.DRAFT.name(),
                "落库值必须与改造前的字符串常量一致, 存量数据不用洗");
    }

    @Test
    public void shouldReportDraft() {
        Assertions.assertTrue(ScriptStatus.DRAFT.isDraft());
        Assertions.assertFalse(ScriptStatus.READY.isDraft());
    }

    @Test
    public void shouldParseStoredValue() {
        Assertions.assertEquals(ScriptStatus.READY, ScriptStatus.of("READY"));
        Assertions.assertEquals(ScriptStatus.DRAFT, ScriptStatus.of("DRAFT"));
    }

    @Test
    public void shouldTreatNullAndBlankAsReady() {
        Assertions.assertEquals(ScriptStatus.READY, ScriptStatus.of(null),
                "升级前的历史行没有 status 列, null 语义等同正式脚本");
        Assertions.assertEquals(ScriptStatus.READY, ScriptStatus.of(""));
        Assertions.assertEquals(ScriptStatus.READY, ScriptStatus.of("  "));
    }

    @Test
    public void shouldFailOnUnknownValue() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> ScriptStatus.of("PUBLISHED"),
                "状态列出现脏数据应当暴露, 而不是静默降级成正式脚本");
    }
}
