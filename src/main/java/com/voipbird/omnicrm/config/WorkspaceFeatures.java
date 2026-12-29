package com.voipbird.omnicrm.config;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.context.annotation.Configuration;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.Map;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
public class WorkspaceFeatures {
    private final JdbcTemplate db;
    private final AuditService audit;

    public enum Feature { SALES, EMPLOYEES, ATTENDANCE }

    public boolean enabled(Feature feature) {
        return Boolean.TRUE.equals(db.queryForObject(
            "SELECT enabled FROM workspace_features WHERE code=?", Boolean.class, feature.name()));
    }

    public void require(Feature feature) {
        if (!enabled(feature)) throw ApiException.forbidden();
    }

    public Map<String, Boolean> all() {
        var features = new TreeMap<String, Boolean>();
        db.query("SELECT code,enabled FROM workspace_features",
            row -> { features.put(row.getString(1), row.getBoolean(2)); });
        return features;
    }

    @Transactional
    public void change(Feature feature, boolean enabled) {
        db.update("UPDATE workspace_features SET enabled=? WHERE code=?", enabled, feature.name());
        audit.record(enabled ? "ENABLE_" + feature : "DISABLE_" + feature, "WORKSPACE_FEATURE", null);
    }
}

@RestController
@RequestMapping("/api/v1/workspace-features")
@RequiredArgsConstructor
class WorkspaceFeaturesController {
    private final WorkspaceFeatures features;

    @GetMapping
    public Map<String, Boolean> all() { return features.all(); }

    @PutMapping("/{feature}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public void change(@PathVariable WorkspaceFeatures.Feature feature, @RequestParam boolean enabled) {
        features.change(feature, enabled);
    }
}

@Configuration
@RequiredArgsConstructor
class WorkspaceFeatureRoutes implements WebMvcConfigurer {
    private final WorkspaceFeatures features;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        gate(registry, WorkspaceFeatures.Feature.SALES, "/api/v1/sales", "/api/v1/sales/**",
            "/api/v1/sales-pipeline", "/api/v1/sales-pipeline/**", "/api/v1/inventory", "/api/v1/inventory/**");
        gate(registry, WorkspaceFeatures.Feature.EMPLOYEES, "/api/v1/employees", "/api/v1/employees/**",
            "/api/v1/employee-payroll", "/api/v1/employee-payroll/**");
        gate(registry, WorkspaceFeatures.Feature.ATTENDANCE, "/api/v1/attendance", "/api/v1/attendance/**");
    }

    private void gate(InterceptorRegistry registry, WorkspaceFeatures.Feature feature, String... paths) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (!"OPTIONS".equals(request.getMethod())) features.require(feature);
                return true;
            }
        }).addPathPatterns(paths);
    }
}
