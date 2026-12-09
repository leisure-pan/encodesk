package com.echodesk.controller;

import com.echodesk.auth.CurrentUserHolder;
import com.echodesk.common.ApiResponse;
import com.echodesk.common.PageResult;
import com.echodesk.dto.request.CategoryChangeRequest;
import com.echodesk.dto.request.ListQuery;
import com.echodesk.dto.request.NoteRequest;
import com.echodesk.dto.request.StatusChangeRequest;
import com.echodesk.dto.request.SubmitRequest;
import com.echodesk.dto.request.ReleaseRequest;
import com.echodesk.dto.response.EventView;
import com.echodesk.dto.response.SubmitResult;
import com.echodesk.dto.response.TicketView;
import com.echodesk.service.TicketService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 工单接口。只做参数装配与响应包装，业务规则全部在 service 层。 */
@RestController
@RequestMapping("/api/v1/tickets")
public class TicketController {

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    /** 201 表示新建，200 表示同 request_id 的重复提交，前端据此提示不同文案。 */
    @PostMapping
    public ResponseEntity<ApiResponse<SubmitResult>> submit(@RequestBody(required = false) SubmitRequest request) {
      //    
        SubmitResult result = ticketService.submit(CurrentUserHolder.require(), request);
        // 重复提交返回 200，新建返回 201
        HttpStatus status = result.deduplicated() ? HttpStatus.OK : HttpStatus.CREATED;
        String message = result.deduplicated() ? "deduplicated" : "created";
        return ResponseEntity.status(status).body(ApiResponse.ok(message, result));
    }

    @GetMapping
    public ApiResponse<PageResult<TicketView>> list(
            @RequestParam(defaultValue = "mine") String scope,
            @RequestParam(required = false) List<String> status,
            @RequestParam(required = false) List<String> category,
            @RequestParam(required = false) String assignee,
            @RequestParam(name = "needs_review", required = false) Boolean needsReview,
            @RequestParam(required = false) String keyword,
            @RequestParam(name = "created_from", required = false) String createdFrom,
            @RequestParam(name = "created_to", required = false) String createdTo,
            @RequestParam(defaultValue = "created_at_desc") String sort,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(name = "page_size", defaultValue = "20") int pageSize) {

        ListQuery query = new ListQuery(scope, status, category, assignee, needsReview, keyword,
                createdFrom, createdTo, sort, page, pageSize);
        return ApiResponse.ok(ticketService.list(CurrentUserHolder.require(), query));
    }

    /** 转单选择器已下线：转单改为「放回未认领」，不再需要选人名单。 */
    @GetMapping("/{ticketId}")
    public ApiResponse<TicketView> detail(@PathVariable long ticketId) {
        return ApiResponse.ok(ticketService.detail(CurrentUserHolder.require(), ticketId));
    }

    @GetMapping("/{ticketId}/events")
    public ApiResponse<PageResult<EventView>> events(
            @PathVariable long ticketId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(name = "page_size", defaultValue = "20") int pageSize,
            @RequestParam(name = "include_internal", defaultValue = "false") boolean includeInternal) {
        return ApiResponse.ok(ticketService.events(CurrentUserHolder.require(), ticketId, page, pageSize, includeInternal));
    }

    @PostMapping("/{ticketId}/claim")
    public ApiResponse<TicketView> claim(@PathVariable long ticketId) {
        return ApiResponse.ok(ticketService.claim(CurrentUserHolder.require(), ticketId));
    }

    /** 放回未认领：处理不了时把单交回池子，任何已认领阶段都可以。 */
    @PostMapping("/{ticketId}/release")
    public ApiResponse<TicketView> release(@PathVariable long ticketId,
                                           @RequestBody(required = false) ReleaseRequest request) {
        return ApiResponse.ok(ticketService.release(CurrentUserHolder.require(), ticketId, request));
    }

    /** 提交人撤销：仅限本人、未认领、且仍待处理的记录。 */
    @PostMapping("/{ticketId}/cancel")
    public ApiResponse<TicketView> cancel(@PathVariable long ticketId) {
        return ApiResponse.ok(ticketService.cancel(CurrentUserHolder.require(), ticketId));
    }

    @PatchMapping("/{ticketId}/status")
    public ApiResponse<TicketView> changeStatus(@PathVariable long ticketId,
                                                @RequestBody(required = false) StatusChangeRequest request) {
        return ApiResponse.ok(ticketService.changeStatus(CurrentUserHolder.require(), ticketId, request));
    }

    @PatchMapping("/{ticketId}/category")
    public ApiResponse<TicketView> correctCategory(@PathVariable long ticketId,
                                                  @RequestBody(required = false) CategoryChangeRequest request) {
        return ApiResponse.ok(ticketService.correctCategory(CurrentUserHolder.require(), ticketId, request));
    }

    @PostMapping("/{ticketId}/notes")
    public ApiResponse<TicketView> addNote(@PathVariable long ticketId,
                                           @RequestBody(required = false) NoteRequest request) {
        return ApiResponse.ok(ticketService.addNote(CurrentUserHolder.require(), ticketId, request));
    }
}
