package com.voipbird.omnicrm.integration.meta;

import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.integration.meta.AssistantSettings.Provider;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mock.env.MockEnvironment;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.util.CredentialCipher;
import com.voipbird.omnicrm.config.CryptoProperties;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class AiConnectionsTest {
    @Test void envelopeBindsProviderVersionAndAction()throws Exception{
        var controller=new AiConnections(null);
        var encoded=controller.transport().getBody().get("publicKey");
        var publicKey=KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(encoded)));
        String envelope=Jwts.builder().content("OPENAI||true|fake-test-value".getBytes())
            .encryptWith(publicKey,Jwts.KEY.RSA_OAEP_256,Jwts.ENC.A256GCM).compact();
        var input=new AiConnections.Change(null,true,envelope);
        assertEquals("fake-test-value",controller.open(Provider.OPENAI,input));
        assertThrows(ApiException.class,()->controller.open(Provider.XAI,input));
        assertThrows(ApiException.class,()->controller.open(Provider.OPENAI,new AiConnections.Change(null,false,envelope)));
        assertThrows(ApiException.class,()->controller.open(Provider.OPENAI,new AiConnections.Change(UUID.randomUUID(),true,envelope)));
        assertThrows(ApiException.class,()->controller.open(Provider.OPENAI,new AiConnections.Change(null,true,"plain-text")));
    }

    @Test void encryptedKeysReplaceAndClearWithoutLegacyFallback(){
        var db=mock(JdbcTemplate.class);
        var env=new MockEnvironment().withProperty("SOPHIDESK_OPENAI_API_KEY","old-environment-key");
        var cipher=new CredentialCipher(new CryptoProperties(Base64.getEncoder().encodeToString(new byte[32]),"test"));
        var keys=new AiKeys(db,env,cipher,mock(AuditService.class));
        var p=Provider.OPENAI;
        var revision=UUID.randomUUID();
        when(db.query(startsWith("SELECT ciphertext IS"),org.mockito.ArgumentMatchers.<RowMapper<AiKeys.View>>any(),eq("OPENAI")))
            .thenReturn(List.of(new AiKeys.View(p,true,true,false,revision)));
        assertThrows(ApiException.class,()->keys.change(p,null,"stale-key",true,false));
        keys.change(p,revision,"new-test-key",true,false);
        var encrypted=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(db).update(contains("INSERT INTO ai_connections"),eq("OPENAI"),encrypted.capture(),eq(true),any(UUID.class));
        assertNotEquals("new-test-key",encrypted.getValue());
        assertEquals("new-test-key",cipher.decrypt(encrypted.getValue(),"ai-provider:OPENAI"));
        keys.change(p,revision,null,false,true);
        verify(db).update(contains("INSERT INTO ai_connections"),eq("OPENAI"),isNull(),eq(false),any(UUID.class));
        verify(db).update(contains("UPDATE ai_prompts SET enabled=false"),eq("OPENAI"));
        when(db.query(startsWith("SELECT ciphertext,enabled"),org.mockito.ArgumentMatchers.<RowMapper<String>>any(),eq("OPENAI")))
            .thenReturn(List.of(""));
        assertThrows(ApiException.class,()->keys.token(p));
    }
}
