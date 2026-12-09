package com.echodesk.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** 可见性：internal 的事件在查询层直接排除，不对提交者返回。 */
public enum EventVisibility {

    PUBLIC("public"),
    INTERNAL("internal");

    private final String code;

    EventVisibility(String code) {
        this.code = code;
    }

    @JsonValue
    public String code() {
        return code;
    }

    @JsonCreator
    public static EventVisibility from(String code) {
        for (EventVisibility visibility : values()) {
            if (visibility.code.equalsIgnoreCase(code)) {
                return visibility;
            }
        }
        throw new IllegalArgumentException("未知可见性：" + code);
    }
}
