package com.echodesk.classifier;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 混合分类：规则优先，规则拿不准才问模型，模型不可用就落"待确认"。
 *
 * 为什么规则优先而不是模型优先：
 * - 规则零延迟、零成本、结果稳定，重复提交同一句话不会得到不同分类；
 * - 模型只在"规则冲突或信息不足"时介入，调用量很小，去掉 Key 也不影响主链路；
 * - 员工提交后要立刻看到分类结果，为等模型响应多花几秒，比直接标"待确认"更糟。
 */
@Component
public class HybridClassifier {

    private final RuleClassifier ruleClassifier;
    private final LlmClassifier llmClassifier;

    public HybridClassifier(RuleClassifier ruleClassifier, LlmClassifier llmClassifier) {
        this.ruleClassifier = ruleClassifier;
        this.llmClassifier = llmClassifier;
    }

    public ClassificationResult classify(String content) {
        ClassificationResult byRule = ruleClassifier.classify(content);
        if (byRule != null) {
            return byRule;
        }
        if (llmClassifier.available()) {
            Optional<ClassificationResult> byModel = llmClassifier.classify(content);
            if (byModel.isPresent()) {
                return byModel.get();
            }
        }
        return ClassificationResult.fallback(List.of());
    }

    /** 当前生效通道，供健康检查展示。 */
    public String activeChannel() {
        return llmClassifier.channel();
    }
}
