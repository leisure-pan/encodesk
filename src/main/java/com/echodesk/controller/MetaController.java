package com.echodesk.controller;

import com.echodesk.auth.Role;
import com.echodesk.common.ApiResponse;
import com.echodesk.enums.Category;
import com.echodesk.enums.CategorySource;
import com.echodesk.enums.EventType;
import com.echodesk.enums.Status;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 枚举字典。中文标签由后端单点维护，前端不硬编码，避免两侧文案漂移。
 */
@RestController
@RequestMapping("/api/v1/meta")
public class MetaController {

    public record DictItem(String value, String label) {
    }
    /**
     * 获取所有枚举字典。
     */
    @GetMapping("/dictionaries")
    public ApiResponse<Map<String, Object>> dictionaries() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("categories", Arrays.stream(Category.values())
                .map(category -> new DictItem(category.code(), category.label()))
                .toList());
        data.put("statuses", Arrays.stream(Status.values())
                .map(status -> new DictItem(status.code(), status.label()))
                .toList());
        data.put("category_sources", Arrays.stream(CategorySource.values())
                .map(source -> new DictItem(source.code(), labelOf(source)))
                .toList());
        data.put("event_types", Arrays.stream(EventType.values())
                .map(type -> new DictItem(type.code(), labelOf(type)))
                .toList());
        data.put("roles", Arrays.stream(Role.values())
                .map(role -> new DictItem(role.code(), role.label()))
                .toList());
        return ApiResponse.ok(data);
    }

    private String labelOf(CategorySource source) {
        return switch (source) {
            case RULE -> "规则判定";
            case MODEL -> "模型判定";
            case MANUAL -> "人工修正";
            case FALLBACK -> "降级为待确认";
        };
    }

    private String labelOf(EventType type) {
        return switch (type) {
            case CREATED -> "创建";
            case CLAIMED -> "认领";
            case TRANSFERRED -> "转单";
            case RELEASED -> "放回未认领";
            case CANCELLED -> "提交人撤销";
            case STATUS_CHANGED -> "状态变更";
            case CATEGORY_CORRECTED -> "分类修正";
            case NOTE_ADDED -> "内部备注";
        };
    }
}
