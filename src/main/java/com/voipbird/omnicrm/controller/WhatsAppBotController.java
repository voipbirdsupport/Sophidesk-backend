package com.voipbird.omnicrm.controller;
import com.voipbird.omnicrm.dto.WhatsAppBotDtos.*;
import com.voipbird.omnicrm.service.impl.WhatsAppBotService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/whatsapp-bot")
public class WhatsAppBotController {
    private final WhatsAppBotService service;
    @GetMapping("/tickets/{id}/transcript") public java.util.List<com.voipbird.omnicrm.repository.WhatsAppBotRepository.Answer> transcript(@PathVariable UUID id){return service.transcript(id);}
    @GetMapping("/{id}") public View get(@PathVariable UUID id){return service.settings(id);}
    @PutMapping("/{id}") public View save(@PathVariable UUID id,@RequestBody Update update){return service.save(id,update);}
}
