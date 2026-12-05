package com.codingapi.script.context;

import com.codingapi.script.engine.GroovyScriptEngine;
import com.codingapi.script.mode.TransactionMode;
import lombok.Getter;

import java.util.Map;

public class GroovyScriptEngineContext {

    @Getter
    private final static GroovyScriptEngineContext instance = new GroovyScriptEngineContext();

    private final GroovyScriptEngine scriptEngine;

    public static final int DEFAULT_MAX_CACHE_SIZE = 1000;

    private GroovyScriptEngineContext() {
        this.scriptEngine = new GroovyScriptEngine(DEFAULT_MAX_CACHE_SIZE);
    }

    public void clearCache() {
        scriptEngine.clearCache();
    }

    public int cacheSize() {
        return scriptEngine.cacheSize();
    }

    public void compile(String script, boolean cache) {
        scriptEngine.compile(script, cache);
    }

    public void compile(String script) {
        scriptEngine.compile(script);
    }

    public <T> T invoke(String method, String script, Class<T> returnType, TransactionMode transactionMode, Map<String,Object> binds, Object... requests) {
        return scriptEngine.invoke(method, script, returnType, transactionMode, binds, requests);
    }

    public <T> T run(String script, Class<T> returnType, TransactionMode transactionMode, Map<String,Object> binds) {
        return scriptEngine.run(script, returnType, transactionMode, binds);
    }



}
