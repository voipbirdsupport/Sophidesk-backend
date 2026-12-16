package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.PerformanceDtos.Report;
import com.voipbird.omnicrm.service.PerformanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
public class PerformanceController {
    private final PerformanceService service;

    @GetMapping("/agent-performance")
    public Report performance(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID departmentId, @RequestParam(required = false) UUID agentId) {
        return service.report(from, to, departmentId, agentId);
    }
}
