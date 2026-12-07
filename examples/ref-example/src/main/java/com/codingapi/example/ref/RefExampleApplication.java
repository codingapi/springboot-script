package com.codingapi.example.ref;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * REF 模式示例：脚本字段是 {@code ScriptKeyRef} 值对象，业务侧始终持有正文。
 * <p>
 * 三个示例（{@code key-example} / {@code content-example} / {@code ref-example}）演示同一套业务
 * 在三种脚本字段模式下的写法，业务接口与界面完全一样。
 * 启动后打开 <a href="http://localhost:8090/console/index.html?mode=modern">控制台</a>，
 * 界面默认走新接口 {@code /api/script/*}。
 */
@SpringBootApplication
public class RefExampleApplication {

    public static void main(String[] args) {
        SpringApplication.run(RefExampleApplication.class, args);
    }
}
