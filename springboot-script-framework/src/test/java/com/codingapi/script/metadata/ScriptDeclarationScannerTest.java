package com.codingapi.script.metadata;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

/**
 * 声明类包扫描：不要求声明类是 Spring Bean
 */
public class ScriptDeclarationScannerTest {

    @Test
    public void shouldFindDeclarationInPackage() {
        Set<Class<?>> candidates = ScriptDeclarationScanner.scan(List.of("com.codingapi.script.metadata"));

        Assertions.assertTrue(candidates.contains(ScanTargetDeclaration.class));
    }

    @Test
    public void shouldReturnEmptyWhenNoPackageConfigured() {
        Assertions.assertTrue(ScriptDeclarationScanner.scan(null).isEmpty());
        Assertions.assertTrue(ScriptDeclarationScanner.scan(List.of()).isEmpty());
        Assertions.assertTrue(ScriptDeclarationScanner.scan(List.of(" ")).isEmpty());
    }

    @Test
    public void shouldIgnorePackageWithoutDeclaration() {
        Assertions.assertTrue(ScriptDeclarationScanner.scan(List.of("com.codingapi.script.annotation")).isEmpty());
    }
}
