package com.echodesk.controller;

import com.echodesk.auth.Authz;
import com.echodesk.auth.CurrentUserHolder;
import com.echodesk.common.ApiResponse;
import com.echodesk.dto.response.StatsOverview;
import com.echodesk.service.StatsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/stats")
public class StatsController {

    private final StatsService statsService;

    public StatsController(StatsService statsService) {
        this.statsService = statsService;
    }

    /**
     * 获取统计概览。（仅对代理角色可见）
     * @param range 时间范围，7d表示7天，默认7天
     * @return 统计概览
     */
   
    @GetMapping("/overview")
    public ApiResponse<StatsOverview> overview(
            @RequestParam(defaultValue = "7d") String range) {
        Authz.requireAgent(CurrentUserHolder.require());
        return ApiResponse.ok(statsService.overview(range));
    }
}
