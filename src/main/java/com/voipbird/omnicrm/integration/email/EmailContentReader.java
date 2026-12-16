package com.voipbird.omnicrm.integration.email;

import jakarta.mail.*;
import jakarta.mail.internet.ContentType;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * Extract bounded plain text. Never render or fetch remote HTML, never open attachments.
 */
public final class EmailContentReader {
    private static final int MAX_BYTES = 64 * 1024, MAX_CHARS = 16000;

    private EmailContentReader() {
    }

    public static String read(Message message) throws MessagingException, IOException {
        if (message.getSize() < 0 || message.getSize() > 2 * 1024 * 1024)
            return "[Email exceeds text-import size limit; review original mailbox]";
        var body = new StringBuilder();
        append(message, body, 0, new int[]{0});
        if (body.isEmpty()) return "[No plain-text content; review original mailbox]";
        return clip(body.toString(), MAX_CHARS);
    }

    private static void append(Part p, StringBuilder out, int depth, int[] count) throws MessagingException, IOException {
        if (depth > 10 || count[0]++ > 60 || out.length() >= MAX_CHARS) return;
        if (Part.ATTACHMENT.equalsIgnoreCase(p.getDisposition()) || p.getFileName() != null) {
            out.append("\n[Attachment retained in mailbox: ").append(clip(p.getFileName() == null ? "unnamed" : p.getFileName(), 180)).append(']');
            return;
        }
        if (p.isMimeType("text/plain")) {
            Charset charset = StandardCharsets.UTF_8;
            try {
                String name = new ContentType(p.getContentType()).getParameter("charset");
                if (name != null) charset = Charset.forName(name);
            } catch (IllegalArgumentException | MessagingException ignored) {
            }
            try (InputStream in = p.getInputStream()) {
                byte[] bytes = in.readNBytes(MAX_BYTES + 1);
                out.append(clip(new String(bytes, 0, Math.min(bytes.length, MAX_BYTES), charset), MAX_CHARS));
                if (bytes.length > MAX_BYTES) out.append(" [truncated]");
            }
            return;
        }
        if (p.isMimeType("text/html")) {
            out.append("\n[HTML body retained in mailbox; not rendered]");
            return;
        }
        if (p.isMimeType("multipart/*") && p.getContent() instanceof Multipart mp) {
            if (p.isMimeType("multipart/alternative")) {
                for (int i = 0; i < mp.getCount() && i < 60; i++) {
                    BodyPart part = mp.getBodyPart(i);
                    if (part.isMimeType("text/plain")) {
                        append(part, out, depth + 1, count);
                        return;
                    }
                }
                out.append("[HTML-only alternative; review original mailbox]");
                return;
            }
            for (int i = 0; i < mp.getCount() && i < 60; i++) append(mp.getBodyPart(i), out, depth + 1, count);
        } else out.append("\n[Unsupported MIME part retained in mailbox]");
    }

    static String clip(String s, int limit) {
        return s.length() <= limit ? s : s.substring(0, limit - 16) + " [truncated]";
    }
}
