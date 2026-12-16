package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.CustomerDtos.Update;
import com.voipbird.omnicrm.model.CustomerProfile;

import java.util.UUID;

public interface CustomerProfileService {
    CustomerProfile update(UUID ticketId, Update request);

    com.voipbird.omnicrm.dto.PageResponse<com.voipbird.omnicrm.dto.CustomerDtos.RelatedTicket> history(UUID ticketId, int page, int size);
}
