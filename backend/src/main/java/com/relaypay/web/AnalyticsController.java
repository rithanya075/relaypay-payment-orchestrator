package com.relaypay.web;

import com.relaypay.domain.AuditLog;
import com.relaypay.repository.AuditLogRepository;
import com.relaypay.service.AnalyticsService;
import com.relaypay.web.dto.AnalyticsDtos.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/analytics")
public class AnalyticsController {
    private final AnalyticsService analyticsService;
    private final AuditLogRepository auditRepo;

    public AnalyticsController(AnalyticsService analyticsService, AuditLogRepository auditRepo) {
        this.analyticsService = analyticsService;
        this.auditRepo = auditRepo;
    }

    @GetMapping("/overview")
    public OverviewMetrics getOverview(@RequestParam(defaultValue = "24") int hours) {
        return analyticsService.getOverview(hours);
    }

    @GetMapping("/trends")
    public List<TrendPoint> getTrends(@RequestParam(defaultValue = "24") int hours) {
        return analyticsService.getTrends(hours);
    }

    @GetMapping("/errors")
    public List<ErrorBreakdown> getErrors() {
        return analyticsService.getErrorBreakdown();
    }

    @GetMapping("/audit-logs")
    public List<AuditLog> getAuditLogs(@RequestParam(defaultValue = "40") int limit) {
        return auditRepo.findAllByOrderByCreatedAtDesc(PageRequest.of(0, Math.min(200, Math.max(1, limit))));
    }
}
