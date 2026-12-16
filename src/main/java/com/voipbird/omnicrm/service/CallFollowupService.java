package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.CallFollowupDtos.Acknowledgment;
import com.voipbird.omnicrm.dto.CallFollowupDtos.Followup;

import java.util.List;
import java.util.UUID;

public interface CallFollowupService {
    List<Followup> pending();

    Acknowledgment acknowledge(UUID eventId);
}
