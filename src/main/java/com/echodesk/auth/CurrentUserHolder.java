package com.echodesk.auth;

import com.echodesk.common.ApiException;
import com.echodesk.common.ErrorCode;

/** 当前登录者上下文，仅在单次请求内有效。 */
public final class CurrentUserHolder {

    private static final ThreadLocal<CurrentUser> HOLDER = new ThreadLocal<>();

    private CurrentUserHolder() {
    }

    public static void set(CurrentUser user) {
        HOLDER.set(user);
    }

    public static CurrentUser get() {
        return HOLDER.get();
    }

    public static CurrentUser require() {
        CurrentUser user = HOLDER.get();
        if (user == null) {
            throw new ApiException(ErrorCode.UNAUTHENTICATED, "请先登录");
        }
        return user;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
