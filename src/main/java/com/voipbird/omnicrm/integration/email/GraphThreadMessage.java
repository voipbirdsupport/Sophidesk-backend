package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.util.Hashing;
import jakarta.mail.internet.InternetAddress;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

public record GraphThreadMessage(String key, String conversationId, String internetId, String sender, String from,
                                 List<String> to, List<String> cc, String subject, String body, String bodyKind,
                                 Instant at, boolean authenticatedInternal) {
    public GraphThreadMessage {
        to = List.copyOf(to);
        cc = List.copyOf(cc);
    }

    static GraphThreadMessage read(String mailboxKey, String id, JsonNode m, boolean preview) {
        String from = address(m.path("from").path("emailAddress").path("address").asText(""));
        String sender = address(m.path("sender").path("emailAddress").path("address").asText(""));
        // Never use a quoted From line as the sender. Missing sender stays unknown for assignment.
        var unique = m.path("uniqueBody");
        var full = m.path("body");
        boolean hasUnique = !preview && unique.path("contentType").asText("").equalsIgnoreCase("text") && unique.has("content");
        boolean hasFull = !preview && full.path("contentType").asText("").equalsIgnoreCase("text") && full.has("content");
        String kind = hasUnique ? "UNIQUE" : hasFull ? "FULL" : "PREVIEW";
        String body = hasUnique ? unique.path("content").asText("") : hasFull ? full.path("content").asText("") : m.path("bodyPreview").asText("");
        if (!hasUnique && !hasFull) body += "\n[Preview only; full message available in Outlook]";
        if (m.path("hasAttachments").asBoolean(false)) body += "\n[Attachments retained in Outlook]";
        String subject = m.path("subject").asText("");
        if (subject.isBlank()) subject = "(No subject)";
        String at = m.path("sentDateTime").asText("");
        if (at.isBlank()) at = m.path("receivedDateTime").asText("");
        int internal = 0, other = 0;
        for (var header : m.path("internetMessageHeaders"))
            if ("X-MS-Exchange-Organization-AuthAs".equalsIgnoreCase(header.path("name").asText(""))) {
                if ("Internal".equalsIgnoreCase(header.path("value").asText("").strip())) internal++;
                else other++;
            }
        String conversation = null;
        try {
            conversation = GraphThreadPolicy.conversation(m.path("conversationId").asText(""));
        } catch (IllegalArgumentException ignored) {
        }
        return new GraphThreadMessage(Hashing.sha256(mailboxKey + ":" + id), conversation, EmailThreadId.safe(m.path("internetMessageId").asText("")), sender, from, addresses(m.path("toRecipients")), addresses(m.path("ccRecipients")), EmailContentReader.clip(subject, 250), EmailContentReader.clip(body, 16000), kind, Instant.parse(at), internal == 1 && other == 0);
    }

    static String address(String value) {
        try {
            var a = new InternetAddress(value, true);
            a.validate();
            if (!a.isGroup() && value.equals(a.getAddress()) && value.contains("@") && value.length() <= 250)
                return value.toLowerCase(Locale.ROOT);
        } catch (Exception ignored) {
        }
        return null;
    }

    private static List<String> addresses(JsonNode arr) {
        var out = new LinkedHashSet<String>();
        for (var node : arr) {
            String email = address(node.path("emailAddress").path("address").asText(""));
            if (email != null && out.size() < 100) out.add(email);
        }
        return List.copyOf(out);
    }

    public List<String> recipients() {
        var result = new ArrayList<>(to);
        result.addAll(cc);
        return result;
    }

    @Override
    public String toString() {
        return "GraphThreadMessage[redacted]";
    }
}
