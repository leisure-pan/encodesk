package com.echodesk.dto.response;

import com.echodesk.auth.CurrentUser;
import java.time.Instant;
import java.util.List;

/** 当前身份：capabilities 供前端渲染按钮，真正的校验在服务端 Authz。 */
public record MeView(CurrentUser user, List<String> capabilities, Instant serverTime) {
}
