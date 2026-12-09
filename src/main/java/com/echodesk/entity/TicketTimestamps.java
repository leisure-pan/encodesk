package com.echodesk.entity;

import java.time.Instant;

/** 统计用的三个时间点，避免为算时长把整行数据拉回应用。 */
public class TicketTimestamps {

    private Instant createdAt;
    private Instant claimedAt;
    private Instant completedAt;

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getClaimedAt() {
        return claimedAt;
    }

    public void setClaimedAt(Instant claimedAt) {
        this.claimedAt = claimedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}
