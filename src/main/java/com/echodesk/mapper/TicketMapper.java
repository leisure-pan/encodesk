package com.echodesk.mapper;

import com.echodesk.dto.request.TicketQuery;
import com.echodesk.entity.KeyCount;
import com.echodesk.entity.TicketEntity;
import com.echodesk.entity.TicketTimestamps;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 工单数据访问。SQL 全部在 resources/mapper/TicketMapper.xml。
 *
 * 三个条件更新方法（claimIfUnassigned / updateStatusIfVersion / release）
 * 都返回影响行数：0 表示并发冲突或前置条件不满足，由 service 转成 409，不做"先查后写"。
 */
@Mapper
public interface TicketMapper {

    int insert(TicketEntity ticket);

    TicketEntity findById(@Param("id") long id);

    TicketEntity findByRequestId(@Param("requestId") String requestId);

    List<TicketEntity> list(@Param("q") TicketQuery query);

    long count(@Param("q") TicketQuery query);

    /** 认领：只占处理人，不改状态——认领后的展示态是"待处理·已认领"，开始处理才转处理中。 */
    int claimIfUnassigned(@Param("id") long id,
                          @Param("userId") String userId,
                          @Param("pending") String pending,
                          @Param("now") Instant now);

    int updateStatusIfVersion(@Param("id") long id,
                              @Param("toStatus") String toStatus,
                              @Param("expectedVersion") long expectedVersion,
                              @Param("operatorId") String operatorId,
                              @Param("completedAt") Instant completedAt,
                              @Param("claimedAt") Instant claimedAt,
                              @Param("now") Instant now);

    int correctCategory(@Param("id") long id,
                        @Param("category") String category,
                        @Param("source") String source,
                        @Param("operatorId") String operatorId,
                        @Param("now") Instant now);

    /**
     * 放回未认领：处理人主动交回池子。
     * 条件锁 assignee_id 与 version，只有当前处理人能放回，返回 0 即已被改动。
     */
    int release(@Param("id") long id,
                @Param("assigneeId") String assigneeId,
                @Param("expectedVersion") long expectedVersion,
                @Param("now") Instant now);

    /**
     * 员工撤销：仅限"自己提交、还没人认领、且仍是待处理"的记录。
     * 条件写在 SQL 里，返回 0 表示状态已变（被认领或已处理），由 service 转成 409。
     */
    int cancel(@Param("id") long id,
               @Param("submitterId") String submitterId,
               @Param("pending") String pending,
               @Param("cancelled") String cancelled,
               @Param("now") Instant now);

    List<KeyCount> countByStatus(@Param("from") Instant from);

    List<KeyCount> countByCategory(@Param("from") Instant from);

    long countCreatedSince(@Param("from") Instant from);

    long countNeedsReview(@Param("from") Instant from);

    /** 只取三个时间点，用于算平均响应与解决时长。 */
    List<TicketTimestamps> findTimestamps(@Param("from") Instant from);
}
