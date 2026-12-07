package com.codingapi.example.key;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * KEY 模式示例：只升级框架，脚本字段继续用 {@code String} 存 key。
 * <p>
 * 三个示例（{@code key-example} / {@code content-example} / {@code ref-example}）演示同一套业务
 * 在三种脚本字段模式下的写法，业务接口与界面完全一样。
 * 启动后打开 <a href="http://localhost:8090/console/index.html?mode=legacy">控制台</a>，
 * 界面默认走旧接口 {@code /api/groovy-script/*}（这是存量项目升级后的常态），也可以切到新接口对比同一批数据。
 */
@SpringBootApplication
public class KeyExampleApplication {

    public static void main(String[] args) {
        SpringApplication.run(KeyExampleApplication.class, args);
    }
}
