package com.voipbird.omnicrm.integration.email;

import java.net.URI;
import java.time.Instant;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;

/**
 * Thread identity comes from Graph metadata, never from quoted message text or subject.
 */
public final class GraphThreadPolicy {
    private GraphThreadPolicy() {
    }

    public static String conversation(String value) {
        if (value == null || value.isBlank() || value.length() > 512 || value.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid Graph conversation ID");
        return value;
    }

    public static URI search(String property, String value) {
        if (!Set.of("conversationId", "internetMessageId").contains(property) || value == null || value.isBlank() || value.length() > 512)
            throw new IllegalArgumentException("Invalid Graph search");
        return URI.create(GraphMailPolicy.ROOT + "/me/messages?$select=id&$top=10&$filter=" + GraphMailPolicy.encode(property + " eq '" + value.replace("'", "''") + "'"));
    }

    public static URI next(String raw) {
        if (raw == null || raw.length() > 24000) throw new IllegalArgumentException("Invalid Graph thread cursor");
        URI u = URI.create(raw);
        if (!"https".equalsIgnoreCase(u.getScheme()) || !"graph.microsoft.com".equalsIgnoreCase(u.getHost()) || u.getPort() != -1 || u.getUserInfo() != null || u.getFragment() != null || u.getRawPath() == null || !u.getRawPath().matches("(?i)/v1\\.0/(me|users/[^/]+|users\\([^/]+\\))/messages"))
            throw new IllegalArgumentException("Invalid Graph thread cursor");
        return u;
    }

    public static boolean replyToCustomer(String sender, String customer, Collection<String> recipients) {
        return sender != null && customer != null && !sender.equalsIgnoreCase(customer) && recipients.stream().anyMatch(customer::equalsIgnoreCase);
    }

    /**
     * Organization AuthAs is trusted only for Exchange Online mailboxes with a trusted transport path.
     */
    public static boolean trustedInternal(String mailbox, String sender, String from, boolean internal, boolean enabled) {
        if (!enabled || !internal || mailbox == null || sender == null || from == null || !sender.equalsIgnoreCase(from))
            return false;
        String box = mailbox.toLowerCase(Locale.ROOT), address = sender.toLowerCase(Locale.ROOT);
        int split = box.lastIndexOf('@');
        return split > 0 && !box.equals(address) && address.endsWith(box.substring(split));
    }

    public static boolean newer(Instant candidate, Instant prior) {
        return prior == null || candidate.isAfter(prior);
    }
}
