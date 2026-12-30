package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.dto.TaskReminderDtos.*;
import com.voipbird.omnicrm.service.TaskReminderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.exception.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController @RequestMapping("/api/v1") @RequiredArgsConstructor
public class TaskReminderController {
    private final TaskReminderService service;
    private final JdbcTemplate db;

    public record PersonalReminder(@NotBlank @Size(max=250) String title,@NotNull Instant remindAt) {}

    @PostMapping("/task-reminders")
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TASKS:CREATE')")
    public PersonalReminder create(@Valid @RequestBody PersonalReminder request) {
        db.update("INSERT INTO personal_reminders(user_id,title,remind_at) VALUES (?,?,?)",
            CurrentUser.require().id(),request.title().strip(),OffsetDateTime.ofInstant(request.remindAt(),ZoneOffset.UTC));
        return request;
    }

    @PatchMapping("/task-reminders/{id}/acknowledge")
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('TASKS:UPDATE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acknowledgePersonal(@PathVariable UUID id) {
        if (db.update("""
            UPDATE personal_reminders SET acknowledged_at=now()
            WHERE id=? AND user_id=? AND remind_at<=now()
            """,id,CurrentUser.require().id())!=1) throw ApiException.notFound("Due reminder");
    }

    @GetMapping("/task-reminders")
    public PageResponse<Reminder> list(@RequestParam(defaultValue="true") boolean dueOnly,
        @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="25") @Min(1) @Max(100) int size) {
        return service.list(dueOnly,page,size);
    }
    @PatchMapping("/tickets/{ticketId}/tasks/{taskId}/reminder/acknowledge")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acknowledge(@PathVariable UUID ticketId,@PathVariable UUID taskId,@Valid @RequestBody Acknowledge request) {
        service.acknowledge(ticketId,taskId,request);
    }
}
