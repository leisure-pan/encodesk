package com.echodesk.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** 分类判定来源。fallback 表示规则与模型都没有把握，主动降级为待确认。 */
public enum CategorySource {

    RULE("rule"),
    MODEL("model"),
    MANUAL("manual"),
    FALLBACK("fallback");

    private final String code;

    CategorySource(String code) {
        this.code = code;
    }

    @JsonValue
    public String code() {
        return code;
    }

    @JsonCreator
    public static CategorySource from(String code) {
        for (CategorySource source : values()) {
            if (source.code.equalsIgnoreCase(code)) {
                return source;
            }
        }
        throw new IllegalArgumentException("未知来源：" + code);
    }
}
