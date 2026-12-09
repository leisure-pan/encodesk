package com.echodesk.classifier;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 分类器配置。
 * mode=auto：配了 DEEPSEEK_API_KEY 就启用大模型兜底，没配就纯规则，功能不受影响。
 * 默认值与 application.yml 保持一致（DeepSeek），避免 yml 缺失时打向别的服务商。
 */
@ConfigurationProperties(prefix = "echodesk.classifier")
public class ClassifierProperties {

    private String mode = "auto";
    private final Llm llm = new Llm();

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public Llm getLlm() {
        return llm;
    }

    public static class Llm {

        private String baseUrl = "https://api.deepseek.com/v1";
        private String apiKey = "";
        private String model = "deepseek-chat";
        private int timeoutMs = 8000;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public int getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(int timeoutMs) {
            this.timeoutMs = timeoutMs;
        }
    }
}
