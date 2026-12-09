package com.echodesk.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * 变更记录类型。
 *
 * released = 放回未认领（处理人主动交回池子）；cancelled = 提交人撤销。
 * TRANSFERRED 已停用，保留枚举只为兼容旧数据里已有的转单记录，代码不再写入。
 */
public enum EventType {

    CREATED("created"),
    CLAIMED("claimed"),
    TRANSFERRED("transferred"),
    RELEASED("released"),
    CANCELLED("cancelled"),
    STATUS_CHANGED("status_changed"),
    CATEGORY_CORRECTED("category_corrected"),
    NOTE_ADDED("note_added");

    private final String code;

    EventType(String code) {
        this.code = code;
    }

    @JsonValue
    public String code() {
        return code;
    }

    @JsonCreator
    public static EventType from(String code) {
        for (EventType type : values()) {
            if (type.code.equalsIgnoreCase(code)) {
                return type;
            }
        }
        throw new IllegalArgumentException("未知事件类型：" + code);
    }
}
