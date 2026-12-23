package com.voipbird.omnicrm.integration.common;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MetaFailureTest {
    private final ProviderHttpClient http=new ProviderHttpClient();
    private final String graph="https://graph.facebook.com/v22.0/123/";
    private ProviderHttpClient.ProviderFailure failure(String url,int status,String body){
        return http.httpFailure(URI.create(url),status,body.getBytes(StandardCharsets.UTF_8));
    }
    @Test void showsOnlyNumericMetaFieldsAndSafeLabels(){
        String body="""
            {"error":{"code":190,"error_subcode":463,"message":"Bearer SECRET","error_data":{"details":"PRIVATE"}}}
            """;
        for(String route:new String[]{"messages","media"}){
            var error=failure(graph+route,400,body);
            assertEquals("PROVIDER_HTTP_400",error.getMessage());
            assertEquals("Meta HTTP 400 | code 190 | sub 463 | Invalid or expired access token",error.display());
        }
    }
    @Test void preservesUnknownResultsAndRejectsUnsafeSubcodes(){
        var error=failure(graph+"messages",503,"{\"error\":{\"code\":999999,\"error_subcode\":\"SECRET\"}}");
        assertEquals("PROVIDER_HTTP_503",error.getMessage());
        assertEquals("Meta HTTP 503 | code 999999",error.display());
    }
    @Test void fallsBackWithoutExposingUntrustedData(){
        for(String body:new String[]{"","<html>SECRET","{}","{\"error\":{\"code\":\"SECRET\"}}"})
            assertEquals("PROVIDER_HTTP_400",failure(graph+"messages",400,body).display());
        assertEquals("PROVIDER_HTTP_401",failure("https://example.org/v22.0/123/messages",401,
                "{\"error\":{\"code\":190}}").display());
    }
}
