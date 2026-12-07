package com.codingapi.example.legacy;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 老用法示例：只升级框架，脚本字段继续用 {@code String} 存 key。
 * <p>
 * 启动后打开 <a href="http://localhost:8090/console/index.html?mode=legacy">控制台</a>，
 * 界面默认走旧接口 {@code /api/groovy-script/*}，可以切到新接口对比同一批数据。
 */
@SpringBootApplication
public class LegacyExampleApplication {

    public static void main(String[] args) {
        SpringApplication.run(LegacyExampleApplication.class, args);
    }
}
