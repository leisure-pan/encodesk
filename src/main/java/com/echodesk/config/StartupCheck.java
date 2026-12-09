package com.echodesk.config;

import com.echodesk.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** 启动自检：库表缺失或未导入演示账号时，日志里直接说清楚该做什么。 */
@Component
public class StartupCheck implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StartupCheck.class);

    private final UserMapper users;

    public StartupCheck(UserMapper users) {
        this.users = users;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            long count = users.countAll();
            if (count == 0) {
                log.warn("users 表为空：请先向 users 表写入账号（db/schema.sql 末尾有最小示例），否则无法登录");
            } else {
                log.info("已加载 {} 名使用者，服务就绪：http://localhost:8000/", count);
            }
        } catch (Exception ex) {
            log.error("数据库校验失败，请确认已执行 db/schema.sql 且连接配置正确：{}", ex.toString());
        }
    }
}
