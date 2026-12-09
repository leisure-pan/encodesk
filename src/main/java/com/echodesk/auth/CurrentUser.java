package com.echodesk.auth;

/** 当前请求的登录者，只由服务端会话解析得到，绝不从请求体读取。 */
public record CurrentUser(String userId, String name, String dept, Role role) {

    public boolean isAgent() {
        return role.canHandleTickets();
    }
}
