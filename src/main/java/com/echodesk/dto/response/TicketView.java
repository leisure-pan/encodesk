package com.echodesk.dto.response;

import com.echodesk.enums.Category;
import com.echodesk.enums.CategorySource;
import com.echodesk.enums.Status;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/**
 * 工单对外视图。
 * allowed_actions 由服务端按"角色 + 当前状态"计算，前端只做渲染，不自行判断权限。
 */
public record TicketView(
        Long id,
        String requestId,
        String content,
        Category category,
        String categoryLabel,
        CategorySource categorySource,
        Double categoryConfidence,
        List<String> categoryEvidence,
        boolean needsReview,
        Status status,
        String statusLabel,
        PartyView submitter,
        PartyView assignee,
        Instant createdAt,
        Instant updatedAt,
        Instant closedAt,
        long version,
        List<String> allowedActions,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<EventView> events) {
}
