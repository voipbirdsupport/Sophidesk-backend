package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.service.AuditService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController @RequestMapping("/api/v1")
@PreAuthorize("hasRole('SUPER_ADMIN')") @RequiredArgsConstructor
public class SupportController {
    private final JdbcTemplate db;
    private final AuditService audit;
    public record Skills(@NotNull @Size(max=30) List<@NotBlank @Size(max=50) String> skills){}

    @GetMapping("/users/{id}/skills") public Skills read(@PathVariable UUID id){
        return new Skills(db.queryForList("SELECT skill FROM support_skills WHERE user_id=? ORDER BY skill",String.class,id));
    }
    @PutMapping("/users/{id}/skills") @Transactional
    public void save(@PathVariable UUID id,@Valid @RequestBody Skills body){
        if(db.queryForList("SELECT id FROM app_users WHERE id=? AND deleted_at IS NULL FOR UPDATE",UUID.class,id).isEmpty())
            throw ApiException.notFound("User");
        db.update("DELETE FROM support_skills WHERE user_id=?",id);
        for(String skill:body.skills()){
            String value=skill.strip().toLowerCase(Locale.ROOT);
            if(!value.matches("[\\p{L}\\p{N} .+#/-]{1,50}"))throw ApiException.bad("Enter simple skill names");
            db.update("INSERT INTO support_skills(user_id,skill) VALUES (?,?) ON CONFLICT DO NOTHING",id,value);
        }
        audit.record("UPDATE_SKILLS","USER",id);
    }
    @DeleteMapping("/tickets/{ticket}/events/{event}") @Transactional
    public void remove(@PathVariable UUID ticket,@PathVariable UUID event){
        if(db.update("""
            UPDATE communication_events e SET deleted_at=now(),deleted_by=?,version=version+1
            WHERE e.id=? AND e.ticket_id=? AND e.deleted_at IS NULL AND e.event_type<>'RESOLUTION_NOTE'
              AND EXISTS(SELECT 1 FROM tickets t WHERE t.id=e.ticket_id AND t.deleted_at IS NULL)
              AND NOT EXISTS(SELECT 1 FROM outbound_messages o WHERE o.inbound_event_id=e.id AND o.status IN ('QUEUED','SENDING'))
            """,CurrentUser.require().id(),event,ticket)!=1)throw ApiException.conflict("Event unavailable or a reply is pending");
        audit.record("DELETE_ACTIVITY","COMMUNICATION",event);
    }
}
