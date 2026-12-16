package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.repository.AuditRepository;
import com.voipbird.omnicrm.security.CustomUserDetails;
import com.voipbird.omnicrm.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditServiceImpl implements AuditService {
    private final AuditRepository repository;

    public void record(String action, String type, UUID id) {
        var a = SecurityContextHolder.getContext().getAuthentication();
        UUID actor = a != null && a.getPrincipal() instanceof CustomUserDetails u ? u.id() : null;
        recordAs(actor, action, type, id);
    }

    public void recordAs(UUID actor, String action, String type, UUID id) {
        repository.insert(actor, action, type, id);
    }
}
