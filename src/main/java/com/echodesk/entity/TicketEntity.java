package com.echodesk.entity;

import com.echodesk.enums.Category;
import com.echodesk.enums.Status;
import java.time.Instant;

/**
 * 工单主表实体，对应 tickets 表。
 * 纯数据载体：不放业务判断，状态机在枚举里、授权在 service 里。
 */
public class TicketEntity {

    private Long id;
    private String requestId;
    private String content;
    private String contentNormalized;
    private String submitterId;
    private String category;
    private String categorySource;
    private Double categoryConfidence;
    private String categoryEvidence = "[]";
    private boolean needsReview;
    private String status;
    private String assigneeId;
    private String source = "web";
    private long version = 1L;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant claimedAt;
    private Instant completedAt;

    public Status statusValue() {
        return Status.from(status);
    }

    public Category categoryValue() {
        return Category.from(category);
    }

    public boolean isPending() {
        return Status.PENDING.code().equals(status);
    }

    public boolean isCompleted() {
        return Status.COMPLETED.code().equals(status);
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getRequestId() {
        return requestId;
    }

    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getContentNormalized() {
        return contentNormalized;
    }

    public void setContentNormalized(String contentNormalized) {
        this.contentNormalized = contentNormalized;
    }

    public String getSubmitterId() {
        return submitterId;
    }

    public void setSubmitterId(String submitterId) {
        this.submitterId = submitterId;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getCategorySource() {
        return categorySource;
    }

    public void setCategorySource(String categorySource) {
        this.categorySource = categorySource;
    }

    public Double getCategoryConfidence() {
        return categoryConfidence;
    }

    public void setCategoryConfidence(Double categoryConfidence) {
        this.categoryConfidence = categoryConfidence;
    }

    public String getCategoryEvidence() {
        return categoryEvidence;
    }

    public void setCategoryEvidence(String categoryEvidence) {
        this.categoryEvidence = categoryEvidence;
    }

    public boolean isNeedsReview() {
        return needsReview;
    }

    public void setNeedsReview(boolean needsReview) {
        this.needsReview = needsReview;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getAssigneeId() {
        return assigneeId;
    }

    public void setAssigneeId(String assigneeId) {
        this.assigneeId = assigneeId;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public long getVersion() {
        return version;
    }

    public void setVersion(long version) {
        this.version = version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Instant getClaimedAt() {
        return claimedAt;
    }

    public void setClaimedAt(Instant claimedAt) {
        this.claimedAt = claimedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}
