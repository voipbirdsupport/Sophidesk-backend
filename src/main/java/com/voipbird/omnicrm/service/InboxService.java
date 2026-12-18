package com.voipbird.omnicrm.service;
import com.voipbird.omnicrm.dto.InboxDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.enums.*;
import java.util.*;
public interface InboxService {
    PageResponse<Conversation> list(Channel channel,TicketStatus status,String search,int page,int size);
    PageResponse<Conversation> contact(String phone,int page,int size);
    List<ReplyTarget> targets(UUID ticketId);
    OutboundView reply(UUID ticketId,Reply request);
    PageResponse<OutboundView> outbound(UUID ticketId,int page,int size);
    OutboundView outbound(UUID ticketId,UUID messageId);
    PageResponse<PendingEmail> pendingEmail(int page,int size);
}
