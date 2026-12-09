package com.echodesk.dto.response;

/** 提交结果：deduplicated=false 为新建，true 为同 request_id 的重复提交。 */
public record SubmitResult(boolean deduplicated, TicketView ticket) {
}
