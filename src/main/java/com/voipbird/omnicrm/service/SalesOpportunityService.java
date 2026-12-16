package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.dto.TicketDtos.OpportunityUpdate;
import com.voipbird.omnicrm.dto.TicketDtos.OpportunityView;

import java.util.UUID;

public interface SalesOpportunityService {
    OpportunityView get(UUID id);

    PageResponse<OpportunityView> list(int page, int size);

    OpportunityView update(UUID id, OpportunityUpdate r);
}
