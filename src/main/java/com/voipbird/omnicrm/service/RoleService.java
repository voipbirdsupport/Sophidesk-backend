package com.voipbird.omnicrm.service;
import com.voipbird.omnicrm.dto.IdentityDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import java.util.UUID;
public interface RoleService {RoleView create(RoleCreate r);RoleView get(UUID id);PageResponse<RoleView> list(int page,int size);RoleView update(UUID id,RoleUpdate r);void delete(UUID id);}
