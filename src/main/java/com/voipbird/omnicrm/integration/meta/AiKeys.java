package com.voipbird.omnicrm.integration.meta;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.meta.AssistantSettings.Provider;
import com.voipbird.omnicrm.util.CredentialCipher;
import com.voipbird.omnicrm.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service @RequiredArgsConstructor
public class AiKeys {
    private final JdbcTemplate db;
    private final Environment env;
    private final CredentialCipher cipher;
    private final AuditService audit;

    record View(Provider provider,boolean configured,boolean enabled,boolean serverManaged,UUID revision){}
    private String legacy(Provider p){return env.getProperty("SOPHIDESK_"+p.name()+"_API_KEY","").strip();}
    View view(Provider p){
        var rows=db.query("SELECT ciphertext IS NOT NULL,enabled,revision FROM ai_connections WHERE provider=?",
            (r,i)->new View(p,r.getBoolean(1),r.getBoolean(2),false,r.getObject(3,UUID.class)),p.name());
        if(!rows.isEmpty())return rows.getFirst();
        boolean configured=!legacy(p).isBlank();
        return new View(p,configured,configured,configured,null);
    }
    private String context(Provider p){return "ai-provider:"+p.name();}
    String token(Provider p){
        var rows=db.query("SELECT ciphertext,enabled FROM ai_connections WHERE provider=?",
            (r,i)->r.getBoolean(2)?cipher.decrypt(r.getString(1),context(p)):"",p.name());
        // A cleared connection must never silently reactivate a previous environment key.
        String key=rows.isEmpty()?legacy(p):rows.getFirst();
        if(key.isBlank())throw ApiException.bad("Connect and enable "+p+" in Integrations first.");
        return key;
    }
    @Transactional
    public View change(Provider p,UUID revision,String key,boolean enabled,boolean remove){
        db.execute("SELECT pg_advisory_xact_lock(740212003)");
        var old=view(p);
        if(!Objects.equals(old.revision(),revision))throw ApiException.conflict("Connection changed. Refresh before saving.");
        if(!remove&&key==null&&(!old.configured()||old.serverManaged()))throw ApiException.bad("Enter a provider API key.");
        if(key!=null&&!key.matches("[!-~]{8,2048}"))throw ApiException.bad("Enter a valid API key without spaces.");
        UUID next=UUID.randomUUID();
        if(remove||key!=null){
            db.update("""
                INSERT INTO ai_connections(provider,ciphertext,enabled,revision) VALUES (?,?,?,?)
                ON CONFLICT(provider) DO UPDATE SET ciphertext=excluded.ciphertext,enabled=excluded.enabled,
                revision=excluded.revision,updated_at=now()
                """,p.name(),remove?null:cipher.encrypt(key,context(p)),!remove&&enabled,next);
        }else db.update("UPDATE ai_connections SET enabled=?,revision=?,updated_at=now() WHERE provider=?",enabled,next,p.name());
        if(remove||!enabled)db.update("UPDATE ai_prompts SET enabled=false,revision=gen_random_uuid() WHERE provider=? AND enabled",p.name());
        audit.record(remove?"CLEAR":"SAVE","AI_"+p.name(),next);
        return view(p);
    }
}
