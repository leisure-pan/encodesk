package com.echodesk.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 追加内部备注的请求体。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record NoteRequest(String content) {
}
