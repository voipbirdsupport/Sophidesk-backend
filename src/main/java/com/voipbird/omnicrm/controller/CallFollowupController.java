package com.voipbird.omnicrm.controller;
import com.voipbird.omnicrm.dto.CallFollowupDtos.*;
import com.voipbird.omnicrm.service.CallFollowupService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController @RequestMapping("/api/v1/call-followups") @RequiredArgsConstructor
public class CallFollowupController {
    private final CallFollowupService service;
    @GetMapping public List<Followup> pending(){return service.pending();}
    @PostMapping("/{eventId}/acknowledge") public Acknowledgment acknowledge(@PathVariable UUID eventId){return service.acknowledge(eventId);}
}
