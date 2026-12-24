package com.voipbird.omnicrm.controller;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.repository.TicketAssignmentRepository;
import com.voipbird.omnicrm.service.AuditService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController @RequestMapping("/api/v1/support-groups")
@PreAuthorize("hasRole('SUPER_ADMIN')") @RequiredArgsConstructor
public class SupportGroupController {
    private final JdbcTemplate db;
    private final TicketAssignmentRepository assignments;
    private final AuditService audit;
    public record Agent(@NotNull UUID userId,@NotNull @Pattern(regexp="[+][1-9][0-9]{6,14}") String phone){}
    public record Group(@NotBlank @Size(max=100) String name,
        @NotNull @Pattern(regexp="[A-Za-z0-9_.@:-]{1,150}") String groupId,
        @NotEmpty @Size(max=100) List<@NotNull @Valid Agent> agents){}

    @GetMapping("/{account}") public List<Group> list(@PathVariable UUID account){
        return db.query("SELECT * FROM wa_support_groups WHERE integration_id=? ORDER BY name",(r,n)->
            new Group(r.getString("name"),r.getString("group_id"),db.query(
                "SELECT * FROM wa_group_agents WHERE group_key=? ORDER BY phone",
                (a,i)->new Agent(a.getObject("user_id",UUID.class),a.getString("phone")),r.getObject("id"))),account);
    }

    @PutMapping("/{account}") @Transactional
    public void save(@PathVariable UUID account,@Valid @RequestBody Group group){
        var id=db.query("""
            INSERT INTO wa_support_groups(integration_id,group_id,name,department_id,phone_id)
            SELECT c.id,?,?,c.department_id,s.setting_value FROM integration_configs c
            JOIN integration_public_settings s ON s.integration_id=c.id AND s.key_name='phoneNumberId'
            WHERE c.id=? AND c.provider='WHATSAPP_CLOUD' AND c.active
            ON CONFLICT(integration_id,group_id) DO UPDATE SET name=excluded.name
            WHERE wa_support_groups.department_id=excluded.department_id AND wa_support_groups.phone_id=excluded.phone_id
            RETURNING id,department_id
            """,(r,n)->List.of(r.getObject(1,UUID.class),r.getObject(2,UUID.class)),
            group.groupId(),group.name().strip(),account).stream().findFirst()
            .orElseThrow(()->ApiException.bad("Check the active WhatsApp number and department"));
        db.update("DELETE FROM wa_group_agents WHERE group_key=?",id.getFirst());
        for(var a:group.agents()){
            if(assignments.eligibleEmailActor(a.userId(),id.getLast())==null)
                throw ApiException.bad("Agents need active department membership and access to Tickets and Inbox");
            db.update("INSERT INTO wa_group_agents(group_key,phone,user_id) VALUES (?,?,?)",id.getFirst(),a.phone(),a.userId());
        }
        audit.record("SAVE_GROUP","WHATSAPP_GROUP",id.getFirst());
    }
    @DeleteMapping("/{account}/{group}") @Transactional
    public void disconnect(@PathVariable UUID account,@PathVariable String group){
        db.query("DELETE FROM wa_support_groups WHERE integration_id=? AND group_id=? RETURNING id",
            (r,n)->r.getObject(1,UUID.class),account,group).forEach(id->audit.record("DISCONNECT_GROUP","WHATSAPP_GROUP",id));
    }
}
