package com.voipbird.omnicrm.integration.meta;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.meta.AssistantSettings.Provider;
import io.jsonwebtoken.Jwts;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.*;

@RestController @RequiredArgsConstructor
@RequestMapping("/api/v1/integrations/ai")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class AiConnections {
    private final AiKeys keys;
    private final KeyPair transport=Jwts.SIG.RS256.keyPair().build();
    public record Change(UUID revision,boolean enabled,@Size(max=6000) String envelope){
        @Override public String toString(){return "AI connection [redacted]";}
    }
    @GetMapping
    public List<AiKeys.View> list(){return Arrays.stream(Provider.values()).map(keys::view).toList();}

    @GetMapping("/transport")
    public ResponseEntity<Map<String,String>> transport(){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of(
            "publicKey",Base64.getEncoder().encodeToString(transport.getPublic().getEncoded())));
    }
    String open(Provider p,Change input){
        if(input.envelope()==null)return null;
        try{
            var message=Jwts.parser().decryptWith(transport.getPrivate())
                .key().clear().add(Jwts.KEY.RSA_OAEP_256).and()
                .enc().clear().add(Jwts.ENC.A256GCM).and()
                .zip().clear().and().build().parseEncryptedContent(input.envelope());
            String value=new String(message.getPayload(),StandardCharsets.UTF_8);
            String prefix=p.name()+"|"+Objects.toString(input.revision(),"")+"|"+input.enabled()+"|";
            if(value.startsWith(prefix))return value.substring(prefix.length());
        }catch(RuntimeException ignored){}
        throw ApiException.bad("Could not read the protected key. Reopen the form and try again.");
    }
    @PutMapping("/{provider}")
    public AiKeys.View save(@PathVariable Provider provider,@RequestBody @Valid Change input){
        return keys.change(provider,input.revision(),open(provider,input),input.enabled(),false);
    }
    @DeleteMapping("/{provider}")
    public void delete(@PathVariable Provider provider,@RequestParam(required=false) UUID revision){
        keys.change(provider,revision,null,false,true);
    }
}
