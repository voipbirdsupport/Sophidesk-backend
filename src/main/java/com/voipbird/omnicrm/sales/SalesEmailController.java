package com.voipbird.omnicrm.sales;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.common.ProviderConfigService;
import com.voipbird.omnicrm.security.CurrentUser;
import com.voipbird.omnicrm.service.AuditService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.*;
import static com.voipbird.omnicrm.enums.IntegrationProvider.EMAIL_SMTP_IMAP;

@RestController
@RequestMapping("/api/v1/sales")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN') or (hasAuthority('SALES_DOCUMENTS:READ') and hasAuthority('SALES_DOCUMENTS:UPDATE') and hasAuthority('INBOX:READ') and hasAuthority('INBOX:CREATE') and hasAuthority('TICKETS:READ'))")
public class SalesEmailController {
    private final JdbcTemplate db;
    private final SalesController sales;
    private final ProviderConfigService providers;
    private final SalesMailer mail;
    private final TransactionTemplate tx;
    private final AuditService audit;

    public record Mailbox(UUID id,String name,String address){}
    public record Request(@NotNull UUID mailbox,@NotBlank String from,@NotNull @PositiveOrZero Long version,
        @NotBlank @Email @Size(max=254) String to,
        @NotBlank @Size(max=250) @Pattern(regexp="[^\\r\\n]+") String subject,
        @NotBlank @Size(max=16000) String body){}

    private boolean allowed(UUID department){
        var user=CurrentUser.require();
        return user.isEnabled()&&(CurrentUser.isSuperAdmin(user)||user.departmentIds().contains(department));
    }

    @GetMapping("/mailboxes")
    public List<Mailbox> mailboxes(){
        return db.query("""
            SELECT i.id,i.name,i.department_id,s.setting_value FROM integration_configs i
            JOIN departments d ON d.id=i.department_id AND d.active
            JOIN integration_public_settings s ON s.integration_id=i.id AND s.key_name='mailbox'
            WHERE i.active AND i.provider='EMAIL_SMTP_IMAP' ORDER BY i.name
            """,(r,n)->allowed(r.getObject(3,UUID.class))?
                new Mailbox(r.getObject(1,UUID.class),r.getString(2),r.getString(4)):null)
            .stream().filter(Objects::nonNull).toList();
    }

    @PostMapping("/{kind:estimates|invoices}/{id}/email")
    public Map<String,String> send(@PathVariable String kind,@PathVariable UUID id,@Valid @RequestBody Request request) throws IOException {
        var config=providers.require(request.mailbox(),EMAIL_SMTP_IMAP);
        if(!allowed(config.departmentId()))throw ApiException.forbidden();
        if(!config.setting("mailbox").equals(request.from()))throw ApiException.conflict("Sender changed. Reopen the email.");
        boolean invoice=kind.equals("invoices");
        var saved=(JsonNode)(invoice?sales.invoice(id):sales.estimate(id));
        if(saved.path("version").asLong()!=request.version())throw stale();
        String number=String.format(Locale.ROOT,invoice?"INV-%06d":"EST-%06d",saved.path("number").asLong());
        var prepared=mail.prepare(config,request,number,new SalesPdf().render(saved,number,invoice));
        // Serialize sends and edits of this revision. Consume the version even for an ambiguous response.
        var result=tx.execute(status->{
            String reserve=invoice?
                "UPDATE sales_invoices SET version=version+1,updated_at=now() WHERE id=? AND version=?":
                "UPDATE sales_estimates SET version=version+1,updated_at=now() WHERE id=? AND version=?";
            if(db.update(reserve,id,request.version())!=1)
                throw stale();
            var outcome=prepared.send();
            if(outcome==SalesMailer.Result.ACCEPTED){
                if(invoice)db.update("UPDATE sales_invoices SET sent=true WHERE id=?",id);
                else db.update("UPDATE sales_estimates SET status='SENT' WHERE id=? AND status='DRAFT'",id);
            }
            audit.record("EMAIL_"+outcome,invoice?"INVOICE":"ESTIMATE",id);
            return outcome;
        });
        if(result!=SalesMailer.Result.ACCEPTED)throw ApiException.conflict("Send result unknown. Check the mailbox before sending again.");
        return Map.of("status","ACCEPTED");
    }
    private ApiException stale(){return ApiException.conflict("Document changed or already submitted. Refresh before sending.");}
}
