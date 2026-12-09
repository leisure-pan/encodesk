package com.echodesk.classifier;

import com.echodesk.enums.Category;
import com.echodesk.enums.CategorySource;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 规则分类器：关键词命中 + 投票。
 *
 * 判定的三条规则：
 * 1. 命中 2 个及以上，且明显多于第二名 —— 给出结论；
 * 2. 只命中 1 个但词长足够（≥3 字）且其他类无命中 —— 给出结论；
 * 3. 其余（无命中、并列、只命中弱词）—— 视为不确定，交由上层决定是否问模型或落待确认。
 *
 * 置信度是"证据强度"的映射，不是概率。它的唯一用途是让人知道该不该复核，
 * 所以故意不让单弱词达到高置信度。
 */
@Component
public class RuleClassifier {

    private static final Map<Category, List<String>> KEYWORDS = new EnumMap<>(Category.class);

    static {
        KEYWORDS.put(Category.SYSTEM_FAULT, List.of(
                "打不开", "报错", "报 500", "报500", "500", "502", "503", "404",
                "崩溃", "闪退", "卡死", "卡住", "无响应", "没反应", "加载失败", "加载很慢",
                "超时", "白屏", "乱码", "数据丢失", "丢失", "错乱", "无法登录", "登不上",
                "被锁定", "收不到", "连不上", "打印不了", "加不上", "消失", "宕机", "异常", "故障"));

        KEYWORDS.put(Category.PERMISSION_REQUEST, List.of(
                "权限", "开通", "授权", "申请账号", "加白名单", "白名单", "加入项目",
                "只读", "编辑权限", "开一下", "加个权限", "准入", "开放一下"));

        KEYWORDS.put(Category.FEATURE_REQUEST, List.of(
                "建议", "希望增加", "希望支持", "能否支持", "可不可以加", "增加一个",
                "新增功能", "优化一下", "最好能", "改进", "想要"));

        KEYWORDS.put(Category.USAGE_QUESTION, List.of(
                "怎么用", "如何使用", "怎么配置", "如何配置", "在哪里", "在哪",
                "流程是什么", "怎么操作", "如何操作", "教程", "步骤", "怎么看", "怎么设置"));
    }

    /** 规则层的判定；不确定时返回 null，由混合分类器决定后续动作。 */
    public ClassificationResult classify(String content) {
        String lower = content.toLowerCase(Locale.ROOT);
        Map<Category, List<String>> hits = new EnumMap<>(Category.class);

        for (Map.Entry<Category, List<String>> entry : KEYWORDS.entrySet()) {
            Set<String> matched = new LinkedHashSet<>();
            for (String keyword : entry.getValue()) {
                if (lower.contains(keyword.toLowerCase(Locale.ROOT))) {
                    matched.add(keyword);
                }
            }
            if (!matched.isEmpty()) {
                hits.put(entry.getKey(), new ArrayList<>(matched));
            }
        }

        if (hits.isEmpty()) {
            return null;
        }

        Category best = null;
        int bestCount = 0;
        int secondCount = 0;
        for (Map.Entry<Category, List<String>> entry : hits.entrySet()) {
            int count = entry.getValue().size();
            if (count > bestCount) {
                secondCount = bestCount;
                bestCount = count;
                best = entry.getKey();
            } else if (count > secondCount) {
                secondCount = count;
            }
        }

        if (best == null) {
            return null;
        }

        boolean decisive = (bestCount >= 2 && bestCount > secondCount)
                || (bestCount == 1 && secondCount == 0 && hits.get(best).get(0).length() >= 3);
        if (!decisive) {
            return null;
        }

        List<String> evidence = extractEvidence(content, hits.get(best));
        double confidence = Math.min(0.95, 0.65 + 0.10 * Math.min(bestCount, 3));
        return ClassificationResult.decided(best, CategorySource.RULE, confidence, evidence);
    }

    /** 只截取原文中真实出现的片段，保证 evidence 可以被人工核对。 */
    private List<String> extractEvidence(String content, List<String> keywords) {
        String lower = content.toLowerCase(Locale.ROOT);
        List<String> evidence = new ArrayList<>();
        for (String keyword : keywords) {
            int index = lower.indexOf(keyword.toLowerCase(Locale.ROOT));
            if (index >= 0 && evidence.size() < 3) {
                String snippet = content.substring(index, index + keyword.length());
                if (!evidence.contains(snippet)) {
                    evidence.add(snippet);
                }
            }
        }
        return evidence;
    }
}
