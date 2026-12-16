package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.TicketDtos.IngestResult;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.IncomingCommunication;
import com.voipbird.omnicrm.repository.CommunicationIngestRepository;
import com.voipbird.omnicrm.repository.DepartmentRepository;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.service.CommunicationIngestService;
import com.voipbird.omnicrm.util.Hashing;
import com.voipbird.omnicrm.util.PhoneNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Service
@RequiredArgsConstructor
public class CommunicationIngestServiceImpl implements CommunicationIngestService {
    private final CommunicationIngestRepository repository;
    private final DepartmentRepository departments;
    private final AuditService audit;
    private final ClassificationService classification;

    @Transactional
    public IngestResult ingest(IncomingCommunication event) {
        return ingestInternal(event, null);
    }

    @Transactional
    public IngestResult ingestResolved(IncomingCommunication event, com.voipbird.omnicrm.integration.alisons.AliSonsClient.ClassificationResult resolved) {
        return ingestInternal(event, Objects.requireNonNull(resolved));
    }

    private IngestResult ingestInternal(IncomingCommunication event, com.voipbird.omnicrm.integration.alisons.AliSonsClient.ClassificationResult resolved) {
        var d = departments.findById(event.departmentId()).orElseThrow(() -> ApiException.notFound("Department"));
        if (!d.isActive()) throw ApiException.conflict("Department is disabled");
        String phone = PhoneNormalizer.normalize(event.phone());
        // Length-delimited canonical fields avoid concatenation ambiguity. Provider retry time is not used.
        StringBuilder s = new StringBuilder();
        for (Object value : new Object[]{event.departmentId(), event.channel(), event.subject(), phone, event.email(), event.contactHandle(), event.eventType(), event.fromAddress(), event.toAddress(), event.messageBody(), event.agentExtension(), event.durationSeconds(), event.recordingRef(), event.occurredAt()}) {
            if (value == null) s.append("-1:");
            else {
                String v = value.toString();
                s.append(v.length()).append(':').append(v);
            }
        }
        var result = repository.insert(event, phone, Hashing.sha256(s.toString()), resolved != null);
        if (resolved != null && result.taskCreated()) classification.completeResolvedEmail(result.ticketId(), resolved);
        if (result.created()) audit.record("INGEST", "TICKET", result.ticketId());
        if (result.taskCreated()) audit.record("CREATE_FROM_COMMUNICATION", "TASK", result.taskId());
        return result;
    }
}
