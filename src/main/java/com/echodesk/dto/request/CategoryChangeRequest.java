package com.echodesk.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 修正分类的请求体，reason 必填并写入变更记录。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CategoryChangeRequest(String category, String reason) {
}
