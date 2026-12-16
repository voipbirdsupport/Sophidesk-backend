package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.IdentityDtos.PasswordReset;
import com.voipbird.omnicrm.dto.IdentityDtos.UserCreate;
import com.voipbird.omnicrm.dto.IdentityDtos.UserUpdate;
import com.voipbird.omnicrm.dto.IdentityDtos.UserView;
import com.voipbird.omnicrm.dto.PageResponse;

import java.util.UUID;

public interface UserService {
    UserView create(UserCreate r);

    UserView get(UUID id);

    PageResponse<UserView> list(int page, int size);

    UserView update(UUID id, UserUpdate r);

    void delete(UUID id);

    void resetPassword(UUID id, PasswordReset r);

    void setDepartment(UUID userId, UUID departmentId, boolean add);

    PageResponse<UserView> departmentMembers(UUID id, int page, int size);
}
