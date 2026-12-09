package com.echodesk.dto.response;

/** 人员简要信息，用于提交者/处理人展示。 */
public record PartyView(String userId, String name, String dept) {
}
