package com.echodesk.dto.response;

import java.time.Instant;

/** 变更记录项。visibility=internal 的记录不会出现在提交者的响应里。 */
public record EventView(
        Long id,
        String eventType,
        String fromValue,
        String toValue,
        PartyView operator,
        String note,
        String visibility,
        Instant createdAt) {
}
