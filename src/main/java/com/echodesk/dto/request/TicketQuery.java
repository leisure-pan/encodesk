package com.echodesk.dto.request;

import java.time.Instant;
import java.util.List;

/**
 * 工单列表查询条件（DAO 入参）。
 * 用可变 POJO 而非 record：MyBatis 通过 getter 反射取值，POJO 最稳。
 * orderBy 只接受服务端白名单里的值，SQL 里再用 <choose> 展开，不做字符串拼接。
 */
public class TicketQuery {

    /** true = 技术支持看全量；false = 只看自己提交的。 */
    private boolean scopeAll;
    /** 当前登录者，用于行级过滤与 assignee=me。 */
    private String viewerId;
    /**
     * true = 查询者是技术支持。此时 scope=mine 的语义不是"我提交的"，
     * 而是"池子里待认领的 + 我正在处理的"，由 SQL 里的 poolOrMine 分支实现。
     */
    private boolean agentView;
    private List<String> statuses;
    private List<String> categories;
    /** null / me / unassigned / user */
    private String assigneeMode;
    private String assigneeValue;
    private Boolean needsReview;
    private String keyword;
    private Instant from;
    private Instant to;
    private String orderBy;
    private int offset;
    private int size;

    public boolean isScopeAll() {
        return scopeAll;
    }

    public void setScopeAll(boolean scopeAll) {
        this.scopeAll = scopeAll;
    }

    public String getViewerId() {
        return viewerId;
    }

    public boolean isAgentView() {
        return agentView;
    }

    public void setAgentView(boolean agentView) {
        this.agentView = agentView;
    }

    public void setViewerId(String viewerId) {
        this.viewerId = viewerId;
    }

    public List<String> getStatuses() {
        return statuses;
    }

    public void setStatuses(List<String> statuses) {
        this.statuses = statuses;
    }

    public List<String> getCategories() {
        return categories;
    }

    public void setCategories(List<String> categories) {
        this.categories = categories;
    }

    public String getAssigneeMode() {
        return assigneeMode;
    }

    public void setAssigneeMode(String assigneeMode) {
        this.assigneeMode = assigneeMode;
    }

    public String getAssigneeValue() {
        return assigneeValue;
    }

    public void setAssigneeValue(String assigneeValue) {
        this.assigneeValue = assigneeValue;
    }

    public Boolean getNeedsReview() {
        return needsReview;
    }

    public void setNeedsReview(Boolean needsReview) {
        this.needsReview = needsReview;
    }

    public String getKeyword() {
        return keyword;
    }

    public void setKeyword(String keyword) {
        this.keyword = keyword;
    }

    public Instant getFrom() {
        return from;
    }

    public void setFrom(Instant from) {
        this.from = from;
    }

    public Instant getTo() {
        return to;
    }

    public void setTo(Instant to) {
        this.to = to;
    }

    public String getOrderBy() {
        return orderBy;
    }

    public void setOrderBy(String orderBy) {
        this.orderBy = orderBy;
    }

    public int getOffset() {
        return offset;
    }

    public void setOffset(int offset) {
        this.offset = offset;
    }

    public int getSize() {
        return size;
    }

    public void setSize(int size) {
        this.size = size;
    }
}
