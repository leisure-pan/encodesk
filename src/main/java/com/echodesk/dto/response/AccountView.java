package com.echodesk.dto.response;

import com.echodesk.auth.Role;

/** 演示账号提示项：仅用于登录页显示示例工号，不承载完整名册。 */
public record AccountView(String userId, String name, String dept, Role role) {
}
