package com.echodesk.classifier;

import com.echodesk.enums.Category;
import com.echodesk.enums.CategorySource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 大模型分类器（OpenAI 兼容协议，当前接 DeepSeek）。
 *
 * 协议细节全部由配置决定（base-url / model / api-key），代码里不写死任何服务商；
 * 换模型只改 application.yml。注意 deepseek-reasoner 不支持 response_format 与
 * temperature，换它需要去掉下面对应的两个字段。
 *
 * 三条硬约束：
 * 1. 没有 API Key 时不构造任何请求，直接判定为不可用；
 * 2. 任何异常（超时、4xx/5xx、返回不是 JSON）都只记日志并返回空，不向上抛；
 * 3. 模型给出的 evidence 必须能在原文中找到，否则丢弃 —— 不允许"生成的证据"。
 *
 * 因此模型只是增强项：挂了不影响提交，只是分类退回规则或待确认。
 */
@Component
public class LlmClassifier {

    private static final Logger log = LoggerFactory.getLogger(LlmClassifier.class);

    private static final String SYSTEM_PROMPT = """
            你是企业内部 IT 工单的分类助手。把员工反馈归入以下五类之一：
            system_fault（系统故障：报错、打不开、超时、崩溃、数据异常）
            permission_request（权限申请：开通、授权、加权限、申请账号）
            feature_request（功能建议：希望增加、建议支持、能否优化）
            usage_question（使用咨询：怎么用、在哪里、流程是什么）
            to_be_confirmed（信息不足，或多类信号冲突，无法判断）

            规则：
            1. evidence 必须从原文原样截取，不得改写、补充或推断；原文没提到的系统、模块、部门一律不得出现。
            2. 信息不足以判断时选 to_be_confirmed，不要猜。
            3. 只输出 JSON，不要输出解释文字，格式：
            {"category":"...","confidence":0.0,"evidence":["原文片段"]}
            """;

    private final ClassifierProperties properties;
    private final ObjectMapper mapper;
    private final HttpClient httpClient;

    public LlmClassifier(ClassifierProperties properties, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(1500))
                .build();
    }

    /** 未配置 Key 或模式被强制为 rule 时返回 false，调用方据此走纯规则链路。 */
    public boolean available() {
        String mode = properties.getMode() == null ? "auto" : properties.getMode().trim().toLowerCase();
        if ("rule".equals(mode) || "off".equals(mode) || "none".equals(mode)) {
            return false;
        }
        String key = properties.getLlm().getApiKey();
        return key != null && !key.isBlank();
    }

    public String channel() {
        return available() ? "model" : "rule";
    }

    public Optional<ClassificationResult> classify(String content) {
        if (!available()) {
            return Optional.empty();
        }
        try {
            String url = properties.getLlm().getBaseUrl().replaceAll("/+$", "") + "/chat/completions";

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("model", properties.getLlm().getModel());
            payload.put("temperature", 0);
            payload.put("response_format", Map.of("type", "json_object"));
            payload.put("messages", List.of(
                    Map.of("role", "system", "content", SYSTEM_PROMPT),
                    Map.of("role", "user", "content", content)));

            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(properties.getLlm().getTimeoutMs()))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .header("Authorization", "Bearer " + properties.getLlm().getApiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(
                            mapper.writeValueAsString(payload), StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2) {
                log.warn("大模型分类返回非 2xx，status={}，本次降级", response.statusCode());
                return Optional.empty();
            }

            JsonNode root = mapper.readTree(response.body());
            String text = root.path("choices").path(0).path("message").path("content").asText("");
            return parse(text, content);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("大模型分类被中断，本次降级");
            return Optional.empty();
        } catch (Exception e) {
            log.warn("大模型分类不可用，本次降级：{}", e.toString());
            return Optional.empty();
        }
    }

    private Optional<ClassificationResult> parse(String text, String original) {
        String cleaned = text.replace("```json", "").replace("```", "").trim();
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return Optional.empty();
        }
        try {
            JsonNode node = mapper.readTree(cleaned.substring(start, end + 1));
            String code = node.path("category").asText("");
            Category category;
            try {
                category = Category.from(code);
            } catch (IllegalArgumentException e) {
                log.warn("大模型返回了未定义的分类：{}，本次降级", code);
                return Optional.empty();
            }
            if (category == Category.TO_BE_CONFIRMED) {
                return Optional.empty();
            }

            List<String> evidence = new ArrayList<>();
            for (JsonNode item : node.path("evidence")) {
                String snippet = item.asText("");
                if (!snippet.isBlank() && original.contains(snippet) && evidence.size() < 3) {
                    evidence.add(snippet);
                }
            }

            double confidence = node.path("confidence").asDouble(0.7);
            confidence = Math.max(0.0, Math.min(1.0, confidence));
            confidence = Math.round(confidence * 100) / 100.0;

            return Optional.of(ClassificationResult.decided(category, CategorySource.MODEL, confidence, evidence));
        } catch (Exception e) {
            log.warn("大模型返回内容无法解析，本次降级：{}", e.toString());
            return Optional.empty();
        }
    }
}
