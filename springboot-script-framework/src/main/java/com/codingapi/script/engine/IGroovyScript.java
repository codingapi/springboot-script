package com.codingapi.script.engine;

import com.codingapi.script.context.GroovyScriptEngineContext;
import com.codingapi.script.mode.TransactionMode;

public interface IGroovyScript<Request extends IGroovyScriptRequest, Binder extends IGroovyScriptBinder> {

    default <T> T execute(String script, Request request, Binder binder, Class<T> returnType) {
        return GroovyScriptEngineContext.getInstance()
                .invoke("run", script, returnType, TransactionMode.DEFAULT, binder.toBinder(), request.toRequests());
    }

}
