package com.echodesk.classifier;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 分类器配置。
 * mode=auto：配了 LLM_API_KEY 就启用大模型兜底，没配就纯规则，功能不受影响。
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

        private String baseUrl = "https://api.openai.com/v1";
        private String apiKey = "";
        private String model = "gpt-4o-mini";
        private int timeoutMs = 3000;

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
