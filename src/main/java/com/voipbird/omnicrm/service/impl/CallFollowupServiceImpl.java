package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.CallFollowupDtos.Acknowledgment;
import com.voipbird.omnicrm.dto.CallFollowupDtos.Followup;
import com.voipbird.omnicrm.repository.CallFollowupRepository;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.service.CallFollowupService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CallFollowupServiceImpl implements CallFollowupService {
    private final CallFollowupRepository repository;

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:READ')")
    public List<Followup> pending() {
        return repository.pending(CurrentUser.require().id());
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:READ')")
    public Acknowledgment acknowledge(UUID id) {
        return new Acknowledgment(repository.acknowledge(CurrentUser.require().id(), id));
    }
}
