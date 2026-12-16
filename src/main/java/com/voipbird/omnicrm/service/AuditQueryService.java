package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.AuditView;
import com.voipbird.omnicrm.dto.PageResponse;

public interface AuditQueryService {
    PageResponse<AuditView> list(int page, int size);
}
