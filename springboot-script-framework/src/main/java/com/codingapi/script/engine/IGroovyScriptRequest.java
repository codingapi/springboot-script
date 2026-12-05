package com.codingapi.script.engine;

public interface IGroovyScriptRequest {


    default Object[] toRequests() {
        return new Object[]{this};
    }

}
