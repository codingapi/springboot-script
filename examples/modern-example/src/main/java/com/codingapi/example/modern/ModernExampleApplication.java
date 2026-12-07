package com.codingapi.example.modern;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 新用法示例：脚本字段是 {@code ScriptKeyRef}，业务侧始终持有正文。
 * <p>
 * 启动后打开 <a href="http://localhost:8090/console/index.html?mode=modern">控制台</a>，
 * 界面默认走新接口 {@code /api/script/*}。
 */
@SpringBootApplication
public class ModernExampleApplication {

    public static void main(String[] args) {
        SpringApplication.run(ModernExampleApplication.class, args);
    }
}
