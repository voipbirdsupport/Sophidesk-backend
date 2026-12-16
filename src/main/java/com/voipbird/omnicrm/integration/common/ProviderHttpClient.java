package com.voipbird.omnicrm.integration.common;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * No redirects, bounded response body and whole-response deadline, no secret-bearing exceptions.
 */
@Component
public class ProviderHttpClient {
    private final JsonMapper json = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER).build();

    private static String encode(String s) {
        return java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8);
    }

    public JsonNode request(String method, URI uri, Map<String, String> headers, Object body) {
        try {
            var b = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8)).header("Accept", "application/json");
            headers.forEach(b::header);
            if (body == null) b.method(method, HttpRequest.BodyPublishers.noBody());
            else
                b.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            // ofByteArray would allow an unbounded provider response. The subscriber enforces 512 KiB.
            var response = http.sendAsync(b.build(), info -> new BoundedSubscriber(512 * 1024)).orTimeout(10, java.util.concurrent.TimeUnit.SECONDS).join();
            if (response.statusCode() < 200 || response.statusCode() >= 300)
                throw new ProviderFailure("PROVIDER_HTTP_" + response.statusCode());
            return json.readTree(response.body());
        } catch (ProviderFailure e) {
            throw e;
        } catch (Exception e) {
            for (Throwable t = e; t != null; t = t.getCause())
                if (t instanceof ResponseTooLarge) throw new ProviderFailure("PROVIDER_RESPONSE_TOO_LARGE");
            throw new ProviderFailure("PROVIDER_REQUEST_FAILED");
        }
    }

    public JsonNode postForm(URI uri, Map<String, String> form) {
        try {
            String encoded = form.entrySet().stream().map(e -> encode(e.getKey()) + "=" + encode(e.getValue())).collect(java.util.stream.Collectors.joining("&"));
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8)).header("Accept", "application/json")
                    .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(encoded)).build();
            var response = http.sendAsync(request, info -> new BoundedSubscriber(128 * 1024)).orTimeout(10, java.util.concurrent.TimeUnit.SECONDS).join();
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                // Never expose the raw OAuth response, request form, secrets or tokens.
                String code = "";
                if ("login.microsoftonline.com".equalsIgnoreCase(uri.getHost())) {
                    try {
                        code = json.readTree(response.body()).path("error_codes").path(0).asText("");
                    } catch (Exception ignored) { /* Keep the generic HTTP status. */ }
                }
                if (code.matches("[0-9]{4,10}")) throw new ProviderFailure("OAUTH_AADSTS" + code);
                throw new ProviderFailure("OAUTH_HTTP_" + response.statusCode());
            }
            return json.readTree(response.body());
        } catch (ProviderFailure e) {
            throw e;
        } catch (Exception e) {
            throw new ProviderFailure("OAUTH_REQUEST_FAILED");
        }
    }

    /**
     * Graph MIME sendMail accepts a base64 MIME body and returns HTTP 202 with no JSON body.
     */
    public void graphSendMail(String bearer, String mimeBase64) {
        try {
            var request = HttpRequest.newBuilder(URI.create("https://graph.microsoft.com/v1.0/me/sendMail"))
                    .timeout(Duration.ofSeconds(8)).header("Authorization", "Bearer " + bearer)
                    .header("Content-Type", "text/plain").POST(HttpRequest.BodyPublishers.ofString(mimeBase64)).build();
            var response = http.sendAsync(request, info -> new BoundedSubscriber(128 * 1024)).orTimeout(10, java.util.concurrent.TimeUnit.SECONDS).join();
            if (response.statusCode() != 202) throw new ProviderFailure("PROVIDER_HTTP_" + response.statusCode());
        } catch (ProviderFailure e) {
            throw e;
        } catch (Exception e) {
            throw new ProviderFailure("PROVIDER_REQUEST_FAILED");
        }
    }

    public static final class ProviderFailure extends RuntimeException {
        public ProviderFailure(String code) {
            super(code);
        }
    }

    private static final class ResponseTooLarge extends IOException {
        ResponseTooLarge() {
            super("Response exceeds limit");
        }
    }

    static final class BoundedSubscriber implements HttpResponse.BodySubscriber<byte[]> {
        private final int limit;
        private final ByteArrayOutputStream output = new ByteArrayOutputStream();
        private final java.util.concurrent.CompletableFuture<byte[]> body = new java.util.concurrent.CompletableFuture<>();
        private java.util.concurrent.Flow.Subscription subscription;

        BoundedSubscriber(int limit) {
            this.limit = limit;
        }

        public java.util.concurrent.CompletionStage<byte[]> getBody() {
            return body;
        }

        public void onSubscribe(java.util.concurrent.Flow.Subscription s) {
            subscription = s;
            s.request(1);
        }

        public void onNext(java.util.List<java.nio.ByteBuffer> buffers) {
            for (var buffer : buffers) {
                int n = buffer.remaining();
                if (n > limit - output.size()) {
                    subscription.cancel();
                    body.completeExceptionally(new ResponseTooLarge());
                    return;
                }
                byte[] bytes = new byte[n];
                buffer.get(bytes);
                output.writeBytes(bytes);
            }
            subscription.request(1);
        }

        public void onError(Throwable t) {
            body.completeExceptionally(t);
        }

        public void onComplete() {
            body.complete(output.toByteArray());
        }
    }
}
