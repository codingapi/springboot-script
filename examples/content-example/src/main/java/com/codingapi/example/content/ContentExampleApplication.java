package com.codingapi.example.content;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * CONTENT 模式示例：脚本字段是 {@code String}，值是正文，key 由框架写回列里。
 * <p>
 * 三个示例的差别只在字段声明，业务接口与界面完全一样。
 * 启动后打开 <a href="http://localhost:8090/console/index.html?mode=modern">控制台</a>，
 * 界面默认走新接口 {@code /api/script/*}。
 */
@SpringBootApplication
public class ContentExampleApplication {

    public static void main(String[] args) {
        SpringApplication.run(ContentExampleApplication.class, args);
    }
}
