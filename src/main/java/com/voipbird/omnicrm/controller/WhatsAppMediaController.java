package com.voipbird.omnicrm.controller;
import com.voipbird.omnicrm.service.impl.WhatsAppMediaService;
import com.voipbird.omnicrm.repository.WhatsAppMediaRepository.Info;
import com.voipbird.omnicrm.dto.InboxDtos.OutboundView;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;
@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/inbox/tickets/{ticketId}/whatsapp-media")
public class WhatsAppMediaController {
    private final WhatsAppMediaService service;
    @GetMapping public List<Info> list(@PathVariable UUID ticketId){return service.list(ticketId);}
    @GetMapping("/{id}") public ResponseEntity<byte[]> download(@PathVariable UUID ticketId,@PathVariable UUID id){
        var file=service.get(ticketId,id);
        // Never render active document types inline. Images are previewed by authenticated client blob.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff")
            .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(file.filename()).build().toString())
            .contentType(MediaType.parseMediaType(file.mime())).contentLength(file.content().length).body(file.content());
    }
    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<OutboundView> send(@PathVariable UUID ticketId,@RequestParam UUID requestId,@RequestParam UUID inboundEventId,
        @RequestParam(required=false) String caption,@RequestPart MultipartFile file){
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(service.send(ticketId,requestId,inboundEventId,caption,file));
    }
}
