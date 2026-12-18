package com.voipbird.omnicrm.service;
import com.voipbird.omnicrm.dto.AssignmentNotificationDtos.*;
import java.util.UUID;
public interface AssignmentNotificationService {
    Summary list();
    ReadResult markRead(UUID id);
    ReadResult markAllRead();
}
