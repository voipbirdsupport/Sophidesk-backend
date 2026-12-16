package com.voipbird.omnicrm.integration.email;

import com.voipbird.omnicrm.integration.common.ProviderConfigService.Config;
import com.voipbird.omnicrm.integration.common.ProviderEndpointPolicy;
import jakarta.mail.Session;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Properties;

@Component
@RequiredArgsConstructor
public class MailSessionFactory {
    private final ProviderEndpointPolicy endpoints;
    private final MailOAuthTokenService oauth;

    public Connection connection(Config c, boolean smtp) {
        if (MailAccountPolicy.graph(c.settings()))
            throw new IllegalArgumentException("Graph mail does not use SMTP or IMAP");
        MailAccountPolicy.validateReady(c.settings(), c.secrets().keySet());
        String prefix = smtp ? "smtp" : "imap";
        String host = endpoints.mailHost(c.setting(prefix + "Host"));
        int port = endpoints.mailPort(c.setting(prefix + "Port"));
        String mode = c.setting(prefix + "TlsMode");
        if (!"TLS".equals(mode) && !"STARTTLS".equals(mode))
            throw new IllegalStateException("Encrypted mail transport required");
        if ((smtp && !((port == 465 && mode.equals("TLS")) || (port == 587 && mode.equals("STARTTLS")))) || (!smtp && !((port == 993 && mode.equals("TLS")) || (port == 143 && mode.equals("STARTTLS")))))
            throw new IllegalStateException("Invalid mail port and TLS mode combination");
        String protocol = prefix + (mode.equals("TLS") ? "s" : ""), p = "mail." + protocol + ".";
        Properties props = new Properties();
        props.setProperty(p + "host", host);
        props.setProperty(p + "port", Integer.toString(port));
        props.setProperty(p + "ssl.checkserveridentity", "true");
        props.setProperty(p + "ssl.protocols", "TLSv1.2 TLSv1.3");
        if (mode.equals("TLS")) props.setProperty(p + "ssl.enable", "true");
        else {
            props.setProperty(p + "starttls.enable", "true");
            props.setProperty(p + "starttls.required", "true");
        }
        props.setProperty(p + "connectiontimeout", "5000");
        props.setProperty(p + "timeout", "8000");
        props.setProperty(p + "writetimeout", "8000");
        props.setProperty(p + "auth", "true");
        props.setProperty(p + "peek", "true");
        props.setProperty("mail.debug", "false");
        props.setProperty("mail.debug.auth", "false");
        final String password;
        if (MailAccountPolicy.oauth(c.settings())) {
            props.setProperty(p + "auth.mechanisms", "XOAUTH2");
            props.setProperty(p + "auth.login.disable", "true");
            props.setProperty(p + "auth.plain.disable", "true");
            props.setProperty(p + "auth.ntlm.disable", "true");
            props.setProperty(p + "auth.xoauth2.disable", "false");
            password = oauth.token(c);
        } else {
            String specific = c.secrets().get(prefix + "Password");
            password = specific == null ? c.secret("password") : specific;
        }
        return new Connection(Session.getInstance(props), protocol, host, port, c.setting("username"), password);
    }

    public record Connection(Session session, String protocol, String host, int port, String username,
                             String password) {
        @Override
        public String toString() {
            return "MailConnection[redacted]";
        }
    }
}
