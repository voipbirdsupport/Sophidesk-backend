package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.IntegrationDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;

import java.util.UUID;

public interface IntegrationSettingsService {
    Created create(Create r);

    View get(UUID id);

    PageResponse<View> list(int page, int size);

    View update(UUID id, Update r);

    Rotated rotate(UUID id, Rotate r);

    void delete(UUID id);
}
