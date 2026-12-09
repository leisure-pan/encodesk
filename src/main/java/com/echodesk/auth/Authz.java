package com.echodesk.auth;

import com.echodesk.common.ApiException;
import com.echodesk.common.ErrorCode;

/** 授权检查。角色判断集中在服务端，接口层不重复写 if。 */
public final class Authz {

    private Authz() {
    }

    public static void requireAgent(CurrentUser user) {
        if (user == null || !user.isAgent()) {
            throw new ApiException(ErrorCode.FORBIDDEN_ROLE, "该操作仅技术支持可执行");
        }
    }
}
