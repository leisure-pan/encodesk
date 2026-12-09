package com.echodesk.controller;

import com.echodesk.classifier.HybridClassifier;
import java.sql.Connection;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 健康检查：匿名可访问，供探活与部署脚本判断。
 * classifier 字段直接暴露当前生效的分类通道（rule / model），部署后一眼能确认有没有走模型。
 */
@RestController
public class HealthController {

    private final DataSource dataSource;
    private final HybridClassifier classifier;

    public HealthController(DataSource dataSource, HybridClassifier classifier) {
        this.dataSource = dataSource;
        this.classifier = classifier;
    }

    @GetMapping("/api/v1/healthz")
    public Map<String, Object> health() {
        boolean dbOk;
        try (Connection connection = dataSource.getConnection()) {
            dbOk = connection.isValid(2);
        } catch (Exception ex) {
            dbOk = false;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", dbOk ? "ok" : "degraded");
        body.put("db", dbOk ? "ok" : "error");
        body.put("classifier", classifier.activeChannel());
        body.put("version", "1.0.0");
        return body;
    }
}
