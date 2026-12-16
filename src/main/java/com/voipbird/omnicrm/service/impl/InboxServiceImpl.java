package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.InboxDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.enums.Channel;
import com.voipbird.omnicrm.enums.OutboundStatus;
import com.voipbird.omnicrm.enums.TicketStatus;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.common.ProviderConfigService;
import com.voipbird.omnicrm.integration.common.ReplyPolicy;
import com.voipbird.omnicrm.model.OutboundMessage;
import com.voipbird.omnicrm.model.Ticket;
import com.voipbird.omnicrm.repository.InboxRepository;
import com.voipbird.omnicrm.repository.OutboundMessageRepository;
import com.voipbird.omnicrm.repository.TicketRepository;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.security.TicketAccess;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.service.InboxService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InboxServiceImpl implements InboxService {
    private static final String READ = "hasRole('SUPER_ADMIN') or (hasAuthority('INBOX:READ') and hasAuthority('TICKETS:READ'))";
    private static final String SEND = "hasRole('SUPER_ADMIN') or (hasAuthority('INBOX:CREATE') and hasAuthority('INBOX:READ') and hasAuthority('TICKETS:READ'))";
    private final InboxRepository inbox;
    private final OutboundMessageRepository messages;
    private final TicketRepository tickets;
    private final TicketAccess access;
    private final ProviderConfigService configs;
    private final AuditService audit;

    private static boolean active(Ticket t) {
        return t.getDepartment().isActive() && (t.getStatus() == TicketStatus.OPEN || t.getStatus() == TicketStatus.IN_PROGRESS);
    }

    @Transactional(readOnly = true)
    @PreAuthorize(READ)
    public PageResponse<Conversation> list(Channel channel, TicketStatus status, String search, int page, int size) {
        var p = CurrentUser.require();
        return inbox.list(CurrentUser.isSuperAdmin(p), p.id(), p.departmentIds(), channel, status, search, page, size);
    }

    @Transactional(readOnly = true)
    @PreAuthorize(READ)
    public PageResponse<Conversation> contact(String raw, int page, int size) {
        String phone = com.voipbird.omnicrm.util.PhoneNormalizer.normalize(raw);
        if (phone == null) throw ApiException.bad("Phone is required");
        var p = CurrentUser.require();
        return inbox.list(CurrentUser.isSuperAdmin(p), p.id(), p.departmentIds(), null, null, phone, page, size, true);
    }

    @Transactional(readOnly = true)
    @PreAuthorize(READ)
    public List<ReplyTarget> targets(UUID ticketId) {
        var t = require(ticketId);
        if (!active(t)) return List.of();
        Instant now = Instant.now();
        return inbox.routes(ticketId).stream().map(r -> new ReplyTarget(r.eventId(), r.integrationId(), r.provider(), r.channel(), r.sender(), r.recipient(), r.receivedAt(), ReplyPolicy.windowOpen(r.provider(), r.receivedAt(), now))).toList();
    }

    @Transactional
    @PreAuthorize(SEND)
    public OutboundView reply(UUID ticketId, Reply r) {
        UUID actor = CurrentUser.require().id();
        var t = tickets.lockById(ticketId).orElseThrow(() -> ApiException.notFound("Ticket"));
        access.ticket(t);
        // User lock makes the short-window send quota concurrency-safe for this requester.
        messages.lockRequester(actor);
        var existing = messages.find(r.requestId());
        if (existing.isPresent()) return replay(existing.get(), ticketId, actor, r);
        if (!active(t)) throw ApiException.conflict("Ticket is not active");
        var route = inbox.route(ticketId, r.inboundEventId()).orElseThrow(() -> ApiException.notFound("Native reply target"));
        var config = configs.require(route.integrationId(), route.provider());
        ReplyPolicy.validate(route, config, r.body(), Instant.now());
        if (messages.recentCount(actor) >= 60)
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "SEND_RATE_LIMIT", "Too many reply requests; try again later");
        Instant now = Instant.now();
        var m = new OutboundMessage(r.requestId(), ticketId, r.inboundEventId(), route.integrationId(), actor, route.channel(), route.provider(), route.sender(), route.recipient(), route.subject(), route.originalMessageId(), r.body(), OutboundStatus.QUEUED, null, null, null, null, now, now);
        if (messages.enqueue(m) == 0) return replay(messages.find(m.id()).orElseThrow(), ticketId, actor, r);
        audit.record("QUEUE_REPLY", "OUTBOUND_MESSAGE", m.id());
        return messages.view(m.id());
    }

    @Transactional(readOnly = true)
    @PreAuthorize(READ)
    public PageResponse<OutboundView> outbound(UUID ticketId, int page, int size) {
        require(ticketId);
        return messages.list(ticketId, page, size);
    }

    @Transactional(readOnly = true)
    @PreAuthorize(READ)
    public OutboundView outbound(UUID ticketId, UUID messageId) {
        require(ticketId);
        var m = messages.find(messageId).filter(x -> x.ticketId().equals(ticketId)).orElseThrow(() -> ApiException.notFound("Outbound message"));
        return messages.view(m.id());
    }

    @Transactional(readOnly = true)
    @PreAuthorize(READ)
    public PageResponse<PendingEmail> pendingEmail(int page, int size) {
        var p = CurrentUser.require();
        return inbox.pendingEmail(CurrentUser.isSuperAdmin(p), p.departmentIds(), page, size);
    }

    private OutboundView replay(OutboundMessage m, UUID ticket, UUID actor, Reply r) {
        if (!m.ticketId().equals(ticket) || !m.requestedBy().equals(actor) || !m.inboundEventId().equals(r.inboundEventId()) || !m.body().equals(r.body()))
            throw ApiException.conflict("Request ID already used");
        return messages.view(m.id());
    }

    private Ticket require(UUID id) {
        var t = tickets.findById(id).orElseThrow(() -> ApiException.notFound("Ticket"));
        access.ticket(t);
        return t;
    }
}
