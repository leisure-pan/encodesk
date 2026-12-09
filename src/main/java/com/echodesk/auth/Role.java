package com.echodesk.auth;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.List;

/**
 * 角色。员工与技术支持共用一张身份表，角色只决定能力，不决定身份所属。
 * admin 为规划角色，v1 仅保留能力位，不开放管理接口。
 */
public enum Role {

    EMPLOYEE("employee", "员工", List.of(
            "ticket:create", "ticket:list_mine", "ticket:read_own")),

    AGENT("agent", "技术支持", List.of(
            "ticket:create", "ticket:list_all", "ticket:claim", "ticket:update_status",
            "ticket:correct_category", "ticket:add_note", "ticket:read_internal_note", "stats:read")),

    ADMIN("admin", "管理员", List.of(
            "ticket:create", "ticket:list_all", "ticket:claim", "ticket:update_status",
            "ticket:correct_category", "ticket:add_note", "ticket:read_internal_note", "stats:read",
            "admin:users", "admin:export"));

    private final String code;
    private final String label;
    private final List<String> capabilities;

    Role(String code, String label, List<String> capabilities) {
        this.code = code;
        this.label = label;
        this.capabilities = capabilities;
    }

       @JsonValue
    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    public List<String> capabilities() {
        return capabilities;
    }

    public boolean canHandleTickets() {
        return this == AGENT || this == ADMIN;
    }

    @JsonCreator
    public static Role from(String code) {
        for (Role role : values()) {
            if (role.code.equalsIgnoreCase(code)) {
                return role;
            }
        }
        throw new IllegalArgumentException("未知角色：" + code);
    }
}
