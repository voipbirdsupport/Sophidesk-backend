package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.PerformanceDtos.Report;

import java.time.LocalDate;
import java.util.UUID;

public interface PerformanceService {
    Report report(LocalDate from, LocalDate to, UUID departmentId, UUID agentId);
}
