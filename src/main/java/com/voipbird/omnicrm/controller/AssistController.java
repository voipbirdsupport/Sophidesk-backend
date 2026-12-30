package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.enums.TicketStatus;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.service.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import java.util.*;
import java.net.http.HttpClient;
import java.time.Duration;

@RestController
public class AssistController {
    private final TicketService tickets;
    private final AuditService audit;
    private final String origin,key;
    private final RestClient client;

    public AssistController(TicketService tickets,AuditService audit,
            @Value("${ASSIST_ORIGIN:}") String origin,@Value("${ASSIST_SERVICE_KEY:}") String key){
        this.tickets=tickets;
        this.audit=audit;
        this.origin=origin;
        this.key=key;
        var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build());
        factory.setReadTimeout(Duration.ofSeconds(8));
        client=RestClient.builder().requestFactory(factory).build();
    }
    record Room(String room,String host,String guest){}
    @PostMapping("/api/v1/tickets/{id}/assist")
    @PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('ASSIST:CREATE') and hasAuthority('TICKETS:READ') and hasAuthority('INBOX:CREATE') and hasAuthority('INBOX:READ'))")
    public ResponseEntity<Map<String,String>> start(@PathVariable UUID id){
        var ticket=tickets.get(id);
        if(!Set.of(TicketStatus.OPEN,TicketStatus.IN_PROGRESS).contains(ticket.status()))
            throw ApiException.conflict("Open an active ticket to start Assist.");
        if(!origin.matches("https://[a-zA-Z0-9.-]+(:[0-9]+)?")||!key.matches("[A-Za-z0-9_-]{43,128}"))
            throw ApiException.bad("The separate Assist server is not configured yet.");
        var actor=CurrentUser.require();
        Room room;
        try{
            room=client.post().uri(origin+"/sessions").headers(h->h.setBearerAuth(key))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("agentId",actor.id(),"name",actor.displayName(),"ticket",id))
                .retrieve().body(Room.class);
        }catch(RestClientException e){throw ApiException.bad("Assist is unavailable. Check the server address and shared key.");}
        if(room==null||!valid(room.room())||!valid(room.host())||!valid(room.guest()))throw ApiException.bad("Invalid Assist invitation.");
        tickets.get(id);
        audit.record("ASSIST_INVITE","TICKET",id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of(
            "viewer",origin+"/#host/"+room.room()+"/"+room.host(),
            "invite",origin+"/#guest/"+room.room()+"/"+room.guest()));
    }
    private static boolean valid(String value){return value!=null&&value.matches("[A-Za-z0-9_-]{43}");}
}
