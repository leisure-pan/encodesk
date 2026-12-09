package com.echodesk.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 更新状态的请求体，expected_version 用于乐观锁；note 在完成/重开时必填。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StatusChangeRequest(String toStatus, String note, Long expectedVersion) {
}
