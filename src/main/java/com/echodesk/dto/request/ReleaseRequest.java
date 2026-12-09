package com.echodesk.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 放回未认领。
 *
 * note 可选：写了会作为内部备注留在变更记录里（例如"缺少权限，需运维协助"）。
 * expectedVersion 可选：传了则严格校验，前端"我看到的就是这一版"时使用。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ReleaseRequest(String note, Long expectedVersion) {
}
