package com.echodesk.service;

import com.echodesk.auth.Authz;
import com.echodesk.auth.CurrentUser;
import com.echodesk.auth.Role;
import com.echodesk.classifier.ClassificationResult;
import com.echodesk.classifier.HybridClassifier;
import com.echodesk.common.ApiException;
import com.echodesk.common.ErrorCode;
import com.echodesk.common.PageResult;
import com.echodesk.dto.request.CategoryChangeRequest;
import com.echodesk.dto.request.ListQuery;
import com.echodesk.dto.request.NoteRequest;
import com.echodesk.dto.request.StatusChangeRequest;
import com.echodesk.dto.request.SubmitRequest;
import com.echodesk.dto.request.TicketQuery;
import com.echodesk.dto.request.ReleaseRequest;
import com.echodesk.dto.response.EventView;
import com.echodesk.dto.response.PartyView;
import com.echodesk.dto.response.SubmitResult;
import com.echodesk.dto.response.TicketView;
import com.echodesk.entity.TicketEntity;
import com.echodesk.entity.TicketEventEntity;
import com.echodesk.entity.UserEntity;
import com.echodesk.enums.Category;
import com.echodesk.enums.CategorySource;
import com.echodesk.enums.EventType;
import com.echodesk.enums.EventVisibility;
import com.echodesk.enums.Status;
import com.echodesk.mapper.TicketEventMapper;
import com.echodesk.mapper.TicketMapper;
import com.echodesk.mapper.UserMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 工单核心服务。
 *
 * 三条贯穿全类的约定：
 * 1. 身份只来自 CurrentUser（会话），任何方法都不接受请求体里的 user_id；
 * 2. 员工的可读范围恒等于"submitter_id = 自己"，条件由 mapper 拼进 SQL，不靠内存过滤；
 * 3. 并发一致性靠数据库条件更新（影响行数）判定，不靠先查后写。
 */
@Service
public class TicketService {

    private static final Logger log = LoggerFactory.getLogger(TicketService.class);

    private static final Pattern REQUEST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{8,64}$");
    private static final int MAX_CONTENT_LENGTH = 2000;
    private static final int MAX_KEYWORD_LENGTH = 50;
    private static final ZoneId CN = ZoneId.of("Asia/Shanghai");

    private final TicketMapper tickets;
    private final TicketEventMapper eventMapper;
    private final UserMapper users;
    private final HybridClassifier classifier;
    private final RateLimiter rateLimiter;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    public TicketService(TicketMapper tickets,
                         TicketEventMapper eventMapper,
                         UserMapper users,
                         HybridClassifier classifier,
                         RateLimiter rateLimiter,
                         ObjectMapper objectMapper,
                         TransactionTemplate transactionTemplate) {
        this.tickets = tickets;
        this.eventMapper = eventMapper;
        this.users = users;
        this.classifier = classifier;
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
        this.transactionTemplate = transactionTemplate;
    }

    // ==================================================================
    // 提交
    // ==================================================================

    public SubmitResult submit(CurrentUser me, SubmitRequest request) {
        if (request == null) {
            throw new ApiException(ErrorCode.INVALID_PARAM, "请求体不能为空");
        }
        // trim 是为了防止空格导致的错误
        String requestId = request.requestId() == null ? "" : request.requestId().trim();
        if (!REQUEST_ID_PATTERN.matcher(requestId).matches()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST_ID,
                    "request_id 需为 8-64 位字母、数字、下划线或短横线",
                    Map.of("field", "request_id"));
        }
        if (request.userId() != null || request.role() != null || request.submitterId() != null) {
            throw new ApiException(ErrorCode.INVALID_PARAM,
                    "请求体禁止携带身份字段（user_id / role / submitter_id），身份由登录态决定",
                    Map.of("field", "identity"));
        }

        String content = request.content() == null ? "" : request.content();
        String normalized = normalize(content);
        if (normalized.isEmpty()) {
            throw new ApiException(ErrorCode.CONTENT_EMPTY, "反馈内容不能为空", Map.of("field", "content"));
        }
        if (normalized.length() > MAX_CONTENT_LENGTH) {
            throw new ApiException(ErrorCode.CONTENT_TOO_LONG,
                    "反馈内容超过 " + MAX_CONTENT_LENGTH + " 字，请精简后提交",
                    Map.of("field", "content", "max_length", MAX_CONTENT_LENGTH));
        }
        // 60s提交10次，超过10次则拒绝
        if (!rateLimiter.tryAcquire(me.userId())) {
            throw new ApiException(ErrorCode.RATE_LIMITED, "提交过于频繁，请稍后再试",
                    Map.of("limit_per_minute", rateLimiter.limitPerMinute()));
        }

        TicketEntity existing = tickets.findByRequestId(requestId);
        if (existing != null) {
            return dedupe(existing, normalized, me);
        }

        // 分类在事务外完成：模型调用可能耗时数秒，不应占住数据库连接与行锁
        ClassificationResult classification = classifier.classify(content);

        Instant now = Instant.now();
        TicketEntity entity = new TicketEntity();
        entity.setRequestId(requestId);
        entity.setContent(content);
        entity.setContentNormalized(normalized);
        entity.setSubmitterId(me.userId());
        entity.setCategory(classification.category().code());
        entity.setCategorySource(classification.source().code());
        entity.setCategoryConfidence(classification.confidence());
        entity.setCategoryEvidence(writeEvidence(classification.evidence()));
        entity.setNeedsReview(classification.needsReview());
        entity.setStatus(Status.PENDING.code());
        entity.setSource(normalizeSource(request.source()));
        entity.setVersion(1L);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);

        try {
            transactionTemplate.executeWithoutResult(status -> {
                tickets.insert(entity);
                eventMapper.insert(newEvent(entity.getId(), EventType.CREATED, null,
                        Status.PENDING.code(), me.userId(), null, EventVisibility.PUBLIC, now));
            });
            return new SubmitResult(false, toView(entity, me, null, new HashMap<>()));
        } catch (DataIntegrityViolationException ex) {
            // 并发插入撞上唯一索引：回查后按幂等规则返回，不把 500 抛给用户
            TicketEntity concurrent = tickets.findByRequestId(requestId);
            if (concurrent != null) {
                return dedupe(concurrent, normalized, me);
            }
            throw ex;
        }
    }

    private SubmitResult dedupe(TicketEntity existing, String normalized, CurrentUser me) {
        boolean sameOwner = existing.getSubmitterId().equals(me.userId());
        boolean sameContent = existing.getContentNormalized().equals(normalized);
        if (sameOwner && sameContent) {
            return new SubmitResult(true, toView(existing, me, null, new HashMap<>()));
        }
        throw new ApiException(ErrorCode.REQUEST_ID_CONFLICT,
                sameOwner ? "该 request_id 已用于另一条内容不同的反馈，请重新生成编号" : "该 request_id 已被占用，请重新生成编号",
                Map.of("existing_ticket_id", existing.getId()));
    }

    // ==================================================================
    // 查询
    // ==================================================================

    public PageResult<TicketView> list(CurrentUser me, ListQuery query) {
        boolean scopeAll = "all".equalsIgnoreCase(query.scope());
        if (scopeAll && !me.isAgent()) {
            throw new ApiException(ErrorCode.FORBIDDEN_ROLE, "员工只能查看本人提交的反馈");
        }

        List<String> statuses = mapCodes(query.status(), Status::from, "status");
        List<String> categories = mapCodes(query.category(), Category::from, "category");
        String keyword = query.keyword() == null ? null : query.keyword().trim();
        if (keyword != null && keyword.length() > MAX_KEYWORD_LENGTH) {
            throw new ApiException(ErrorCode.INVALID_PARAM,
                    "关键词最长 " + MAX_KEYWORD_LENGTH + " 个字符", Map.of("field", "keyword"));
        }

        int page = normalizePage(query.page());
        int pageSize = normalizePageSize(query.pageSize());

        TicketQuery condition = new TicketQuery();
        condition.setScopeAll(scopeAll);
        condition.setAgentView(me.isAgent());
        condition.setViewerId(me.userId());
        condition.setStatuses(statuses);
        condition.setCategories(categories);
        condition.setNeedsReview(me.isAgent() ? query.needsReview() : null);
        condition.setKeyword(keyword == null || keyword.isEmpty() ? null : keyword.toLowerCase());
        condition.setFrom(query.createdFrom() == null ? null : parseTime(query.createdFrom(), false, "created_from"));
        condition.setTo(query.createdTo() == null ? null : parseTime(query.createdTo(), true, "created_to"));
        condition.setOrderBy(resolveSort(query.sort()));
        condition.setOffset((page - 1) * pageSize);
        condition.setSize(pageSize);
        // 应用认领人筛选
        applyAssignee(condition, query.assignee());

        long total = tickets.count(condition);
        List<TicketEntity> rows = total == 0 ? List.of() : tickets.list(condition);
        Map<String, PartyView> people = loadPeople(rows);
        List<TicketView> items = rows.stream()
                .map(ticket -> toView(ticket, me, null, people))
                .toList();
        return PageResult.of(items, page, pageSize, total);
    }

    public TicketView detail(CurrentUser me, long ticketId) {
        TicketEntity ticket = loadReadable(me, ticketId);
        List<EventView> eventViews = eventsOf(ticketId, me.isAgent());
        return toView(ticket, me, eventViews, new HashMap<>());
    }

    public PageResult<EventView> events(CurrentUser me, long ticketId, int page, int pageSize, boolean includeInternal) {
        loadReadable(me, ticketId);
        boolean withInternal = me.isAgent() && includeInternal;
        int current = normalizePage(page);
        int size = normalizePageSize(pageSize);
        long total = eventMapper.countByTicketId(ticketId, withInternal);
        List<TicketEventEntity> rows = total == 0
                ? List.of()
                : eventMapper.findByTicketId(ticketId, withInternal, (current - 1) * size, size);
        return PageResult.of(mapEvents(rows), current, size, total);
    }

    // ==================================================================
    // 处理动作
    // ==================================================================

    @Transactional
    public TicketView claim(CurrentUser me, long ticketId) {
        Authz.requireAgent(me);
        TicketEntity ticket = tickets.findById(ticketId);
        if (ticket == null) {
            throw notFound();
        }

        if (me.userId().equals(ticket.getAssigneeId())) {
            // 重复认领按幂等处理，前端刷新时不会看到报错
            return toView(ticket, me, eventsOf(ticketId, true), new HashMap<>());
        }
        if (ticket.getAssigneeId() != null) {
            throw alreadyClaimed(ticket);
        }
        if (!ticket.isPending()) {
            throw new ApiException(ErrorCode.INVALID_TRANSITION,
                    "当前状态不可认领", Map.of("current_status", ticket.getStatus()));
        }

        Instant now = Instant.now();
        int affected = tickets.claimIfUnassigned(ticketId, me.userId(), Status.PENDING.code(), now);
        if (affected == 0) {
            TicketEntity fresh = tickets.findById(ticketId);
            if (fresh == null) {
                throw notFound();
            }
            if (me.userId().equals(fresh.getAssigneeId())) {
                return toView(fresh, me, eventsOf(ticketId, true), new HashMap<>());
            }
            throw alreadyClaimed(fresh);
        }

        eventMapper.insert(newEvent(ticketId, EventType.CLAIMED, null, me.userId(), me.userId(), null,
                EventVisibility.PUBLIC, now));
        TicketEntity fresh = tickets.findById(ticketId);
        return toView(fresh, me, eventsOf(ticketId, true), new HashMap<>());
    }

    @Transactional
    public TicketView changeStatus(CurrentUser me, long ticketId, StatusChangeRequest request) {
        Authz.requireAgent(me);
        if (request == null || request.toStatus() == null || request.toStatus().isBlank()) {
            throw new ApiException(ErrorCode.INVALID_PARAM, "to_status 不能为空", Map.of("field", "to_status"));
        }
        Status target;
        try {
            target = Status.from(request.toStatus());
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.INVALID_PARAM, "to_status 取值非法", Map.of("field", "to_status"));
        }
        if (request.expectedVersion() == null) {
            throw new ApiException(ErrorCode.INVALID_PARAM, "expected_version 必填，用于乐观锁校验",
                    Map.of("field", "expected_version"));
        }

        TicketEntity ticket = tickets.findById(ticketId);
        if (ticket == null) {
            throw notFound();
        }
        Status current = ticket.statusValue();
        if (!current.canTransitionTo(target)) {
            throw new ApiException(ErrorCode.INVALID_TRANSITION,
                    "不允许从「" + current.label() + "」直接流转到「" + target.label() + "」"
                            + (current == Status.PENDING && target == Status.COMPLETED ? "，请先认领" : ""),
                    Map.of("current_status", current.code(), "to_status", target.code()));
        }

        String note = request.note() == null ? "" : request.note().trim();
        if (current.requiresNote(target) && (note.length() < 5 || note.length() > 500)) {
            throw new ApiException(ErrorCode.INVALID_PARAM,
                    "该流转必须填写 5-500 字的说明", Map.of("field", "note"));
        }
        if (note.length() > 500) {
            throw new ApiException(ErrorCode.INVALID_PARAM,
                    "说明最长 500 字", Map.of("field", "note"));
        }

        Instant now = Instant.now();
        long expectedVersion = request.expectedVersion();
        String assignee = ticket.getAssigneeId();

        // 处理权校验：只有认领了这条记录的人才能推进它的状态
        if (!me.userId().equals(assignee)) {
            if (assignee == null) {
                throw new ApiException(ErrorCode.NOT_TICKET_OWNER,
                        "该记录还未认领，请先认领再处理", Map.of("current_assignee", "", "required_action", "claim"));
            }
            throw notOwner(ticket);
        }

        Instant completedAt = target == Status.COMPLETED ? now : null;
        Instant claimedAt = ticket.getClaimedAt() == null ? now : ticket.getClaimedAt();

        int affected = tickets.updateStatusIfVersion(ticketId, target.code(),
                expectedVersion, me.userId(), completedAt, claimedAt, now);
        if (affected == 0) {
            TicketEntity fresh = tickets.findById(ticketId);
            if (fresh == null) {
                throw notFound();
            }
            // 期间被放回池子或转走：报归属冲突比报版本冲突更接近真实原因
            if (!me.userId().equals(fresh.getAssigneeId())) {
                throw notOwner(fresh);
            }
            throw new ApiException(ErrorCode.VERSION_CONFLICT,
                    "记录已被他人修改，请刷新后重试",
                    Map.of("current_version", fresh.getVersion(), "current_status", fresh.getStatus()));
        }

        eventMapper.insert(newEvent(ticketId, EventType.STATUS_CHANGED, current.code(), target.code(),
                me.userId(), note.isEmpty() ? null : note, EventVisibility.PUBLIC, now));
        TicketEntity fresh = tickets.findById(ticketId);
        return toView(fresh, me, eventsOf(ticketId, true), new HashMap<>());
    }

    @Transactional
    public TicketView correctCategory(CurrentUser me, long ticketId, CategoryChangeRequest request) {
        Authz.requireAgent(me);
        if (request == null || request.category() == null || request.category().isBlank()) {
            throw new ApiException(ErrorCode.INVALID_PARAM, "category 不能为空", Map.of("field", "category"));
        }
        Category target;
        try {
            target = Category.from(request.category());
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.INVALID_PARAM, "category 取值非法", Map.of("field", "category"));
        }
        String reason = request.reason() == null ? "" : request.reason().trim();
        if (reason.length() < 5 || reason.length() > 200) {
            throw new ApiException(ErrorCode.INVALID_PARAM, "修正原因需 5-200 字", Map.of("field", "reason"));
        }

        TicketEntity ticket = tickets.findById(ticketId);
        if (ticket == null) {
            throw notFound();
        }
        requireOwner(me, ticket);
        Category previous = ticket.categoryValue();
        Instant now = Instant.now();
        tickets.correctCategory(ticketId, target.code(), CategorySource.MANUAL.code(), me.userId(), now);
        eventMapper.insert(newEvent(ticketId, EventType.CATEGORY_CORRECTED, previous.code(), target.code(),
                me.userId(), reason, EventVisibility.INTERNAL, now));

        TicketEntity fresh = tickets.findById(ticketId);
        return toView(fresh, me, eventsOf(ticketId, true), new HashMap<>());
    }

    @Transactional
    public TicketView addNote(CurrentUser me, long ticketId, NoteRequest request) {
        Authz.requireAgent(me);
        String content = request == null || request.content() == null ? "" : request.content().trim();
        if (content.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_PARAM, "备注内容不能为空", Map.of("field", "content"));
        }
        if (content.length() > 1000) {
            throw new ApiException(ErrorCode.INVALID_PARAM, "备注最长 1000 字", Map.of("field", "content"));
        }

        TicketEntity ticket = tickets.findById(ticketId);
        if (ticket == null) {
            throw notFound();
        }
        requireOwner(me, ticket);
        // 备注不改变业务状态，因此不递增 version，避免让其他正在查看详情的同学被迫刷新
        eventMapper.insert(newEvent(ticketId, EventType.NOTE_ADDED, null, null,
                me.userId(), content, EventVisibility.INTERNAL, Instant.now()));
        return toView(ticket, me, eventsOf(ticketId, true), new HashMap<>());
    }

    /**
     * 放回未认领：处理人遇到处理不了的情况，把单交回池子。
     *
     * 为什么用独立动作而不是"改状态为待处理"：放回必须同时清掉处理人、认领时间、完成时间，
     * 否则会留下"待处理但挂着一个人"的中间态，谁也认领不了、责任还挂在原处理人身上。
     * 允许从待处理·已认领 / 处理中 / 已完成任一阶段放回——已完成后发现问题也能交回。
     */
    @Transactional
    public TicketView release(CurrentUser me, long ticketId, ReleaseRequest request) {
        Authz.requireAgent(me);
        TicketEntity ticket = tickets.findById(ticketId);
        if (ticket == null) {
            throw notFound();
        }
        requireOwner(me, ticket);

        String note = request == null || request.note() == null ? "" : request.note().trim();
        if (!note.isEmpty() && (note.length() < 5 || note.length() > 200)) {
            throw new ApiException(ErrorCode.INVALID_PARAM, "放回原因需 5-200 字", Map.of("field", "note"));
        }

        long expectedVersion = request == null || request.expectedVersion() == null
                ? ticket.getVersion() : request.expectedVersion();
        Instant now = Instant.now();
        int affected = tickets.release(ticketId, me.userId(), expectedVersion, now);
        if (affected == 0) {
            TicketEntity fresh = tickets.findById(ticketId);
            if (fresh == null) {
                throw notFound();
            }
            if (!me.userId().equals(fresh.getAssigneeId())) {
                throw notOwner(fresh);
            }
            throw new ApiException(ErrorCode.VERSION_CONFLICT,
                    "记录已被他人修改，请刷新后重试",
                    Map.of("current_version", fresh.getVersion(), "current_status", fresh.getStatus()));
        }

        eventMapper.insert(newEvent(ticketId, EventType.RELEASED, me.userId(), null,
                me.userId(), null, EventVisibility.PUBLIC, now));
        if (!note.isEmpty()) {
            eventMapper.insert(newEvent(ticketId, EventType.NOTE_ADDED, null, null,
                    me.userId(), "【放回原因】" + note, EventVisibility.INTERNAL, now));
        }

        TicketEntity fresh = tickets.findById(ticketId);
        return toView(fresh, me, eventsOf(ticketId, true), new HashMap<>());
    }

    /**
     * 提交人撤销：只允许"自己的单、还没人认领、仍是待处理"。
     * 认领之后撤销会让技术人员的投入凭空消失，因此由 SQL 的三重条件挡住，不做例外。
     */
    @Transactional
    public TicketView cancel(CurrentUser me, long ticketId) {
        TicketEntity ticket = tickets.findById(ticketId);
        if (ticket == null || !ticket.getSubmitterId().equals(me.userId())) {
            // 非本人提交一律 404，避免用自增 id 试探他人记录
            throw notFound();
        }
        if (ticket.statusValue() == Status.CANCELLED) {
            return toView(ticket, me, eventsOf(ticketId, me.isAgent()), new HashMap<>());
        }

        Instant now = Instant.now();
        int affected = tickets.cancel(ticketId, me.userId(),
                Status.PENDING.code(), Status.CANCELLED.code(), now);
        if (affected == 0) {
            TicketEntity fresh = tickets.findById(ticketId);
            throw new ApiException(ErrorCode.INVALID_TRANSITION,
                    fresh != null && fresh.getAssigneeId() != null
                            ? "该记录已被「" + nameOf(fresh.getAssigneeId()) + "」认领，无法撤销"
                            : "当前状态不可撤销",
                    Map.of("current_status", fresh == null ? "" : fresh.getStatus()));
        }

        eventMapper.insert(newEvent(ticketId, EventType.CANCELLED, Status.PENDING.code(),
                Status.CANCELLED.code(), me.userId(), null, EventVisibility.PUBLIC, now));
        TicketEntity fresh = tickets.findById(ticketId);
        return toView(fresh, me, eventsOf(ticketId, me.isAgent()), new HashMap<>());
    }

    // ==================================================================
    // 内部工具
    // ==================================================================

    private void applyAssignee(TicketQuery condition, String assignee) {
        if (assignee == null || assignee.isBlank()) {
            return;
        }
        String value = assignee.trim();
        if ("me".equalsIgnoreCase(value)) {
            condition.setAssigneeMode("me");
        } else if ("unassigned".equalsIgnoreCase(value)) {
            condition.setAssigneeMode("unassigned");
        } else {
            condition.setAssigneeMode("user");
            condition.setAssigneeValue(value);
        }
    }

    private TicketEntity loadReadable(CurrentUser me, long ticketId) {
        TicketEntity ticket = tickets.findById(ticketId);
        if (ticket == null) {
            throw notFound();
        }
        if (!me.isAgent() && !ticket.getSubmitterId().equals(me.userId())) {
            // 返回 404 而非 403：403 等于确认该编号存在，配合自增 id 可被枚举
            throw notFound();
        }
        return ticket;
    }

    private ApiException notFound() {
        return new ApiException(ErrorCode.TICKET_NOT_FOUND, "记录不存在或不在当前可见范围内");
    }

    /**
     * 认领抢输。
     *
     * assigneeId 必须容忍 null：并发认领时，条件更新影响 0 行说明对方已提交，
     * 但本事务的快照读仍可能看到更新前的 assignee_id（REPEATABLE READ），
     * 直接塞进 Map.of 会因不接受 null 抛 NPE，把 409 变成 500。
     */
    private ApiException alreadyClaimed(TicketEntity ticket) {
        String assignee = ticket == null ? null : ticket.getAssigneeId();
        Map<String, Object> details = new HashMap<>();
        details.put("current_assignee", assignee == null ? "" : assignee);
        details.put("current_assignee_name", nameOf(assignee));
        return new ApiException(ErrorCode.ALREADY_CLAIMED, "该记录已被其他处理人认领", details);
    }

    /** 处理权校验：改写状态、分类、备注、放回，都必须先确认"这条单归我"。 */
    private void requireOwner(CurrentUser me, TicketEntity ticket) {
        if (!me.userId().equals(ticket.getAssigneeId())) {
            throw notOwner(ticket);
        }
    }

    /**
     * 非处理人访问：403，而不是 409。
     *
     * 这里不引导"接手"——流程上接手只有一条路：原处理人放回池子，别人再认领。
     * 报 403 能让前端直接说清"这不是你的单"，避免出现"确认一下就抢走"的错觉。
     */
    private ApiException notOwner(TicketEntity ticket) {
        Map<String, Object> details = new HashMap<>();
        details.put("current_assignee", ticket.getAssigneeId() == null ? "" : ticket.getAssigneeId());
        details.put("current_assignee_name", nameOf(ticket.getAssigneeId()));
        return new ApiException(ErrorCode.NOT_TICKET_OWNER,
                "只有当前处理人可以操作该记录", details);
    }

    private String nameOf(String userId) {
        if (userId == null) {
            return "";
        }
        UserEntity user = users.findById(userId);
        return user == null ? userId : user.getName();
    }

    private TicketView toView(TicketEntity ticket, CurrentUser me, List<EventView> events,
                              Map<String, PartyView> people) {
        PartyView submitter = people.computeIfAbsent(ticket.getSubmitterId(), this::party);
        PartyView assignee = ticket.getAssigneeId() == null
                ? null
                : people.computeIfAbsent(ticket.getAssigneeId(), this::party);
        Category category = ticket.categoryValue();
        Status status = ticket.statusValue();
        return new TicketView(
                ticket.getId(),
                ticket.getRequestId(),
                ticket.getContent(),
                category,
                category.label(),
                CategorySource.from(ticket.getCategorySource()),
                ticket.getCategoryConfidence(),
                readEvidence(ticket.getCategoryEvidence()),
                ticket.isNeedsReview(),
                status,
                statusLabel(ticket, status),
                submitter,
                assignee,
                ticket.getCreatedAt(),
                ticket.getUpdatedAt(),
                ticket.getCompletedAt(),
                ticket.getVersion(),
                allowedActions(ticket, me),
                events);
    }

    /**
     * 待处理要再分一层"未认领 / 已认领"，因为两者的可操作性完全不同：
     * 未认领谁都能认领，已认领只有处理人能推进。数据库仍是一个 pending 状态，
     * 展示差异只在这一处生成，前端不用自己拼。
     */
    private String statusLabel(TicketEntity ticket, Status status) {
        if (status == Status.PENDING) {
            return ticket.getAssigneeId() == null ? "待处理 · 未认领" : "待处理 · 已认领";
        }
        return status.label();
    }

    /**
     * 可执行动作由服务端计算，前端只渲染。
     *
     * 规则：
     * 未认领的待处理单只有「认领」；认领之后才出现开始处理、改分类、加备注、放回；
     * 别人的单一律空数组——只读，不提供任何入口。
     */
    private List<String> allowedActions(TicketEntity ticket, CurrentUser me) {
        if (me.isAgent()) {
            List<String> actions = new ArrayList<>();
            boolean mine = me.userId().equals(ticket.getAssigneeId());
            if (!mine) {
                if (ticket.isPending() && ticket.getAssigneeId() == null) {
                    actions.add("claim");
                }
                return actions;
            }
            switch (ticket.statusValue()) {
                case PENDING -> actions.add("start");
                case IN_PROGRESS -> actions.add("complete");
                case COMPLETED -> actions.add("reopen");
                case CANCELLED -> {
                    return actions;
                }
            }
            actions.add("release");
            actions.add("correct_category");
            actions.add("add_note");
            return actions;
        }
        // 提交人只能撤销"还没人接手"的单
        if (ticket.getSubmitterId().equals(me.userId())
                && ticket.isPending() && ticket.getAssigneeId() == null) {
            return List.of("cancel");
        }
        return List.of();
    }

    private PartyView party(String userId) {
        UserEntity user = users.findById(userId);
        if (user == null) {
            return new PartyView(userId, userId, "");
        }
        return new PartyView(user.getUserId(), user.getName(), user.getDept());
    }

    private Map<String, PartyView> loadPeople(List<TicketEntity> pageContent) {
        Map<String, PartyView> people = new HashMap<>();
        if (pageContent.isEmpty()) {
            return people;
        }
        Set<String> ids = new LinkedHashSet<>();
        for (TicketEntity ticket : pageContent) {
            ids.add(ticket.getSubmitterId());
            if (ticket.getAssigneeId() != null) {
                ids.add(ticket.getAssigneeId());
            }
        }
        for (UserEntity user : users.findByIds(new ArrayList<>(ids))) {
            people.put(user.getUserId(), new PartyView(user.getUserId(), user.getName(), user.getDept()));
        }
        return people;
    }

    private List<EventView> eventsOf(long ticketId, boolean includeInternal) {
        return mapEvents(eventMapper.findAllByTicketId(ticketId, includeInternal));
    }

    private List<EventView> mapEvents(List<TicketEventEntity> rows) {
        Map<String, PartyView> people = new HashMap<>();
        return rows.stream()
                .map(event -> new EventView(
                        event.getId(),
                        event.getEventType(),
                        event.getFromValue(),
                        event.getToValue(),
                        people.computeIfAbsent(event.getOperatorId(), this::party),
                        event.getNote(),
                        event.getVisibility(),
                        event.getCreatedAt()))
                .toList();
    }

    private TicketEventEntity newEvent(long ticketId, EventType type, String fromValue, String toValue,
                                       String operatorId, String note, EventVisibility visibility, Instant at) {
        TicketEventEntity event = new TicketEventEntity();
        event.setTicketId(ticketId);
        event.setEventType(type.code());
        event.setFromValue(fromValue);
        event.setToValue(toValue);
        event.setOperatorId(operatorId);
        event.setNote(note);
        event.setVisibility(visibility.code());
        event.setCreatedAt(at);
        return event;
    }
    /** 规范化内容，去空格，合并多个空格 */
    private String normalize(String content) {
        return content.trim().replaceAll("\\s+", " ");
    }

    private String normalizeSource(String source) {
        if (source == null || source.isBlank()) {
            return "web";
        }
        String value = source.trim().toLowerCase();
        return switch (value) {
            case "web", "im", "email", "api" -> value;
            default -> "web";
        };
    }

    private int normalizePage(int page) {
        return Math.max(1, page);
    }

    private int normalizePageSize(int pageSize) {
        if (pageSize <= 0) {
            return 20;
        }
        return Math.min(pageSize, 100);
    }

    /** 排序键在白名单内映射成 mapper 认识的值，避免把用户输入拼进 ORDER BY。 */
    private String resolveSort(String sort) {
        String key = sort == null ? "created_at_desc" : sort.trim();
        return switch (key) {
            case "created_at_asc", "updated_at_desc", "created_at_desc" -> key;
            default -> "created_at_desc";
        };
    }

    private Instant parseTime(String value, boolean endExclusive, String field) {
        String text = value.trim();
        if (text.isEmpty()) {
            throw new ApiException(ErrorCode.INVALID_PARAM, "时间不能为空", Map.of("field", field));
        }
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeParseException ignored) {
            // 继续尝试其他格式
        }
        try {
            return LocalDateTime.parse(text).atZone(CN).toInstant();
        } catch (DateTimeParseException ignored) {
            // 继续尝试其他格式
        }
        try {
            LocalDate date = LocalDate.parse(text);
            LocalDate effective = endExclusive ? date.plusDays(1) : date;
            return effective.atStartOfDay(CN).toInstant();
        } catch (DateTimeParseException ex) {
            throw new ApiException(ErrorCode.INVALID_PARAM, "时间格式不正确，建议使用 2026-12-01 或 2026-12-01T10:00:00",
                    Map.of("field", field));
        }
    }
    // 映射状态码或分类码
   
    private List<String> mapCodes(List<String> raw, Function<String, Object> parser, String field) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<String> codes = new ArrayList<>();
        for (String value : raw) {
            if (value == null || value.isBlank()) {
                continue;
            }
            try {
                Object parsed = parser.apply(value.trim());
                codes.add(parsed instanceof Status status ? status.code()
                        : parsed instanceof Category category ? category.code()
                        : value.trim());
            } catch (IllegalArgumentException ex) {
                throw new ApiException(ErrorCode.INVALID_PARAM,
                        field + " 取值非法：" + value, Map.of("field", field));
            }
        }
        return codes;
    }

    private String writeEvidence(List<String> evidence) {
        if (evidence == null || evidence.isEmpty()) {
            return "[]";
        }
        try {
            return objectMapper.writeValueAsString(evidence.subList(0, Math.min(3, evidence.size())));
        } catch (Exception ex) {
            log.warn("分类证据序列化失败，按空数组处理：{}", ex.toString());
            return "[]";
        }
    }

    private List<String> readEvidence(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }
}
