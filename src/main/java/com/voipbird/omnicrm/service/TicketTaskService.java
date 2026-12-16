package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.dto.TicketDtos.TaskCreate;
import com.voipbird.omnicrm.dto.TicketDtos.TaskUpdate;
import com.voipbird.omnicrm.dto.TicketDtos.TaskView;

import java.util.UUID;

public interface TicketTaskService {
    TaskView create(UUID ticketId, TaskCreate r);

    TaskView get(UUID ticketId, UUID taskId);

    PageResponse<TaskView> list(UUID ticketId, String statusGroup, int page, int size);

    TaskView update(UUID ticketId, UUID taskId, TaskUpdate r);

    void cancel(UUID ticketId, UUID taskId);
}
