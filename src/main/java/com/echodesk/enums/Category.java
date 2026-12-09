package com.echodesk.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** 反馈分类。五类固定，不允许自由文本，否则统计口径会漂移。 */
public enum Category {

    SYSTEM_FAULT("system_fault", "系统故障"),
    PERMISSION_REQUEST("permission_request", "权限申请"),
    FEATURE_REQUEST("feature_request", "功能建议"),
    USAGE_QUESTION("usage_question", "使用咨询"),
    TO_BE_CONFIRMED("to_be_confirmed", "待确认");

    private final String code;
    private final String label;

    Category(String code, String label) {
        this.code = code;
        this.label = label;
    }

    @JsonValue
    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    public boolean needsReview() {
        return this == TO_BE_CONFIRMED;
    }

    @JsonCreator
    public static Category from(String code) {
        for (Category category : values()) {
            if (category.code.equalsIgnoreCase(code)) {
                return category;
            }
        }
        throw new IllegalArgumentException("未知分类：" + code);
    }

    public static Category fromNullable(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return from(code);
    }
}
