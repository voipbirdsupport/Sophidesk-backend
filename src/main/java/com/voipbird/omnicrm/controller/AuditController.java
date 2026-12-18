package com.voipbird.omnicrm.controller;
import com.voipbird.omnicrm.dto.*;
import com.voipbird.omnicrm.service.AuditQueryService;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1/audit") @RequiredArgsConstructor
public class AuditController {
    private final AuditQueryService service;
    @GetMapping public PageResponse<AuditView> list(@RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="25") @Min(1) @Max(100) int size){return service.list(page,size);}
}
