package com.echodesk.dto.request;

import java.util.List;

/** 列表查询条件，对应接口文档 5.1 的查询参数。 */
public record ListQuery(
        String scope,
        List<String> status,
        List<String> category,
        String assignee,
        Boolean needsReview,
        String keyword,
        String createdFrom,
        String createdTo,
        String sort,
        int page,
        int pageSize) {
}
