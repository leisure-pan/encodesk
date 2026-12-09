package com.echodesk.service;

import com.echodesk.dto.response.StatsOverview;
import com.echodesk.entity.KeyCount;
import com.echodesk.entity.TicketTimestamps;
import com.echodesk.enums.Category;
import com.echodesk.enums.Status;
import com.echodesk.mapper.TicketMapper;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 处理概览。只做实时聚合，不建汇总表：
 * 3 年数据量约 11 万行，带索引的聚合在百毫秒内，额外维护汇总表反而引入一致性风险。
 */
@Service
public class StatsService {

    private static final ZoneId CN = ZoneId.of("Asia/Shanghai");

    private final TicketMapper tickets;

    public StatsService(TicketMapper tickets) {
        this.tickets = tickets;
    }

    public StatsOverview overview(String range) {
        String normalized = range == null ? "7d" : range.trim().toLowerCase();
        Instant now = Instant.now();
        Instant from = switch (normalized) {
            case "today" -> LocalDate.now(CN).atStartOfDay(CN).toInstant();
            case "30d" -> now.minus(30, ChronoUnit.DAYS);
            default -> {
                normalized = "7d";
                yield now.minus(7, ChronoUnit.DAYS);
            }
        };
        // 统计工单总数
        long total = tickets.countCreatedSince(from);

        // 先铺满所有枚举，保证前端拿到的键集合稳定，缺数据时是 0 而不是 undefined
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (Status status : Status.values()) {
            byStatus.put(status.code(), 0L);
        }
        for (KeyCount row : tickets.countByStatus(from)) {
            byStatus.put(row.getKeyValue(), row.getTotal());
        }

        Map<String, Long> byCategory = new LinkedHashMap<>();
        for (Category category : Category.values()) {
            byCategory.put(category.code(), 0L);
        }
        for (KeyCount row : tickets.countByCategory(from)) {
            byCategory.put(row.getKeyValue(), row.getTotal());
        }

        long needsReview = tickets.countNeedsReview(from);

        long claimedSamples = 0;
        long claimedMinutes = 0;
        long completedSamples = 0;
        long completedMinutes = 0;
        for (TicketTimestamps row : tickets.findTimestamps(from)) {
            Instant createdAt = row.getCreatedAt();
            Instant claimedAt = row.getClaimedAt();
            Instant completedAt = row.getCompletedAt();
            if (createdAt != null && claimedAt != null) {
                claimedSamples++;
                claimedMinutes += Math.max(0, Duration.between(createdAt, claimedAt).toMinutes());
            }
            if (createdAt != null && completedAt != null) {
                completedSamples++;
                completedMinutes += Math.max(0, Duration.between(createdAt, completedAt).toMinutes());
            }
        }

        Double avgFirstResponse = claimedSamples == 0 ? null : round1(claimedMinutes / (double) claimedSamples);
        Double avgResolve = completedSamples == 0 ? null : round1(completedMinutes / 60.0 / completedSamples);

        return new StatsOverview(normalized, from, total, byStatus, byCategory, needsReview,
                avgFirstResponse, avgResolve);
    }

    private Double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
