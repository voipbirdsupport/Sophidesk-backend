package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.AssignmentNotificationDtos.ReadResult;
import com.voipbird.omnicrm.dto.AssignmentNotificationDtos.Summary;
import com.voipbird.omnicrm.repository.AssignmentNotificationRepository;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.service.AssignmentNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TICKETS:READ')")
public class AssignmentNotificationServiceImpl implements AssignmentNotificationService {
    private final AssignmentNotificationRepository repository;

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Summary list() {
        return repository.list(CurrentUser.require().id());
    }

    @Override
    @Transactional
    public ReadResult markRead(UUID id) {
        return new ReadResult(repository.markRead(CurrentUser.require().id(), id));
    }

    @Override
    @Transactional
    public ReadResult markAllRead() {
        return new ReadResult(repository.markAllRead(CurrentUser.require().id()));
    }
}
