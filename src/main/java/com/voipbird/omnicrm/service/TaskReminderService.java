package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.dto.TaskReminderDtos.Acknowledge;
import com.voipbird.omnicrm.dto.TaskReminderDtos.Reminder;

import java.util.UUID;

public interface TaskReminderService {
    PageResponse<Reminder> list(boolean dueOnly, int page, int size);

    void acknowledge(UUID ticketId, UUID taskId, Acknowledge request);
}
