package com.echodesk.classifier;

import com.echodesk.enums.Category;
import com.echodesk.enums.CategorySource;
import java.util.List;

/**
 * 分类结果。
 * 
 */
public record ClassificationResult(
        Category category,
        CategorySource source,
        Double confidence,
        List<String> evidence,
        boolean needsReview) {

    public static ClassificationResult decided(Category category, CategorySource source, double confidence,
                                               List<String> evidence) {
        return new ClassificationResult(category, source, confidence, evidence, false);
    }

    /** 判不了就明确说判不了，交给人工，而不是随便挑一个。 */
    public static ClassificationResult fallback(List<String> evidence) {
        return new ClassificationResult(Category.TO_BE_CONFIRMED, CategorySource.FALLBACK, null,
                evidence == null ? List.of() : evidence, true);
    }

    public boolean uncertain() {
        return category == Category.TO_BE_CONFIRMED;
    }
}
