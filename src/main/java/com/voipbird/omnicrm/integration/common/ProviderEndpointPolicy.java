package com.voipbird.omnicrm.integration.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Host allowlist controlled by deployment operators, not by the CRM UI. Also enforce network egress ACLs.
 */
@Component
public class ProviderEndpointPolicy {
    private final Set<String> aliHosts, mailHosts;

    public ProviderEndpointPolicy(@Value("${app.providers.ali-allowed-hosts:}") String ali,
                                  @Value("${app.providers.mail-allowed-hosts:}") String mail) {
        aliHosts = parse(ali);
        mailHosts = parse(mail);
    }

    private static Set<String> parse(String csv) {
        return Arrays.stream(csv.split(",")).map(String::strip).filter(s -> !s.isEmpty()).map(s -> s.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
    }

    private static IllegalStateException invalid() {
        return new IllegalStateException("Provider destination is not approved");
    }

    public URI aliUri(String base, String path) {
        URI b = URI.create(base);
        if (!"https".equalsIgnoreCase(b.getScheme()) || b.getHost() == null || !aliHosts.contains(b.getHost().toLowerCase(Locale.ROOT)) || b.getRawUserInfo() != null || b.getRawQuery() != null || b.getRawFragment() != null || (b.getPort() != -1 && b.getPort() != 443))
            throw invalid();
        if (!path.matches("/[A-Za-z0-9_./~-]+") || path.startsWith("//") || Arrays.asList(path.split("/")).contains(".."))
            throw invalid();
        URI result = URI.create(base.replaceAll("/+$", "") + path);
        if (!Objects.equals(b.getHost(), result.getHost())) throw invalid();
        return result;
    }

    public String mailHost(String host) {
        if (host == null || !mailHosts.contains(host.toLowerCase(Locale.ROOT)) || !host.matches("[A-Za-z0-9.-]+"))
            throw invalid();
        return host;
    }

    public int mailPort(String value) {
        int p = Integer.parseInt(value);
        if (!Set.of(465, 587, 993, 143).contains(p)) throw invalid();
        return p;
    }
}
