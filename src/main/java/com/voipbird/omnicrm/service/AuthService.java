package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.AuthDtos.*;

public interface AuthService {
    Tokens login(Login request);

    Tokens refresh(Refresh request);

    void logout();

    void changePassword(ChangePassword request);

    Me me();
}
