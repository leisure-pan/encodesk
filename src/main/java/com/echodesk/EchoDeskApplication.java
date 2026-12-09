package com.echodesk;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * 回声台 EchoDesk —— 企业内部问题登记与跟踪小助手。
 *
 * 单进程同时提供 REST 接口与静态页面，构建产物是一个可执行 jar。
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class EchoDeskApplication {

    public static void main(String[] args) {
        SpringApplication.run(EchoDeskApplication.class, args);
    }
}
