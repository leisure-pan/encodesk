package com.echodesk.dto.response;

import java.util.List;
import java.util.Map;

/**
 * 登录页提示信息：只给数量与各角色一个示例工号。
 * 不返回完整名册——名单本身属于内部信息，未登录不应可拉取。
 */
public record DemoSummary(Map<String, Long> counts, List<AccountView> samples) {
}
