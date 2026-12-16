package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.service.impl.ClassificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/tickets/{id}/classification")
@RequiredArgsConstructor
public class ClassificationController {
    private final ClassificationService service;

    @PostMapping("/retry")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retry(@PathVariable UUID id) {
        service.retry(id);
    }
}
