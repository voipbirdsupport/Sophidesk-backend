package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.IdentityDtos.RoleCreate;
import com.voipbird.omnicrm.dto.IdentityDtos.RoleUpdate;
import com.voipbird.omnicrm.dto.IdentityDtos.RoleView;
import com.voipbird.omnicrm.dto.PageResponse;

import java.util.UUID;

public interface RoleService {
    RoleView create(RoleCreate r);

    RoleView get(UUID id);

    PageResponse<RoleView> list(int page, int size);

    RoleView update(UUID id, RoleUpdate r);

    void delete(UUID id);
}
