package com.echodesk.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * 工单状态。
 *
 * 状态机（技术侧）：待处理 → 处理中 → 已完成 → （发现问题）处理中
 * 「待处理」内部再按 assignee 区分未认领 / 已认领两种展示态，不额外加数据库状态：
 * pending + assignee IS NULL = 待处理·未认领（谁都能看到，谁都能认领）
 * pending + assignee NOT NULL = 待处理·已认领（只有处理人能推进）
 *
 * 放回未认领（release）与员工取消（cancel）是独立动作，不走这里的流转判定：
 * 前者要把处理人和认领时间一起清掉，后者是终态，都不适合用"改状态"表达。
 */
public enum Status {

    PENDING("pending", "待处理"),
    IN_PROGRESS("in_progress", "处理中"),
    COMPLETED("completed", "已完成"),
    CANCELLED("cancelled", "已取消");

    private final String code;
    private final String label;

    Status(String code, String label) {
        this.code = code;
        this.label = label;
    }

    @JsonValue
    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    @JsonCreator
    public static Status from(String code) {
        for (Status status : values()) {
            if (status.code.equalsIgnoreCase(code)) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知状态：" + code);
    }

    /**
     * 允许的流转。
     * pending 不能直达 completed：跳过"开始处理"等于跳过处理过程；
     * completed 可以回到 in_progress，对应"完成后又发现问题"。
     */
    public boolean canTransitionTo(Status target) {
        return switch (this) {
            case PENDING -> target == IN_PROGRESS;
            case IN_PROGRESS -> target == COMPLETED;
            case COMPLETED -> target == IN_PROGRESS;
            case CANCELLED -> false;
        };
    }

    /** 这些流转必须写明结论/原因，便于回溯，也让提交者知道发生了什么。 */
    public boolean requiresNote(Status target) {
        return target == COMPLETED || this == COMPLETED;
    }
}
