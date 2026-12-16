package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.dto.AssignmentNotificationDtos.ReadResult;
import com.voipbird.omnicrm.dto.AssignmentNotificationDtos.Summary;
import com.voipbird.omnicrm.service.AssignmentNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications/assignments")
@RequiredArgsConstructor
public class AssignmentNotificationController {
    private final AssignmentNotificationService service;

    @GetMapping
    public ResponseEntity<Summary> list() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list());
    }

    @PostMapping("/{id}/read")
    public ReadResult read(@PathVariable UUID id) {
        return service.markRead(id);
    }

    @PostMapping("/read-all")
    public ReadResult readAll() {
        return service.markAllRead();
    }
}
