package com.voipbird.omnicrm.integration.common;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;

/** No redirects, bounded response body and whole-response deadline, no secret-bearing exceptions. */
@Component
public class ProviderHttpClient {
    private final JsonMapper json=JsonMapper.builder().build();
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER).build();
    public JsonNode request(String method,URI uri,Map<String,String> headers,Object body){
        try {
            var b=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8)).header("Accept","application/json");
            headers.forEach(b::header);
            if(body==null)b.method(method,HttpRequest.BodyPublishers.noBody());
            else b.header("Content-Type","application/json").method(method,HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            // ofByteArray would allow an unbounded provider response. The subscriber enforces 512 KiB.
            var response=http.sendAsync(b.build(),info->new BoundedSubscriber(512*1024)).orTimeout(10,java.util.concurrent.TimeUnit.SECONDS).join();
            if(response.statusCode()<200||response.statusCode()>=300)throw httpFailure(uri,response.statusCode(),response.body());
            return json.readTree(response.body());
        } catch(ProviderFailure e){throw e;} catch(Exception e){for(Throwable t=e;t!=null;t=t.getCause())if(t instanceof ResponseTooLarge)throw new ProviderFailure("PROVIDER_RESPONSE_TOO_LARGE");throw new ProviderFailure("PROVIDER_REQUEST_FAILED");}
    }
    public byte[] download(URI uri,String bearer,int max){
        try{
            var request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).header("Authorization","Bearer "+bearer).GET().build();
            var response=http.sendAsync(request,info->new BoundedSubscriber(max)).orTimeout(25,java.util.concurrent.TimeUnit.SECONDS).join();
            if(response.statusCode()!=200)throw new ProviderFailure("MEDIA_HTTP_"+response.statusCode());
            return response.body();
        }catch(ProviderFailure e){throw e;}catch(Exception e){throw new ProviderFailure("MEDIA_DOWNLOAD_FAILED");}
    }
    public JsonNode multipart(URI uri,String bearer,String filename,String mime,byte[] bytes){
        try{
            String boundary="sophidesk-"+java.util.UUID.randomUUID();
            var prefix=("--"+boundary+"\r\nContent-Disposition: form-data; name=\"messaging_product\"\r\n\r\nwhatsapp\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+filename+"\"\r\nContent-Type: "+mime+"\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
            var suffix=("\r\n--"+boundary+"--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
            var request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).header("Authorization","Bearer "+bearer).header("Content-Type","multipart/form-data; boundary="+boundary)
                .POST(HttpRequest.BodyPublishers.concat(HttpRequest.BodyPublishers.ofByteArray(prefix),HttpRequest.BodyPublishers.ofByteArray(bytes),HttpRequest.BodyPublishers.ofByteArray(suffix))).build();
            var response=http.sendAsync(request,info->new BoundedSubscriber(512*1024)).orTimeout(35,java.util.concurrent.TimeUnit.SECONDS).join();
            if(response.statusCode()<200||response.statusCode()>=300)throw httpFailure(uri,response.statusCode(),response.body());
            return json.readTree(response.body());
        }catch(ProviderFailure e){throw e;}catch(Exception e){throw new ProviderFailure("MEDIA_UPLOAD_FAILED");}
    }
    public JsonNode postForm(URI uri,Map<String,String> form){
        try{
            String encoded=form.entrySet().stream().map(e->encode(e.getKey())+"="+encode(e.getValue())).collect(java.util.stream.Collectors.joining("&"));
            var request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8)).header("Accept","application/json")
                .header("Content-Type","application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(encoded)).build();
            var response=http.sendAsync(request,info->new BoundedSubscriber(128*1024)).orTimeout(10,java.util.concurrent.TimeUnit.SECONDS).join();
            if(response.statusCode()<200||response.statusCode()>=300){
                // Never expose the raw OAuth response, request form, secrets or tokens.
                String code="";
                if("login.microsoftonline.com".equalsIgnoreCase(uri.getHost())){
                    try{
                        code=json.readTree(response.body()).path("error_codes").path(0).asText("");
                    }catch(Exception ignored){ /* Keep the generic HTTP status. */ }
                }
                if(code.matches("[0-9]{4,10}"))throw new ProviderFailure("OAUTH_AADSTS"+code);
                throw new ProviderFailure("OAUTH_HTTP_"+response.statusCode());
            }
            return json.readTree(response.body());
        }catch(ProviderFailure e){throw e;}catch(Exception e){throw new ProviderFailure("OAUTH_REQUEST_FAILED");}
    }
    /** Graph MIME sendMail accepts a base64 MIME body and returns HTTP 202 with no JSON body. */
    public void graphSendMail(String bearer,String mimeBase64){
        try{
            var request=HttpRequest.newBuilder(URI.create("https://graph.microsoft.com/v1.0/me/sendMail"))
                .timeout(Duration.ofSeconds(8)).header("Authorization","Bearer "+bearer)
                .header("Content-Type","text/plain").POST(HttpRequest.BodyPublishers.ofString(mimeBase64)).build();
            var response=http.sendAsync(request,info->new BoundedSubscriber(128*1024)).orTimeout(10,java.util.concurrent.TimeUnit.SECONDS).join();
            if(response.statusCode()!=202)throw new ProviderFailure("PROVIDER_HTTP_"+response.statusCode());
        }catch(ProviderFailure e){throw e;}catch(Exception e){throw new ProviderFailure("PROVIDER_REQUEST_FAILED");}
    }
    private static String encode(String s){return java.net.URLEncoder.encode(s,java.nio.charset.StandardCharsets.UTF_8);}
    // Keep the status key for retry/uncertainty decisions. Only the inbox uses the display value.
    public static final class ProviderFailure extends RuntimeException {
        private final String display;
        public ProviderFailure(String code){this(code,code);}
        private ProviderFailure(String code,String display){super(code);this.display=display;}
        public String display(){return display;}
    }

    ProviderFailure httpFailure(URI uri,int status,byte[] body){
        String key="PROVIDER_HTTP_"+status;
        if(!"https".equalsIgnoreCase(uri.getScheme()) || !"graph.facebook.com".equalsIgnoreCase(uri.getHost())
                || !uri.getPath().matches("/v[0-9]+[.][0-9]+/[0-9]+/(messages|media)"))
            return new ProviderFailure(key);
        try {
            // Meta may echo request data in message/details. Never persist those fields.
            var error=json.readTree(body).path("error");
            String code=error.path("code").asText("");
            if(!code.matches("[0-9]{1,9}"))return new ProviderFailure(key);
            String sub=error.path("error_subcode").asText("");
            String label=switch(code){
                case "190" -> "Invalid or expired access token";
                case "10" -> permissionReason(error);
                case "200","131005" -> "Permission denied";
                case "100","131009" -> "Invalid parameter";
                case "131008" -> "Required parameter missing";
                case "131030" -> "Recipient outside allowed list";
                case "131047" -> "Reply window closed";
                case "131042" -> "Business payment issue";
                case "131026" -> "Message undeliverable";
                case "131053" -> "Media upload failed";
                case "130429" -> "Rate limit reached";
                case "133010" -> "Phone number not registered";
                default -> "";
            };
            String display="Meta HTTP "+status+" | code "+code
                    +(sub.matches("[0-9]{1,9}")?" | sub "+sub:"")
                    +(label.isEmpty()?"":" | "+label);
            // Preserve the Meta support reference within failure_code varchar(80).
            String trace=error.path("fbtrace_id").asText("");
            String suffix=code.equals("10") && trace.matches("[A-Za-z0-9_-]{10,25}") && !trace.startsWith("EAA")
                    ? " | trace "+trace : "";
            return new ProviderFailure(key,display.substring(0,Math.min(display.length(),80-suffix.length()))+suffix);
        } catch(RuntimeException ignored){
            return new ProviderFailure(key);
        }
    }
    private static String permissionReason(JsonNode error){
        // Never display raw Meta strings. Only return categories supported by response text.
        String detail=(error.path("message").asText("")+" "+error.path("error_data").path("details").asText("")
                +" "+error.path("error_user_msg").asText("")).toLowerCase(java.util.Locale.ROOT);
        if(detail.contains("granular permission"))return "Granular permission";
        if(detail.contains("whatsapp_business_messaging"))return "Messaging scope";
        if(detail.contains("payment method"))return "Payment method";
        if(detail.contains("until ") && detail.contains("send"))return "Sending hold";
        if(detail.contains("not subscribed"))return "App subscription";
        if(detail.contains("advanced access"))return "Advanced access";
        if(detail.contains("application does not have permission"))return "App permission";
        return "Permission denied";
    }
    private static final class ResponseTooLarge extends IOException {ResponseTooLarge(){super("Response exceeds limit");}}
    static final class BoundedSubscriber implements HttpResponse.BodySubscriber<byte[]> {
        private final int limit;private final ByteArrayOutputStream output=new ByteArrayOutputStream();
        private final java.util.concurrent.CompletableFuture<byte[]> body=new java.util.concurrent.CompletableFuture<>();
        private java.util.concurrent.Flow.Subscription subscription;
        BoundedSubscriber(int limit){this.limit=limit;}
        public java.util.concurrent.CompletionStage<byte[]> getBody(){return body;}
        public void onSubscribe(java.util.concurrent.Flow.Subscription s){subscription=s;s.request(1);}
        public void onNext(java.util.List<java.nio.ByteBuffer> buffers){
            for(var buffer:buffers){int n=buffer.remaining();if(n>limit-output.size()){subscription.cancel();body.completeExceptionally(new ResponseTooLarge());return;}byte[] bytes=new byte[n];buffer.get(bytes);output.writeBytes(bytes);}subscription.request(1);
        }
        public void onError(Throwable t){body.completeExceptionally(t);}
        public void onComplete(){body.complete(output.toByteArray());}
    }
}
