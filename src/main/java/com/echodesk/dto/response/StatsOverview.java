package com.echodesk.dto.response;

import java.time.Instant;
import java.util.Map;

/** 处理概览。只做实时聚合，不建汇总表。 */
public record StatsOverview(
        String range,
        Instant from,
        long total,
        Map<String, Long> byStatus,
        Map<String, Long> byCategory,
        long needsReview,
        Double avgFirstResponseMinutes,
        Double avgResolveHours) {
}
