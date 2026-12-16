package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.InboxDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.enums.Channel;
import com.voipbird.omnicrm.enums.TicketStatus;

import java.util.List;
import java.util.UUID;

public interface InboxService {
    PageResponse<Conversation> list(Channel channel, TicketStatus status, String search, int page, int size);

    PageResponse<Conversation> contact(String phone, int page, int size);

    List<ReplyTarget> targets(UUID ticketId);

    OutboundView reply(UUID ticketId, Reply request);

    PageResponse<OutboundView> outbound(UUID ticketId, int page, int size);

    OutboundView outbound(UUID ticketId, UUID messageId);

    PageResponse<PendingEmail> pendingEmail(int page, int size);
}
