package com.voipbird.omnicrm.service;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.dto.TicketDtos.*;
import com.voipbird.omnicrm.enums.Priority;
import com.voipbird.omnicrm.enums.TicketStatus;

import java.util.UUID;

public interface TicketService {
    IngestResult create(Create request);

    View get(UUID id);

    PageResponse<View> list(Priority priority, TicketStatus status, String statusGroup, UUID departmentId, UUID assignedUserId, boolean unassigned, boolean priorityFirst, int page, int size);

    void delete(UUID id, long version);

    View priority(UUID id, PriorityUpdate request);

    View assign(UUID id, AssignmentUpdate request);

    PageResponse<DepartmentOption> departmentOptions(int page, int size);

    PageResponse<AssignmentOption> assignmentOptions(UUID departmentId, int page, int size);

    View update(UUID id, Update request);

    View linkPhone(UUID id, LinkPhone request);

    PageResponse<EventView> events(UUID id, int page, int size);
}
